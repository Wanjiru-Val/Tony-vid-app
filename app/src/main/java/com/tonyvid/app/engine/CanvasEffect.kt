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
import com.tonyvid.core.model.FitMode

/**
 * Places a clip on the project canvas: scales it to fit or fill an output of [outputWidth] x
 * [outputHeight], and paints the uncovered area with a solid colour or a blurred, enlarged copy
 * of the clip. Every clip gets this effect, so all clips share one output size.
 */
@UnstableApi
class CanvasEffect(
    private val outputWidth: Int,
    private val outputHeight: Int,
    private val fit: FitMode,
    private val blurBackground: Boolean,
    /** Background colour as 0xAARRGGBB, used when [blurBackground] is false. */
    private val backgroundArgb: Long,
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr)

    private inner class Program(useHdr: Boolean) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {

        private val glProgram: GlProgram = try {
            GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }

        private var inputWidth = 1
        private var inputHeight = 1

        init {
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
            )
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            this.inputWidth = inputWidth
            this.inputHeight = inputHeight
            return Size(outputWidth, outputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                val content = contentScale(fit)
                val fill = contentScale(FitMode.FILL)
                glProgram.use()
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                glProgram.setFloatsUniform("uContentScale", content)
                glProgram.setFloatsUniform("uFillScale", fill)
                glProgram.setIntUniform("uBlur", if (blurBackground) 1 else 0)
                glProgram.setFloatsUniform("uBgColor", argbToRgba(backgroundArgb))
                // Blur radius scales with the frame so it looks the same at every resolution.
                glProgram.setFloatsUniform("uBlurStep", floatArrayOf(0.012f / fill[0], 0.012f / fill[1]))
                glProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        /** Size of the clip relative to the canvas (1 = edge to edge) on each axis. */
        private fun contentScale(mode: FitMode): FloatArray {
            val inAspect = inputWidth.toFloat() / inputHeight
            val outAspect = outputWidth.toFloat() / outputHeight
            val wider = inAspect > outAspect
            return when (mode) {
                FitMode.FIT -> if (wider) floatArrayOf(1f, outAspect / inAspect) else floatArrayOf(inAspect / outAspect, 1f)
                FitMode.FILL -> if (wider) floatArrayOf(inAspect / outAspect, 1f) else floatArrayOf(1f, outAspect / inAspect)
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
        fun argbToRgba(argb: Long): FloatArray = floatArrayOf(
            ((argb shr 16) and 0xFF) / 255f,
            ((argb shr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
            ((argb shr 24) and 0xFF) / 255f,
        )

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
            uniform vec2 uContentScale;
            uniform vec2 uFillScale;
            uniform int uBlur;
            uniform vec4 uBgColor;
            uniform vec2 uBlurStep;
            varying vec2 vTexCoord;

            void main() {
              vec2 centred = vTexCoord - 0.5;
              vec2 content = centred / uContentScale;
              if (abs(content.x) <= 0.5 && abs(content.y) <= 0.5) {
                gl_FragColor = texture2D(uTexSampler, content + 0.5);
                return;
              }
              if (uBlur == 0) {
                gl_FragColor = uBgColor;
                return;
              }
              // Blurred, enlarged and slightly darkened copy of the frame behind it.
              vec2 base = centred / uFillScale + 0.5;
              vec3 sum = vec3(0.0);
              float weight = 0.0;
              for (int x = -4; x <= 4; x++) {
                for (int y = -4; y <= 4; y++) {
                  float w = exp(-float(x * x + y * y) / 12.0);
                  vec2 uv = clamp(base + vec2(float(x), float(y)) * uBlurStep, 0.0, 1.0);
                  sum += texture2D(uTexSampler, uv).rgb * w;
                  weight += w;
                }
              }
              gl_FragColor = vec4(sum / weight * 0.65, 1.0);
            }
        """
    }
}
