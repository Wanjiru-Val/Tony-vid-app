package com.tonyvid.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.opengl.GLES20
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.StaticOverlaySettings
import com.tonyvid.core.model.ChromaKey
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.Mask
import com.tonyvid.core.model.MaskShape
import com.tonyvid.core.model.OverlayStyle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private fun OverlayStyle.settings(alpha: Float): OverlaySettings = StaticOverlaySettings.Builder()
    .setAlphaScale(alpha)
    .setBackgroundFrameAnchor(x * 2f - 1f, 1f - y * 2f)
    // Overlay rotation is counter-clockwise; ours is clockwise.
    .setRotationDegrees(-rotation)
    .build()

private val HIDDEN: OverlaySettings = StaticOverlaySettings.Builder().setAlphaScale(0f).build()

/**
 * A photo or sticker layer drawn over the video between its start and end. The mask and chroma
 * key are applied once on the CPU when the bitmap is loaded.
 */
@UnstableApi
class ImageLayerOverlay(
    private val context: Context,
    private val clip: Clip,
    private val canvasWidth: Int,
) : BitmapOverlay() {

    private var bitmap: Bitmap? = null
    private val empty = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        if (presentationTimeUs !in clip.startUs until clip.endUs) return empty
        return bitmap ?: load().also { bitmap = it }
    }

    private fun load(): Bitmap {
        val targetWidth = (canvasWidth * clip.overlay.scale).roundToInt().coerceAtLeast(2)
        val source = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, Uri.parse(clip.mediaUri))) { d, info, _ ->
            val h = (info.size.height * targetWidth.toFloat() / info.size.width).roundToInt().coerceAtLeast(2)
            d.setTargetSize(targetWidth, h)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.isMutableRequired = true
        }
        if (clip.overlay.chromaKey.enabled) keyOut(source, clip.overlay.chromaKey)
        return applyMask(source, clip.overlay.mask)
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        if (presentationTimeUs in clip.startUs until clip.endUs) clip.overlay.settings(clip.overlay.opacity) else HIDDEN
}

/** Removes pixels close to the key colour (CPU version, for still images). */
private fun keyOut(bitmap: Bitmap, key: ChromaKey) {
    val w = bitmap.width
    val h = bitmap.height
    val px = IntArray(w * h)
    bitmap.getPixels(px, 0, w, 0, 0, w, h)
    val (kcb, kcr) = chroma((key.colorArgb shr 16 and 0xFF).toInt(), (key.colorArgb shr 8 and 0xFF).toInt(), (key.colorArgb and 0xFF).toInt())
    for (i in px.indices) {
        val c = px[i]
        val r = c shr 16 and 0xFF
        val g = c shr 8 and 0xFF
        val b = c and 0xFF
        val (cb, cr) = chroma(r, g, b)
        val d = sqrt((cb - kcb) * (cb - kcb) + (cr - kcr) * (cr - kcr))
        val a = smoothstep(key.tolerance * 0.5f, key.tolerance * 0.5f + key.softness * 0.5f + 0.001f, d)
        px[i] = ((a * (c ushr 24)).toInt() shl 24) or (c and 0xFFFFFF)
    }
    bitmap.setPixels(px, 0, w, 0, 0, w, h)
}

private fun chroma(r: Int, g: Int, b: Int): Pair<Float, Float> {
    val rf = r / 255f
    val gf = g / 255f
    val bf = b / 255f
    return (-0.169f * rf - 0.331f * gf + 0.5f * bf) to (0.5f * rf - 0.419f * gf - 0.081f * bf)
}

private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Cuts the bitmap to the mask shape with a soft edge, returning a new bitmap. */
private fun applyMask(src: Bitmap, mask: Mask): Bitmap {
    if (mask.shape == MaskShape.NONE) return src
    val w = src.width.toFloat()
    val h = src.height.toFloat()
    val alpha = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val c = Canvas(alpha)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val feather = max(1f, mask.feather * min(w, h) * 0.5f)
    when (mask.shape) {
        MaskShape.ELLIPSE -> {
            val r = max(mask.width * w, mask.height * h) / 2f
            paint.shader = RadialGradient(w / 2, h / 2, r, intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0), floatArrayOf(0f, max(0f, 1f - feather / r), 1f), Shader.TileMode.CLAMP)
            c.save()
            c.scale(mask.width * w / max(mask.width * w, mask.height * h), mask.height * h / max(mask.width * w, mask.height * h), w / 2, h / 2)
            c.drawCircle(w / 2, h / 2, r, paint)
            c.restore()
        }
        MaskShape.RECTANGLE -> {
            paint.maskFilter = android.graphics.BlurMaskFilter(feather, android.graphics.BlurMaskFilter.Blur.NORMAL)
            val rw = mask.width * w
            val rh = mask.height * h
            c.drawRect(RectF((w - rw) / 2, (h - rh) / 2, (w + rw) / 2, (h + rh) / 2), paint.apply { color = 0xFF000000.toInt() })
        }
        MaskShape.LINEAR -> {
            paint.shader = LinearGradient(0f, h / 2 - feather, 0f, h / 2 + feather, 0xFF000000.toInt(), 0, Shader.TileMode.CLAMP)
            c.save()
            c.rotate(mask.angle, w / 2, h / 2)
            c.drawRect(-w, -h, w * 2, h * 2, paint)
            c.restore()
        }
        MaskShape.NONE -> Unit
    }
    if (mask.invert) {
        c.drawColor(0xFF000000.toInt(), PorterDuff.Mode.XOR)
    }
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val oc = Canvas(out)
    oc.drawBitmap(src, Matrix(), null)
    oc.drawBitmap(alpha, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
    return out
}

