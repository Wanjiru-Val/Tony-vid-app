package com.tonyvid.app.engine

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.Transform
import com.tonyvid.core.model.TransitionType
import com.tonyvid.core.model.cuts
import com.tonyvid.core.model.frameAt
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What the timeline effect does at one moment. */
internal data class TimelineFrame(
    val transform: Transform = Transform.IDENTITY,
    /** 0 = none; 1 = fully the [mixColor]. */
    val mix: Float = 0f,
    val mixColor: Float = 0f,
    val blur: Float = 0f,
    /** Mirror the picture at its edges instead of showing black (for whips and spins). */
    val mirror: Boolean = false,
) {
    val isIdentity get() = transform.isIdentity && mix == 0f && blur == 0f
}

/**
 * Plain timing data for the timeline effect, taken from the project so the GL thread never
 * touches the model.
 */
internal class TimelinePlan(project: Project) {
    private data class Span(val startUs: Long, val endUs: Long, val motion: com.tonyvid.core.model.Motion, val animations: com.tonyvid.core.model.ClipAnimations)

    private val spans: List<Span>
    private val cuts = project.cuts().mapNotNull { (at, t) -> t?.let { at to it } }
    private val fadeInUs = project.fadeInUs
    private val fadeOutUs = project.fadeOutUs
    private val durationUs = project.durationUs

    init {
        val starts = project.mainTrack.startTimesUs()
        spans = project.mainTrack.clips.mapIndexed { i, c -> Span(starts[i], starts[i] + c.durationUs, c.motion, c.animations) }
    }

    val isEmpty: Boolean = spans.none { it.motion.preset != com.tonyvid.core.model.MotionPreset.NONE || !it.animations.isEmpty } && cuts.isEmpty() &&
        fadeInUs <= 0 && fadeOutUs <= 0

    fun frameAt(timeUs: Long): TimelineFrame {
        val span = spans.firstOrNull { timeUs >= it.startUs && timeUs < it.endUs } ?: spans.lastOrNull()
        var transform = span?.motion?.transformAt(timeUs - span.startUs, span.endUs - span.startUs) ?: Transform.IDENTITY
        var mix = 1f - transform.opacity
        var color = 0f
        var blur = 0f
        // Clip animations (in, out, combo) layer on top of the clip's motion.
        span?.takeIf { !it.animations.isEmpty }?.let { sp ->
            val a = sp.animations.frameAt(timeUs - sp.startUs, sp.endUs - sp.startUs)
            transform = Transform(
                scale = transform.scale * a.transform.scale,
                x = transform.x + a.transform.x,
                y = transform.y + a.transform.y,
                rotation = transform.rotation + a.transform.rotation,
                opacity = transform.opacity,
            )
            mix = max(mix, a.toBlack)
            blur = max(blur, a.blur)
        }
        var mirror = false

        for ((at, transition) in cuts) {
            val half = transition.durationUs / 2f
            val distance = abs(timeUs - at).toFloat()
            if (distance >= half || half <= 0f) continue
            val p = 1f - distance / half // 0 at the edges of the transition, 1 at the cut
            when (transition.type) {
                TransitionType.DIP_BLACK -> { mix = max(mix, smooth(p)); color = 0f }
                TransitionType.DIP_WHITE -> { mix = max(mix, smooth(p)); color = 1f }
                TransitionType.FLASH -> { mix = max(mix, p * p * p); color = 1f }
                TransitionType.ZOOM -> transform = transform.copy(scale = transform.scale * (1f + 0.3f * smooth(p)))
                TransitionType.BLUR -> blur = max(blur, smooth(p))
                TransitionType.WHIP_LEFT, TransitionType.WHIP_RIGHT, TransitionType.WHIP_UP, TransitionType.WHIP_DOWN -> {
                    // The outgoing clip flies off one way and the incoming one arrives from the other side.
                    val before = timeUs < at
                    val e = p * p
                    val offset = (if (before) -1f else 1f) * 0.6f * e
                    transform = when (transition.type) {
                        TransitionType.WHIP_LEFT -> transform.copy(x = transform.x + offset)
                        TransitionType.WHIP_RIGHT -> transform.copy(x = transform.x - offset)
                        TransitionType.WHIP_UP -> transform.copy(y = transform.y + offset)
                        else -> transform.copy(y = transform.y - offset)
                    }
                    mirror = true
                }
                TransitionType.SPIN -> {
                    val before = timeUs < at
                    val e = smooth(p)
                    transform = transform.copy(rotation = transform.rotation + (if (before) 1f else -1f) * 90f * e, scale = transform.scale * (1f + 0.5f * e))
                    mirror = true
                }
                else -> Unit // Glitch-style transitions run in the effects pass.
            }
        }
        if (fadeInUs > 0 && timeUs < fadeInUs) {
            mix = max(mix, 1f - timeUs.toFloat() / fadeInUs)
            color = 0f
        }
        if (fadeOutUs > 0 && timeUs > durationUs - fadeOutUs) {
            mix = max(mix, min(1f, (timeUs - (durationUs - fadeOutUs)).toFloat() / fadeOutUs))
            color = 0f
        }
        return TimelineFrame(transform, mix.coerceIn(0f, 1f), color, blur, mirror)
    }

