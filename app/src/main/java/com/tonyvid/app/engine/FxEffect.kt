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
import com.tonyvid.core.model.TransitionType
import com.tonyvid.core.model.VideoFx
import com.tonyvid.core.model.cuts
import kotlin.math.abs
import kotlin.math.min

/** One effect running on a frame: which program, how strongly, and for how long it has run. */
internal data class FxState(val program: Int, val amount: Float, val seconds: Float, val dirX: Float = 0f, val dirY: Float = 0f)

/**
 * Which library effects and glitch-style transitions are active at each moment. At most two run
 * at once (the strongest two), each in its own pass.
 */
internal class FxPlan(project: Project) {
    private data class Item(val program: Int, val startUs: Long, val endUs: Long, val intensity: Float)

    private val items = project.effects.map { Item(it.fx.ordinal, it.startUs, it.endUs, it.intensity) }
    private val cuts = project.cuts().mapNotNull { (at, t) -> t?.takeIf { programFor(it.type) != null }?.let { at to it } }

    val isEmpty: Boolean = items.isEmpty() && cuts.isEmpty()

    fun statesAt(timeUs: Long): List<FxState> {
        val out = ArrayList<FxState>(2)
        for (it in items) {
            if (timeUs < it.startUs || timeUs >= it.endUs) continue
            // A short fade at each end so effects don't pop on and off.
            val edge = min(timeUs - it.startUs, it.endUs - timeUs).coerceAtLeast(0)
            val envelope = min(1f, edge / FADE_US.toFloat())
            out += FxState(it.program, it.intensity * envelope, (timeUs - it.startUs) / 1_000_000f)
        }
        for ((at, t) in cuts) {
            val half = t.durationUs / 2f
            val d = abs(timeUs - at).toFloat()
            if (half <= 0f || d >= half) continue
            val p = 1f - d / half
            val amount = p * p * (3f - 2f * p)
            val program = programFor(t.type) ?: continue
            val (dx, dy) = when (t.type) {
                TransitionType.WHIP_LEFT, TransitionType.WHIP_RIGHT -> 1f to 0f
                TransitionType.WHIP_UP, TransitionType.WHIP_DOWN -> 0f to 1f
                else -> 0f to 0f
            }
            out += FxState(program, amount, (timeUs - at + half) / 1_000_000f, dx, dy)
        }
        return out.sortedByDescending { it.amount }.take(2)
    }

    companion object {
        const val FADE_US = 150_000L
        const val DIRECTIONAL_BLUR = 100

        fun programFor(type: TransitionType): Int? = when (type) {
            TransitionType.ZOOM_BLUR, TransitionType.SPIN -> VideoFx.ZOOM_BLUR.ordinal
            TransitionType.GLITCH -> VideoFx.GLITCH.ordinal
            TransitionType.COLOUR_SPLIT -> VideoFx.RGB_SPLIT.ordinal
            TransitionType.PIXELATE -> VideoFx.PIXELATE.ordinal
            TransitionType.SHAKE -> VideoFx.SHAKE.ordinal
            TransitionType.STROBE -> VideoFx.STROBE.ordinal
            TransitionType.WHIP_LEFT, TransitionType.WHIP_RIGHT, TransitionType.WHIP_UP, TransitionType.WHIP_DOWN -> DIRECTIONAL_BLUR
            else -> null
        }
    }
}

