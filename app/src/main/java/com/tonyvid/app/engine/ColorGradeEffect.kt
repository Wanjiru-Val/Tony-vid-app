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
import com.tonyvid.core.model.GradeParams

/** Applies a clip's filter and colour adjustments in one GPU pass. */
@UnstableApi
class ColorGradeEffect(private val params: GradeParams) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr)

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = params == GradeParams.IDENTITY

    private inner class Program(private val useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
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
                val p = params
                glProgram.use()
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                glProgram.setFloatsUniform("uTexel", floatArrayOf(1f / width, 1f / height))
                glProgram.setFloatUniform("uExposure", p.exposure)
                glProgram.setFloatUniform("uContrast", p.contrast)
                glProgram.setFloatUniform("uSaturation", p.saturation)
                glProgram.setFloatUniform("uTemperature", p.temperature)
                glProgram.setFloatUniform("uTint", p.tint)
                glProgram.setFloatUniform("uHighlights", p.highlights)
                glProgram.setFloatUniform("uShadows", p.shadows)
                glProgram.setFloatUniform("uVignette", p.vignette)
                glProgram.setFloatUniform("uSharpen", p.sharpen)
                glProgram.setFloatUniform("uFade", p.fade)
                glProgram.setFloatUniform("uSepia", p.sepia)
                glProgram.setFloatsUniform("uShadowTint", p.shadowTint.toFloatArray())
                glProgram.setFloatsUniform("uHighlightTint", p.highlightTint.toFloatArray())
                // HDR frames carry values above 1; don't clip them.
                glProgram.setFloatUniform("uMaxValue", if (useHdr) 100f else 1f)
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
            uniform vec2 uTexel;
            uniform float uExposure;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uTemperature;
            uniform float uTint;
            uniform float uHighlights;
            uniform float uShadows;
            uniform float uVignette;
            uniform float uSharpen;
            uniform float uFade;
            uniform float uSepia;
            uniform vec3 uShadowTint;
            uniform vec3 uHighlightTint;
            uniform float uMaxValue;
            varying vec2 vTexCoord;

            const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

            void main() {
              vec4 src = texture2D(uTexSampler, vTexCoord);
              vec3 c = src.rgb;

              if (uSharpen > 0.0) {
                vec3 blur = (texture2D(uTexSampler, vTexCoord + vec2(uTexel.x, 0.0)).rgb
                           + texture2D(uTexSampler, vTexCoord - vec2(uTexel.x, 0.0)).rgb
                           + texture2D(uTexSampler, vTexCoord + vec2(0.0, uTexel.y)).rgb
                           + texture2D(uTexSampler, vTexCoord - vec2(0.0, uTexel.y)).rgb) * 0.25;
                c += (c - blur) * uSharpen * 2.0;
              }

              c *= pow(2.0, uExposure * 1.5);
              c += vec3(uTemperature, 0.0, -uTemperature) * 0.12;
              c += vec3(0.0, uTint, 0.0) * 0.08;

              float l = dot(clamp(c, 0.0, 1.0), LUMA);
              float shadowMask = 1.0 - smoothstep(0.0, 0.5, l);
              float highlightMask = smoothstep(0.5, 1.0, l);
              c += uShadows * shadowMask * 0.3;
              c += uHighlights * highlightMask * 0.3;
              c += uShadowTint * shadowMask + uHighlightTint * highlightMask;

              c = (c - 0.5) * (1.0 + uContrast) + 0.5;

              l = dot(c, LUMA);
              c = mix(vec3(l), c, 1.0 + uSaturation);

              vec3 sepia = vec3(dot(c, vec3(0.393, 0.769, 0.189)), dot(c, vec3(0.349, 0.686, 0.168)), dot(c, vec3(0.272, 0.534, 0.131)));
              c = mix(c, sepia, uSepia);

              c = c * (1.0 - uFade) + uFade;

              if (uVignette > 0.0) {
                float d = distance(vTexCoord, vec2(0.5)) * 1.414;
                c *= 1.0 - uVignette * smoothstep(0.35, 1.0, d);
              }

              gl_FragColor = vec4(clamp(c, 0.0, uMaxValue), src.a);
            }
        """
    }
}