    private fun smooth(p: Float) = p * p * (3f - 2f * p)
}

/**
 * Applies clip motion (zoom, pan, rotate keyframes), transitions at cuts, and the project's fade
 * in and out. It runs on the finished canvas, using timeline time.
 */
@UnstableApi
internal class TimelineEffect(private val plan: TimelinePlan) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr)

    private inner class Program(useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
        private val glProgram = try {
            GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        private var width = 1
        private var height = 1

        init {
            glProgram.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            width = inputWidth
            height = inputHeight
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                val f = plan.frameAt(presentationTimeUs)
                val t = f.transform
                glProgram.use()
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                glProgram.setFloatUniform("uAspect", width.toFloat() / height)
                glProgram.setFloatUniform("uScale", t.scale.coerceAtLeast(0.01f))
                glProgram.setFloatUniform("uRotation", Math.toRadians(t.rotation.toDouble()).toFloat())
                // Model y points down; texture y points up.
                glProgram.setFloatsUniform("uTranslate", floatArrayOf(t.x, -t.y))
                glProgram.setFloatUniform("uMix", f.mix)
                glProgram.setFloatUniform("uMixColor", f.mixColor)
                glProgram.setFloatUniform("uBlur", f.blur)
                glProgram.setIntUniform("uMirror", if (f.mirror) 1 else 0)
                glProgram.setFloatsUniform("uTexel", floatArrayOf(1f / width, 1f / height))
                glProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                glProgram.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }

    private companion object {
        const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexCoord;
            void main() {
              gl_Position = aFramePosition;
              vTexCoord = (aFramePosition.xy + 1.0) * 0.5;
            }
        """

        const val FRAGMENT_SHADER = """
            precision highp float;
            uniform sampler2D uTexSampler;
            uniform float uAspect;
            uniform float uScale;
            uniform float uRotation;
            uniform vec2 uTranslate;
            uniform float uMix;
            uniform float uMixColor;
            uniform float uBlur;
            uniform vec2 uTexel;
            uniform int uMirror;
            varying vec2 vTexCoord;

            vec4 sampleAt(vec2 uv) {
              if (uMirror == 1) { vec2 m = mod(uv, 2.0); return texture2D(uTexSampler, 1.0 - abs(1.0 - m)); }
              if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) return vec4(0.0, 0.0, 0.0, 1.0);
              return texture2D(uTexSampler, uv);
            }

            void main() {
              // Undo the clip's move, rotation and scale to find the source pixel.
              vec2 q = (vTexCoord - 0.5 - uTranslate) * vec2(uAspect, 1.0);
              float c = cos(uRotation);
              float s = sin(uRotation);
              vec2 p = vec2(c * q.x - s * q.y, s * q.x + c * q.y) / uScale;
              vec2 uv = p / vec2(uAspect, 1.0) + 0.5;

              vec4 color;
              if (uBlur > 0.0) {
                vec3 sum = vec3(0.0);
                float total = 0.0;
                for (int x = -3; x <= 3; x++) {
                  for (int y = -3; y <= 3; y++) {
                    float w = exp(-float(x * x + y * y) / 8.0);
                    sum += sampleAt(uv + vec2(float(x), float(y)) * uTexel * 6.0 * uBlur).rgb * w;
                    total += w;
                  }
                }
                color = vec4(sum / total, 1.0);
              } else {
                color = sampleAt(uv);
              }
              gl_FragColor = vec4(mix(color.rgb, vec3(uMixColor), uMix), 1.0);
            }
        """
    }
}