/** Runs the [slot]th strongest active effect from [plan] on each frame (or passes the frame through). */
@UnstableApi
internal class FxEffect(private val plan: FxPlan, private val slot: Int) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr)

    private inner class Program(useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
        private val glProgram = try {
            GlProgram(FX_VERTEX, FX_FRAGMENT)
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
                val state = plan.statesAt(presentationTimeUs).getOrNull(slot)
                glProgram.use()
                glProgram.setSamplerTexIdUniform("uTex", inputTexId, 0)
                glProgram.setIntUniform("uFx", state?.program ?: -1)
                glProgram.setFloatUniform("uAmt", state?.amount ?: 0f)
                glProgram.setFloatUniform("uT", state?.seconds ?: 0f)
                glProgram.setFloatsUniform("uDir", floatArrayOf(state?.dirX ?: 0f, state?.dirY ?: 0f))
                glProgram.setFloatsUniform("uRes", floatArrayOf(width.toFloat(), height.toFloat()))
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
}

internal const val FX_VERTEX = """
            attribute vec4 aFramePosition;
            varying vec2 vUv;
            void main() {
              gl_Position = aFramePosition;
              vUv = (aFramePosition.xy + 1.0) * 0.5;
            }
        """

        // Program numbers match VideoFx ordinals; 100 is a directional (whip) blur.
internal const val FX_FRAGMENT = """
            precision highp float;
            uniform sampler2D uTex;
            uniform int uFx;
            uniform float uAmt;
            uniform float uT;
            uniform vec2 uDir;
            uniform vec2 uRes;
            varying vec2 vUv;

            const float PI = 3.14159265;
            const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

            float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
            float noise1(float x) { float i = floor(x); float f = fract(x); return mix(hash(vec2(i, 0.0)), hash(vec2(i + 1.0, 0.0)), f * f * (3.0 - 2.0 * f)); }
            // Mirror at the edges so moved pictures never show black corners.
            vec3 tex(vec2 uv) { vec2 m = mod(uv, 2.0); m = 1.0 - abs(1.0 - m); return texture2D(uTex, m).rgb; }
            vec3 blur(vec2 uv, float r) {
              vec3 s = vec3(0.0);
              for (int i = 0; i < 8; i++) {
                float a = float(i) * PI / 4.0;
                s += tex(uv + vec2(cos(a), sin(a)) * r);
              }
              return s / 8.0;
            }
            vec2 zoom(vec2 uv, float k) { return (uv - 0.5) / k + 0.5; }

            void main() {
              vec2 uv = vUv;
              vec3 c = tex(uv);
              float a = clamp(uAmt, 0.0, 1.0);
              float t = uT;
              if (uFx < 0 || a <= 0.001) { gl_FragColor = vec4(c, 1.0); return; }

              if (uFx == 0) { // shake
                vec2 o = (vec2(noise1(t * 18.0), noise1(t * 18.0 + 7.3)) - 0.5) * 0.06 * a;
                c = tex(zoom(uv + o, 1.0 + 0.06 * a));
              } else if (uFx == 1) { // pulse
                c = tex(zoom(uv, 1.0 + 0.09 * a * abs(sin(t * PI * 2.0))));
              } else if (uFx == 2) { // wobble
                c = tex(uv + vec2(sin(uv.y * 12.0 + t * 4.0), cos(uv.x * 12.0 + t * 3.0)) * 0.012 * a);
              } else if (uFx == 3) { // push in
                c = tex(zoom(uv, 1.0 + min(t * 0.12, 0.35) * a));
              } else if (uFx == 4) { // zoom blur
                vec3 s = vec3(0.0);
                for (int i = 0; i < 12; i++) s += tex(zoom(uv, 1.0 + float(i) * 0.018 * a));
                c = s / 12.0;
              } else if (uFx == 5) { // VHS
                float line = floor(uv.y * 240.0);
                float jitter = (hash(vec2(line, floor(t * 30.0))) - 0.5) * 0.006 * a;
                float band = step(0.97, fract(uv.y * 0.7 + t * 0.15)) * 0.03 * a;
                vec2 u = uv + vec2(jitter + band, 0.0);
                c = vec3(tex(u + vec2(0.004 * a, 0.0)).r, tex(u).g, tex(u - vec2(0.004 * a, 0.0)).b);
                c = mix(c, vec3(dot(c, LUMA)), 0.25 * a) * vec3(1.05, 1.0, 0.92);
                c *= 1.0 - 0.12 * a * step(0.5, fract(uv.y * uRes.y / 3.0));
                c += (hash(uv * uRes + t) - 0.5) * 0.08 * a;
              } else if (uFx == 6) { // film grain
                c += (hash(uv * uRes + fract(t) * 100.0) - 0.5) * 0.13 * a;
              } else if (uFx == 7) { // old film
                float l = dot(c, LUMA);
                c = mix(c, vec3(l * 1.07, l * 0.92, l * 0.72), a);
                c *= 0.9 + 0.1 * noise1(t * 14.0);
                float scratch = step(0.996, hash(vec2(floor(uv.x * 300.0), floor(t * 18.0))));
                c += scratch * 0.35 * a;
                c += (hash(uv * uRes + t) - 0.5) * 0.12 * a;
                c *= 1.0 - 0.5 * a * smoothstep(0.4, 0.85, distance(uv, vec2(0.5)));
              } else if (uFx == 8) { // scan lines
                c *= 1.0 - 0.3 * a * step(0.5, fract(gl_FragCoord.y / 3.0));
                c *= 1.0 + 0.08 * a * smoothstep(0.98, 1.0, fract(uv.y - t * 0.25));
              } else if (uFx == 9) { // super 8
                vec2 u = uv + vec2(0.0, (noise1(t * 6.0) - 0.5) * 0.008 * a);
                c = tex(zoom(u, 1.02));
                c = mix(c, c * vec3(1.1, 1.0, 0.8) + vec3(0.04, 0.02, 0.0), a);
                c *= 0.93 + 0.07 * noise1(t * 20.0);
                c += (hash(uv * uRes + t) - 0.5) * 0.1 * a;
                c *= 1.0 - 0.45 * a * smoothstep(0.35, 0.8, distance(uv, vec2(0.5)));
              } else if (uFx == 10) { // colour split
                float d = 0.014 * a * (0.6 + 0.4 * sin(t * 7.0));
                c = vec3(tex(uv + vec2(d, 0.0)).r, tex(uv).g, tex(uv - vec2(d, 0.0)).b);
              } else if (uFx == 11) { // glitch
                vec2 block = floor(uv * vec2(6.0, 22.0));
                float n = hash(vec2(block.y, floor(t * 14.0)));
                vec2 u = uv;
                if (n > 1.0 - 0.35 * a) u.x += (hash(block + floor(t * 14.0)) - 0.5) * 0.25 * a;
                c = vec3(tex(u + vec2(0.01 * a, 0.0)).r, tex(u).g, tex(u - vec2(0.01 * a, 0.0)).b);
              } else if (uFx == 12) { // pixelate
                vec2 cell = vec2(mix(1.0, 26.0, a)) / uRes;
                c = tex((floor(uv / cell) + 0.5) * cell);
              } else if (uFx == 13) { // static
                float s = hash(uv * uRes + floor(t * 60.0));
                c = mix(c, vec3(s), 0.45 * a);
                c *= 1.0 - 0.15 * a * step(0.5, fract(uv.y * 80.0 + t * 20.0));
              } else if (uFx == 14) { // slice
                float band = floor(uv.y * 7.0 + floor(t * 9.0));
                c = tex(uv + vec2((hash(vec2(band, 3.1)) - 0.5) * 0.18 * a, 0.0));
              } else if (uFx == 15) { // light leak
                vec2 p1 = vec2(0.15 + 0.25 * sin(t * 0.6), 0.85);
                vec2 p2 = vec2(0.9, 0.2 + 0.2 * cos(t * 0.5));
                vec3 leak = vec3(1.0, 0.55, 0.22) * smoothstep(0.75, 0.0, distance(uv, p1)) + vec3(1.0, 0.35, 0.45) * smoothstep(0.6, 0.0, distance(uv, p2)) * 0.7;
                c = 1.0 - (1.0 - c) * (1.0 - leak * 0.8 * a);
              } else if (uFx == 16) { // strobe
                c = mix(c, vec3(1.0), step(0.5, fract(t * 7.0)) * 0.65 * a);
              } else if (uFx == 17) { // soft glow
                vec3 b = blur(uv, 0.012);
                c += max(b - 0.55, 0.0) * 1.6 * a;
              } else if (uFx == 18) { // dreamy
                vec3 b = (blur(uv, 0.006) + blur(uv, 0.014)) * 0.5;
                c = mix(c, b, 0.55 * a) + 0.06 * a;
              } else if (uFx == 19) { // sunbeam
                vec2 d = uv - vec2(0.05, 1.05);
                float rays = pow(max(0.0, sin(atan(d.y, d.x) * 22.0 + t * 0.8)), 6.0);
                c += vec3(1.0, 0.82, 0.55) * rays * smoothstep(1.3, 0.0, length(d)) * 0.35 * a;
              } else if (uFx == 20) { // mono flash
                c = mix(c, vec3(dot(c, LUMA)), step(0.5, fract(t * 2.0)) * a);
              } else if (uFx == 21) { // colour cycle (YIQ hue rotation)
                float h = t * 1.6 * a;
                vec3 yiq = mat3(0.299, 0.596, 0.211, 0.587, -0.274, -0.523, 0.114, -0.322, 0.312) * c;
                float cs = cos(h), sn = sin(h);
                yiq.yz = vec2(yiq.y * cs - yiq.z * sn, yiq.y * sn + yiq.z * cs);
                c = mat3(1.0, 1.0, 1.0, 0.956, -0.272, -1.106, 0.621, -0.647, 1.703) * yiq;
              } else if (uFx == 22) { // negative
                c = mix(c, 1.0 - c, a);
              } else if (uFx == 23) { // duotone
                float l = dot(c, LUMA);
                c = mix(c, mix(vec3(0.08, 0.09, 0.3), vec3(1.0, 0.76, 0.56), l), a);
              } else if (uFx == 24) { // colour pop: keep reds, grey the rest
                float l = dot(c, LUMA);
                float redness = smoothstep(0.08, 0.25, c.r - max(c.g, c.b));
                c = mix(c, mix(vec3(l), c, redness), a);
              } else if (uFx == 25) { // cinema bars
                float h = 0.13 * a;
                if (uv.y < h || uv.y > 1.0 - h) c = vec3(0.0);
              } else if (uFx == 26) { // mirror
                if (a > 0.05) c = tex(vec2(uv.x < 0.5 ? uv.x : 1.0 - uv.x, uv.y));
              } else if (uFx == 27) { // split 2
                if (a > 0.05) c = tex(vec2(uv.x, fract(uv.y * 2.0) * 0.5 + 0.25));
              } else if (uFx == 28) { // split 4
                if (a > 0.05) c = tex(fract(uv * 2.0));
              } else if (uFx == 29) { // kaleidoscope
                vec2 p = (uv - 0.5) * vec2(uRes.x / uRes.y, 1.0);
                float ang = atan(p.y, p.x) + t * 0.3;
                float seg = PI / 3.0;
                ang = mod(ang, seg);
                ang = abs(ang - seg * 0.5);
                vec2 q = length(p) * vec2(cos(ang), sin(ang)) / vec2(uRes.x / uRes.y, 1.0) + 0.5;
                c = mix(c, tex(q), a);
              } else if (uFx == 30) { // soft frame
                float d = smoothstep(0.25, 0.7, distance(uv, vec2(0.5)));
                c = mix(c, (blur(uv, 0.012) + blur(uv, 0.024)) * 0.5 * 0.72, d * a);
              } else if (uFx == 100) { // whip blur
                vec3 s = vec3(0.0);
                for (int i = 0; i < 12; i++) s += tex(uv + uDir * (float(i) / 11.0 - 0.5) * 0.12 * a);
                c = s / 12.0;
              }
              gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
            }
        """
