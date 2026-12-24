package com.tonyvid.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class TextFont(val label: String) { SANS("Sans"), SANS_BOLD("Bold"), SERIF("Serif"), MONO("Mono"), CONDENSED("Condensed") }

@Serializable
enum class TextBackground(val label: String) { NONE("Plain"), OUTLINE("Outline"), SHADOW("Shadow"), BOX("Box") }

@Serializable
enum class TextAlign { LEFT, CENTER, RIGHT }

@Serializable
enum class TextAnimation(val label: String) { NONE("None"), FADE("Fade"), SLIDE("Slide"), POP("Pop"), TYPEWRITER("Typewriter") }

/**
 * A title or caption shown over the video between [startUs] and [endUs].
 *
 * @property x Horizontal centre, 0 (left edge) to 1 (right edge).
 * @property y Vertical centre, 0 (top) to 1 (bottom).
 * @property size Text height as a fraction of the canvas's shorter side.
 */
@Serializable
data class TextItem(
    val id: String,
    val text: String,
    val startUs: Micros,
    val durationUs: Micros = 3 * MICROS_PER_SECOND,
    val x: Float = 0.5f,
    val y: Float = 0.8f,
    val size: Float = 0.07f,
    val colorArgb: Long = 0xFFFFFFFF,
    val accentArgb: Long = 0xFF000000,
    val font: TextFont = TextFont.SANS_BOLD,
    val background: TextBackground = TextBackground.SHADOW,
    val align: TextAlign = TextAlign.CENTER,
    val animationIn: TextAnimation = TextAnimation.FADE,
    val animationOut: TextAnimation = TextAnimation.FADE,
    /** A font file imported into app storage; overrides [font] when set. */
    val fontPath: String? = null,
    /** Made by auto-captions; captions can be restyled, removed or exported as subtitles together. */
    val isCaption: Boolean = false,
) {
    val endUs: Micros get() = startUs + durationUs

    fun isVisibleAt(timeUs: Micros) = timeUs in startUs until endUs
}
