package com.tonyvid.core.model

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos

@Serializable
enum class Easing { LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT }

/**
 * A clip's framing at one moment.
 *
 * @property timeUs Time from the start of the clip on the timeline.
 * @property scale 1 = as placed on the canvas; 2 = twice as large.
 * @property x Horizontal shift as a fraction of the canvas width (positive = right).
 * @property y Vertical shift as a fraction of the canvas height (positive = down).
 * @property rotation Degrees, clockwise.
 * @property opacity 0 (invisible) to 1.
 * @property easing How values move from this keyframe to the next.
 */
@Serializable
data class Keyframe(
    val timeUs: Micros,
    val scale: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
    val easing: Easing = Easing.EASE_IN_OUT,
)

data class Transform(val scale: Float = 1f, val x: Float = 0f, val y: Float = 0f, val rotation: Float = 0f, val opacity: Float = 1f) {
    val isIdentity: Boolean get() = this == IDENTITY

    companion object {
        val IDENTITY = Transform()
    }
}

/** Ready-made camera moves ("Ken Burns"), scaled by [Motion.strength]. */
@Serializable
enum class MotionPreset(val label: String) {
    NONE("None"),
    ZOOM_IN("Zoom in"),
    ZOOM_OUT("Zoom out"),
    PAN_LEFT("Pan left"),
    PAN_RIGHT("Pan right"),
    PAN_UP("Pan up"),
    PAN_DOWN("Pan down"),
    ROTATE("Rotate"),
    CUSTOM("Custom"),
}

/** Movement within a clip: a preset, or custom keyframes when [preset] is [MotionPreset.CUSTOM]. */
@Serializable
data class Motion(
    val preset: MotionPreset = MotionPreset.NONE,
    val strength: Float = 0.5f,
    val keyframes: List<Keyframe> = emptyList(),
) {
    /** Keyframes for a clip lasting [durationUs]. */
    fun keyframesFor(durationUs: Micros): List<Keyframe> {
        val s = strength.coerceIn(0f, 1f)
        val zoom = 1f + 0.4f * s
        // Panning needs some zoom so the edges stay covered.
        val pan = 0.15f * s
        val end = durationUs
        fun pair(a: Keyframe, b: Keyframe) = listOf(a.copy(timeUs = 0, easing = Easing.EASE_IN_OUT), b.copy(timeUs = end))
        return when (preset) {
            MotionPreset.NONE -> emptyList()
            MotionPreset.ZOOM_IN -> pair(Keyframe(0), Keyframe(0, scale = zoom))
            MotionPreset.ZOOM_OUT -> pair(Keyframe(0, scale = zoom), Keyframe(0))
            MotionPreset.PAN_LEFT -> pair(Keyframe(0, scale = 1f + 2 * pan, x = pan), Keyframe(0, scale = 1f + 2 * pan, x = -pan))
            MotionPreset.PAN_RIGHT -> pair(Keyframe(0, scale = 1f + 2 * pan, x = -pan), Keyframe(0, scale = 1f + 2 * pan, x = pan))
            MotionPreset.PAN_UP -> pair(Keyframe(0, scale = 1f + 2 * pan, y = pan), Keyframe(0, scale = 1f + 2 * pan, y = -pan))
            MotionPreset.PAN_DOWN -> pair(Keyframe(0, scale = 1f + 2 * pan, y = -pan), Keyframe(0, scale = 1f + 2 * pan, y = pan))
            MotionPreset.ROTATE -> pair(Keyframe(0, scale = 1.25f), Keyframe(0, scale = 1.25f, rotation = 12f * s))
            MotionPreset.CUSTOM -> keyframes.filter { it.timeUs in 0..durationUs }.sortedBy { it.timeUs }
        }
    }

    /** The framing at [localUs] into a clip lasting [durationUs]. */
    fun transformAt(localUs: Micros, durationUs: Micros): Transform = interpolate(keyframesFor(durationUs), localUs)
}

/** Interpolates between keyframes; before the first or after the last, holds that keyframe. */
fun interpolate(keyframes: List<Keyframe>, timeUs: Micros): Transform {
    if (keyframes.isEmpty()) return Transform.IDENTITY
    val first = keyframes.first()
    if (timeUs <= first.timeUs) return first.toTransform()
    val last = keyframes.last()
    if (timeUs >= last.timeUs) return last.toTransform()
    val i = keyframes.indexOfLast { it.timeUs <= timeUs }
    val a = keyframes[i]
    val b = keyframes[i + 1]
    val span = (b.timeUs - a.timeUs).coerceAtLeast(1)
    val t = ease(a.easing, (timeUs - a.timeUs).toFloat() / span)
    fun lerp(p: Float, q: Float) = p + (q - p) * t
    return Transform(lerp(a.scale, b.scale), lerp(a.x, b.x), lerp(a.y, b.y), lerp(a.rotation, b.rotation), lerp(a.opacity, b.opacity))
}

private fun Keyframe.toTransform() = Transform(scale, x, y, rotation, opacity)

fun ease(easing: Easing, t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return when (easing) {
        Easing.LINEAR -> c
        Easing.EASE_IN -> c * c
        Easing.EASE_OUT -> 1f - (1f - c) * (1f - c)
        Easing.EASE_IN_OUT -> (0.5f - 0.5f * cos(PI * c)).toFloat()
    }
}

@Serializable
enum class TransitionCategory(val label: String) { BASIC("Basic"), MOTION("Motion"), GLITCH("Glitch") }

@Serializable
enum class TransitionType(val label: String, val category: TransitionCategory = TransitionCategory.BASIC) {
    DIP_BLACK("Dip to black"),
    DIP_WHITE("Dip to white"),
    FLASH("Flash"),
    BLUR("Blur"),
    ZOOM("Zoom punch", TransitionCategory.MOTION),
    ZOOM_BLUR("Zoom blur", TransitionCategory.MOTION),
    SPIN("Spin", TransitionCategory.MOTION),
    WHIP_LEFT("Whip left", TransitionCategory.MOTION),
    WHIP_RIGHT("Whip right", TransitionCategory.MOTION),
    WHIP_UP("Whip up", TransitionCategory.MOTION),
    WHIP_DOWN("Whip down", TransitionCategory.MOTION),
    GLITCH("Glitch", TransitionCategory.GLITCH),
    COLOUR_SPLIT("Colour split", TransitionCategory.GLITCH),
    PIXELATE("Pixelate", TransitionCategory.GLITCH),
    SHAKE("Shake", TransitionCategory.GLITCH),
    STROBE("Strobe", TransitionCategory.GLITCH),
}

/** An effect across the cut after a clip, centred on the cut. */
@Serializable
data class Transition(val type: TransitionType, val durationUs: Micros = 600_000L)