/** Chroma key and mask for a video layer, run on the GPU per frame. */
@UnstableApi
class LayerAlphaEffect(private val key: ChromaKey, private val mask: Mask) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr)

    override fun isNoOp(inputWidth: Int, inputHeight: Int) = !key.enabled && mask.shape == MaskShape.NONE

    private inner class Program(useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
        private val glProgram = try {
            GlProgram(VERTEX, FRAGMENT)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }

        init {
            glProgram.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        }

        override fun configure(inputWidth: Int, inputHeight: Int) = Size(inputWidth, inputHeight)

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                glProgram.use()
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                val (cb, cr) = chroma((key.colorArgb shr 16 and 0xFF).toInt(), (key.colorArgb shr 8 and 0xFF).toInt(), (key.colorArgb and 0xFF).toInt())
                glProgram.setIntUniform("uKey", if (key.enabled) 1 else 0)
                glProgram.setFloatsUniform("uKeyChroma", floatArrayOf(cb, cr))
                glProgram.setFloatUniform("uTolerance", key.tolerance * 0.5f)
                glProgram.setFloatUniform("uSoftness", key.softness * 0.5f + 0.001f)
                glProgram.setFloatUniform("uSpill", key.spill)
                glProgram.setIntUniform("uMask", mask.shape.ordinal)
                glProgram.setFloatsUniform("uMaskSize", floatArrayOf(mask.width, mask.height))
                glProgram.setFloatUniform("uFeather", max(0.001f, mask.feather))
                glProgram.setIntUniform("uInvert", if (mask.invert) 1 else 0)
                glProgram.setFloatUniform("uAngle", Math.toRadians(mask.angle.toDouble()).toFloat())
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
        const val VERTEX = """
            attribute vec4 aFramePosition;
            varying vec2 vTexCoord;
            void main() {
              gl_Position = aFramePosition;
              vTexCoord = (aFramePosition.xy + 1.0) * 0.5;
            }
        """
        const val FRAGMENT = """
            precision highp float;
            uniform sampler2D uTexSampler;
            uniform int uKey;
            uniform vec2 uKeyChroma;
            uniform float uTolerance;
            uniform float uSoftness;
            uniform float uSpill;
            uniform int uMask;
            uniform vec2 uMaskSize;
            uniform float uFeather;
            uniform int uInvert;
            uniform float uAngle;
            varying vec2 vTexCoord;

            void main() {
              vec4 c = texture2D(uTexSampler, vTexCoord);
              float a = c.a;
              if (uKey == 1) {
                vec2 ch = vec2(-0.169 * c.r - 0.331 * c.g + 0.5 * c.b, 0.5 * c.r - 0.419 * c.g - 0.081 * c.b);
                float d = distance(ch, uKeyChroma);
                a *= smoothstep(uTolerance, uTolerance + uSoftness, d);
                // Spill: pull the key colour out of what's left.
                float lum = dot(c.rgb, vec3(0.299, 0.587, 0.114));
                float spill = (1.0 - smoothstep(uTolerance, uTolerance + uSoftness * 4.0, d)) * uSpill;
                c.rgb = mix(c.rgb, vec3(lum), spill);
              }
              if (uMask != 0) {
                vec2 p = vTexCoord - 0.5;
                float m = 1.0;
                if (uMask == 1) {
                  vec2 q = abs(p) - uMaskSize * 0.5;
                  m = 1.0 - smoothstep(-uFeather * 0.5, 0.0, max(q.x, q.y));
                } else if (uMask == 2) {
                  float r = length(p / (uMaskSize * 0.5));
                  m = 1.0 - smoothstep(1.0 - uFeather, 1.0, r);
                } else if (uMask == 3) {
                  float s = p.x * sin(uAngle) + p.y * cos(uAngle);
                  m = smoothstep(-uFeather * 0.5, uFeather * 0.5, s);
                }
                if (uInvert == 1) m = 1.0 - m;
                a *= m;
              }
              gl_FragColor = vec4(c.rgb, a);
            }
        """
    }
}

/**
 * Places video layers on the canvas. Media3's compositor draws its first input on top and times
 * the output from it, so layer sequences come first (topmost first) and the main video last.
 */
@UnstableApi
class LayerCompositorSettings(
    private val width: Int,
    private val height: Int,
    /** For each layer input, its clips in time order. */
    private val layers: List<List<Clip>>,
) : VideoCompositorSettings {
    override fun getOutputSize(inputSizes: List<Size>): Size = Size(width, height)

    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        val layer = layers.getOrNull(inputId) ?: return StaticOverlaySettings.Builder().build() // main video
        val clip = layer.firstOrNull { presentationTimeUs in it.startUs until it.endUs } ?: return HIDDEN
        return clip.overlay.settings(clip.overlay.opacity)
    }
}

/** Pixel size of a video layer: [OverlayStyle.scale] of the canvas width, keeping the clip's shape. */
fun layerSize(clip: Clip, canvasWidth: Int): Pair<Int, Int> {
    val w = (canvasWidth * clip.overlay.scale).roundToInt().coerceAtLeast(16) and 1.inv()
    val aspect = if (clip.width > 0 && clip.height > 0) clip.width.toFloat() / clip.height else 16f / 9f
    val h = (w / aspect).roundToInt().coerceAtLeast(16) and 1.inv()
    return w to h
}
