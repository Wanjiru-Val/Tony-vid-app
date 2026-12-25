package com.tonyvid.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class MaskShape(val label: String) { NONE("None"), RECTANGLE("Rectangle"), ELLIPSE("Circle"), LINEAR("Linear") }

/**
 * Removes a background colour (green screen).
 *
 * @property colorArgb The colour to remove.
 * @property tolerance How far from that colour still counts as background, 0–1.
 * @property softness Width of the soft edge, 0–1.
 * @property spill How much leftover key colour to remove from the edges, 0–1.
 */
@Serializable
data class ChromaKey(
    val enabled: Boolean = false,
    val colorArgb: Long = 0xFF00FF00,
    val tolerance: Float = 0.35f,
    val softness: Float = 0.1f,
    val spill: Float = 0.5f,
)

/** Shows only part of a layer. Sizes are fractions of the layer; [feather] softens the edge. */
@Serializable
data class Mask(
    val shape: MaskShape = MaskShape.NONE,
    val width: Float = 0.8f,
    val height: Float = 0.8f,
    val feather: Float = 0.1f,
    val invert: Boolean = false,
    /** For [MaskShape.LINEAR]: the angle of the dividing line, in degrees. */
    val angle: Float = 0f,
)

/**
 * How a picture-in-picture layer sits on the canvas.
 *
 * @property x Centre, 0 (left) to 1 (right).
 * @property y Centre, 0 (top) to 1 (bottom).
 * @property scale Layer width as a fraction of the canvas width.
 */
@Serializable
data class OverlayStyle(
    val x: Float = 0.7f,
    val y: Float = 0.3f,
    val scale: Float = 0.45f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
    val chromaKey: ChromaKey = ChromaKey(),
    val mask: Mask = Mask(),
)

/** Sound clean-up and character presets. */
@Serializable
enum class AudioEffect(val label: String) {
    NONE("None"),
    VOICE_CLARITY("Voice clarity"),
    NOISE_GATE("Reduce background noise"),
    REDUCE_RUMBLE("Cut rumble"),
    BASS_BOOST("Bass boost"),
    TREBLE_BOOST("Treble boost"),
    TELEPHONE("Telephone"),
    VOICE_HIGH("Chipmunk"),
    VOICE_LOW("Deep voice"),
    ROBOT("Robot"),
    ECHO("Echo"),
    MEGAPHONE("Megaphone"),
}
