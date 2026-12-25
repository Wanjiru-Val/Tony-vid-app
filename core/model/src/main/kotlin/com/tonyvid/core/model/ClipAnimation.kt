package com.tonyvid.core.model

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.sin

@Serializable
enum class AnimKind(val label: String) { IN("In"), OUT("Out"), COMBO("Combo") }

/** Clip animations: how a clip enters, leaves, or moves throughout. */
@Serializable
enum class ClipAnim(val label: String, val kind: AnimKind) {
    FADE_IN("Fade in", AnimKind.IN),
    ZOOM_IN("Zoom in", AnimKind.IN),
    ZOOM_OUT_IN("Shrink in", AnimKind.IN),
    SLIDE_LEFT_IN("Slide left", AnimKind.IN),
    SLIDE_RIGHT_IN("Slide right", AnimKind.IN),
    SLIDE_UP_IN("Slide up", AnimKind.IN),
    SLIDE_DOWN_IN("Slide down", AnimKind.IN),
    SPIN_IN("Spin in", AnimKind.IN),
    POP_IN("Pop", AnimKind.IN),
    BLUR_IN("Blur in", AnimKind.IN),

    FADE_OUT("Fade out", AnimKind.OUT),
    ZOOM_OUT("Zoom out", AnimKind.OUT),
    SHRINK_OUT("Shrink out", AnimKind.OUT),
    SLIDE_LEFT_OUT("Slide left", AnimKind.OUT),
    SLIDE_RIGHT_OUT("Slide right", AnimKind.OUT),
    SLIDE_UP_OUT("Slide up", AnimKind.OUT),
    SLIDE_DOWN_OUT("Slide down", AnimKind.OUT),
    SPIN_OUT("Spin out", AnimKind.OUT),
    BLUR_OUT("Blur out", AnimKind.OUT),

    ROCK("Rock", AnimKind.COMBO),
    PULSE("Pulse", AnimKind.COMBO),
    SWAY("Sway", AnimKind.COMBO),
    BREATHE("Breathe", AnimKind.COMBO),
}

/** A clip's animations. In and out last [inUs]/[outUs]; a combo runs for the whole clip. */
@Serializable
data class ClipAnimations(
    val animIn: ClipAnim? = null,
    val inUs: Micros = 500_000L,
    val animOut: ClipAnim? = null,
    val outUs: Micros = 500_000L,
    val combo: ClipAnim? = null,
) {
    val isEmpty: Boolean get() = animIn == null && animOut == null && combo == null

    fun with(anim: ClipAnim?, kind: AnimKind): ClipAnimations = when (kind) {
        AnimKind.IN -> copy(animIn = anim)
        AnimKind.OUT -> copy(animOut = anim)
        AnimKind.COMBO -> copy(combo = anim)
    }
}

/** What an animation does to the picture at one moment. */
data class AnimFrame(val transform: Transform = Transform.IDENTITY, val toBlack: Float = 0f, val blur: Float = 0f)

private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)

private fun backOut(t: Float): Float {
    val c1 = 1.70158f
    val u = t - 1f
    return 1f + (c1 + 1f) * u * u * u + c1 * u * u
}

/** The animation state [localUs] into a clip lasting [durationUs]. */
fun ClipAnimations.frameAt(localUs: Micros, durationUs: Micros): AnimFrame {
    if (isEmpty) return AnimFrame()
    var scale = 1f
    var x = 0f
    var y = 0f
    var rot = 0f
    var black = 0f
    var blur = 0f

    // Keep in and out from overlapping on short clips.
    val inLen = inUs.coerceAtMost(durationUs / 2).coerceAtLeast(1)
    val outLen = outUs.coerceAtMost(durationUs / 2).coerceAtLeast(1)

    animIn?.let { a ->
        if (localUs < inLen) {
            val p = localUs.toFloat() / inLen // 0 at start → 1 when settled
            val e = easeOut(p)
            val r = 1f - e // remaining
            when (a) {
                ClipAnim.FADE_IN -> black = maxOf(black, r)
                ClipAnim.ZOOM_IN -> scale *= 1f + 0.35f * r
                ClipAnim.ZOOM_OUT_IN -> scale *= 1f - 0.4f * r
                ClipAnim.SLIDE_LEFT_IN -> x += r
                ClipAnim.SLIDE_RIGHT_IN -> x -= r
                ClipAnim.SLIDE_UP_IN -> y += r
                ClipAnim.SLIDE_DOWN_IN -> y -= r
                ClipAnim.SPIN_IN -> { rot -= 180f * r; scale *= (0.05f + 0.95f * e) }
                ClipAnim.POP_IN -> scale *= 0.4f + 0.6f * backOut(p)
                ClipAnim.BLUR_IN -> blur = maxOf(blur, r)
                else -> Unit
            }
        }
    }
    animOut?.let { a ->
        val fromEnd = durationUs - localUs
        if (fromEnd < outLen) {
            val p = 1f - fromEnd.toFloat() / outLen // 0 when it starts leaving → 1 at the end
            val e = p * p * p
            when (a) {
                ClipAnim.FADE_OUT -> black = maxOf(black, e)
                ClipAnim.ZOOM_OUT -> scale *= 1f + 0.35f * e
                ClipAnim.SHRINK_OUT -> scale *= 1f - 0.4f * e
                ClipAnim.SLIDE_LEFT_OUT -> x -= e
                ClipAnim.SLIDE_RIGHT_OUT -> x += e
                ClipAnim.SLIDE_UP_OUT -> y -= e
                ClipAnim.SLIDE_DOWN_OUT -> y += e
                ClipAnim.SPIN_OUT -> { rot += 180f * e; scale *= 1f - 0.95f * e }
                ClipAnim.BLUR_OUT -> blur = maxOf(blur, e)
                else -> Unit
            }
        }
    }
    combo?.let { a ->
        val s = localUs / 1_000_000f
        when (a) {
            ClipAnim.ROCK -> { rot += 4f * sin(s * 2f * PI.toFloat() * 0.8f); scale *= 1.08f }
            ClipAnim.PULSE -> scale *= 1.04f + 0.04f * sin(s * 2f * PI.toFloat() * 1.5f)
            ClipAnim.SWAY -> { x += 0.025f * sin(s * 2f * PI.toFloat() * 0.5f); scale *= 1.07f }
            ClipAnim.BREATHE -> scale *= 1.03f + 0.03f * sin(s * 2f * PI.toFloat() * 0.25f)
            else -> Unit
        }
    }
    return AnimFrame(Transform(scale, x, y, rot), black.coerceIn(0f, 1f), blur.coerceIn(0f, 1f))
}
