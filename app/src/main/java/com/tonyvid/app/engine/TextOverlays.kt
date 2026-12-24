package com.tonyvid.app.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.StaticOverlaySettings
import com.tonyvid.core.model.TextAlign
import com.tonyvid.core.model.TextAnimation
import com.tonyvid.core.model.TextBackground
import com.tonyvid.core.model.TextFont
import com.tonyvid.core.model.TextItem
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The current text items, shared with the overlays. The preview updates this when text is
 * edited, so a change shows without rebuilding the whole composition.
 */
class TextStore(items: List<TextItem>) {
    @Volatile
    private var byId: Map<String, TextItem> = items.associateBy { it.id }

    fun set(items: List<TextItem>) {
        byId = items.associateBy { it.id }
    }

    operator fun get(id: String): TextItem? = byId[id]
}

private val fontCache = HashMap<String, Typeface>()

/** Draws text items to bitmaps sized for an output whose shorter side is [shortSidePx]. */
class TextRenderer(private val shortSidePx: Int) {

    private val cache = LruCache<Any, Bitmap>(24)

    /** Renders [item], showing only its first [chars] characters (for the typewriter effect). */
    fun render(item: TextItem, chars: Int = item.text.length): Bitmap {
        val key = item.copy(startUs = 0, durationUs = 0, x = 0f, y = 0f, animationIn = TextAnimation.NONE, animationOut = TextAnimation.NONE) to chars
        cache.get(key)?.let { return it }
        return draw(item, item.text.take(chars)).also { cache.put(key, it) }
    }

    private fun draw(item: TextItem, text: String): Bitmap {
        val textSize = max(4f, item.size * shortSidePx)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            color = item.colorArgb.toInt()
            typeface = item.fontPath?.let { customTypeface(it) } ?: typefaceFor(item.font)
        }
        val content = text.ifEmpty { " " }
        val maxWidth = (shortSidePx * 1.6f).toInt()
        val lineWidth = content.split('\n').maxOf { ceil(paint.measureText(it)).toInt() }.coerceIn(1, maxWidth)
        val alignment = when (item.align) {
            TextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val layout = StaticLayout.Builder.obtain(content, 0, content.length, paint, lineWidth)
            .setAlignment(alignment)
            .setIncludePad(false)
            .build()

        val pad = textSize * 0.45f
        val width = (layout.width + pad * 2).toInt().coerceAtLeast(1)
        val height = (layout.height + pad * 2).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (item.background == TextBackground.BOX) {
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.accentArgb.toInt() }
            val inset = pad * 0.35f
            canvas.drawRoundRect(RectF(inset, inset, width - inset, height - inset), textSize * 0.25f, textSize * 0.25f, boxPaint)
        }
        canvas.translate(pad, pad)
        when (item.background) {
            TextBackground.OUTLINE -> {
                val stroke = TextPaint(paint).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = textSize * 0.14f
                    strokeJoin = Paint.Join.ROUND
                    color = item.accentArgb.toInt()
                }
                StaticLayout.Builder.obtain(content, 0, content.length, stroke, lineWidth)
                    .setAlignment(alignment).setIncludePad(false).build().draw(canvas)
            }
            TextBackground.SHADOW -> paint.setShadowLayer(textSize * 0.12f, 0f, textSize * 0.05f, (item.accentArgb.toInt() and 0x00FFFFFF) or (0xB0 shl 24))
            else -> Unit
        }
        layout.draw(canvas)
        return bitmap
    }

    private fun customTypeface(path: String): Typeface? = synchronized(fontCache) {
        fontCache.getOrPut(path) { runCatching { Typeface.createFromFile(path) }.getOrNull() ?: return null }
    }

    private fun typefaceFor(font: TextFont): Typeface = when (font) {
        TextFont.SANS -> Typeface.create("sans-serif", Typeface.NORMAL)
        TextFont.SANS_BOLD -> Typeface.create("sans-serif", Typeface.BOLD)
        TextFont.SERIF -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        TextFont.MONO -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        TextFont.CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
}

/** How a text item looks at one moment: its in/out animation state. */
internal data class TextFrame(val visible: Boolean, val alpha: Float, val scale: Float, val offsetY: Float, val chars: Int)

internal fun textFrameAt(item: TextItem, timeUs: Long): TextFrame {
    if (!item.isVisibleAt(timeUs)) return TextFrame(false, 0f, 1f, 0f, 0)
    val animUs = min(400_000L, item.durationUs / 3).coerceAtLeast(1)
    val pIn = ((timeUs - item.startUs).toFloat() / animUs).coerceIn(0f, 1f)
    val pOut = ((item.endUs - timeUs).toFloat() / animUs).coerceIn(0f, 1f)
    var alpha = 1f
    var scale = 1f
    var offsetY = 0f
    var chars = item.text.length

    fun apply(animation: TextAnimation, p: Float) {
        if (p >= 1f) return
        val e = easeOutCubic(p)
        when (animation) {
            TextAnimation.NONE -> Unit
            TextAnimation.FADE -> alpha *= e
            TextAnimation.SLIDE -> { alpha *= e; offsetY += (1f - e) * 0.06f }
            TextAnimation.POP -> { alpha *= min(1f, p * 2f); scale *= 0.5f + 0.5f * easeOutBack(p) }
            TextAnimation.TYPEWRITER -> Unit
        }
    }
    apply(item.animationIn, pIn)
    apply(if (item.animationOut == TextAnimation.TYPEWRITER) TextAnimation.FADE else item.animationOut, pOut)

    if (item.animationIn == TextAnimation.TYPEWRITER) {
        // Types at up to 20 characters a second, finishing by half the item's duration.
        val typeUs = min(item.text.length * 50_000L, item.durationUs / 2).coerceAtLeast(1)
        val p = ((timeUs - item.startUs).toFloat() / typeUs).coerceIn(0f, 1f)
        chars = ceil(p * item.text.length).toInt()
    }
    return TextFrame(true, alpha, scale, offsetY, chars)
}

private fun easeOutCubic(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)

private fun easeOutBack(t: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val u = t - 1f
    return 1f + c3 * u * u * u + c1 * u * u
}

/** One text item drawn over the video, positioned and animated per frame. */
@UnstableApi
class TextItemOverlay(
    private val itemId: String,
    private val store: TextStore,
    private val renderer: TextRenderer,
) : BitmapOverlay() {

    private val empty: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val item = store[itemId] ?: return empty
        val frame = textFrameAt(item, presentationTimeUs)
        if (!frame.visible || frame.chars == 0) return empty
        return renderer.render(item, frame.chars)
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val item = store[itemId] ?: return HIDDEN
        val frame = textFrameAt(item, presentationTimeUs)
        if (!frame.visible) return HIDDEN
        return StaticOverlaySettings.Builder()
            .setAlphaScale(frame.alpha)
            .setScale(frame.scale, frame.scale)
            .setBackgroundFrameAnchor(item.x * 2f - 1f, 1f - (item.y + frame.offsetY) * 2f)
            .build()
    }

    private companion object {
        val HIDDEN: OverlaySettings = StaticOverlaySettings.Builder().setAlphaScale(0f).build()
    }
}
