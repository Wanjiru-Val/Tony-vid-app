package com.tonyvid.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class FxCategory(val label: String) { MOTION("Motion"), RETRO("Retro"), GLITCH("Glitch"), LIGHT("Light"), COLOUR("Colour"), FRAME("Frame") }

/** Video effects in the library. They act on the whole picture while they're on the timeline. */
@Serializable
enum class VideoFx(val label: String, val category: FxCategory) {
    SHAKE("Shake", FxCategory.MOTION),
    PULSE("Pulse", FxCategory.MOTION),
    WOBBLE("Wobble", FxCategory.MOTION),
    PUSH_IN("Push in", FxCategory.MOTION),
    ZOOM_BLUR("Zoom blur", FxCategory.MOTION),

    VHS("VHS", FxCategory.RETRO),
    FILM_GRAIN("Film grain", FxCategory.RETRO),
    OLD_FILM("Old film", FxCategory.RETRO),
    SCAN_LINES("Scan lines", FxCategory.RETRO),
    SUPER_8("Super 8", FxCategory.RETRO),

    RGB_SPLIT("Colour split", FxCategory.GLITCH),
    GLITCH("Glitch", FxCategory.GLITCH),
    PIXELATE("Pixelate", FxCategory.GLITCH),
    STATIC("Static", FxCategory.GLITCH),
    SLICE("Slice", FxCategory.GLITCH),

    LIGHT_LEAK("Light leak", FxCategory.LIGHT),
    STROBE("Strobe", FxCategory.LIGHT),
    SOFT_GLOW("Soft glow", FxCategory.LIGHT),
    DREAMY("Dreamy", FxCategory.LIGHT),
    SUNBEAM("Sunbeam", FxCategory.LIGHT),

    MONO_FLASH("Mono flash", FxCategory.COLOUR),
    COLOUR_CYCLE("Colour cycle", FxCategory.COLOUR),
    NEGATIVE("Negative", FxCategory.COLOUR),
    DUOTONE("Duotone", FxCategory.COLOUR),
    COLOUR_POP("Colour pop", FxCategory.COLOUR),

    CINEMA_BARS("Cinema bars", FxCategory.FRAME),
    MIRROR("Mirror", FxCategory.FRAME),
    SPLIT_2("Split 2", FxCategory.FRAME),
    SPLIT_4("Split 4", FxCategory.FRAME),
    KALEIDOSCOPE("Kaleidoscope", FxCategory.FRAME),
    SOFT_FRAME("Soft frame", FxCategory.FRAME),
}

/** A video effect placed on the effects track. [intensity] runs from 0 to 1. */
@Serializable
data class EffectItem(
    val id: String,
    val fx: VideoFx,
    val startUs: Micros,
    val durationUs: Micros = 2 * MICROS_PER_SECOND,
    val intensity: Float = 0.7f,
) {
    val endUs: Micros get() = startUs + durationUs
    fun isActiveAt(timeUs: Micros) = timeUs in startUs until endUs
}

const val MIN_EFFECT_DURATION_US: Micros = 200_000L

private fun Project.updateEffect(id: String, transform: (EffectItem) -> EffectItem?): Project? {
    val item = effects.firstOrNull { it.id == id } ?: return null
    val updated = transform(item) ?: return null
    return copy(effects = effects.map { if (it.id == id) updated else it })
}

fun Project.addEffect(item: EffectItem): Project = copy(effects = effects + item)

fun Project.removeEffect(id: String): Project? = if (effects.none { it.id == id }) null else copy(effects = effects.filterNot { it.id == id })

fun Project.moveEffect(id: String, startUs: Micros): Project? = updateEffect(id) { it.copy(startUs = startUs.coerceAtLeast(0)) }

fun Project.trimEffect(id: String, startUs: Micros, endUs: Micros): Project? = updateEffect(id) { e ->
    val s = startUs.coerceIn(0, (endUs - MIN_EFFECT_DURATION_US).coerceAtLeast(0))
    e.copy(startUs = s, durationUs = (endUs - s).coerceAtLeast(MIN_EFFECT_DURATION_US))
}

fun Project.setEffectIntensity(id: String, intensity: Float): Project? = updateEffect(id) { it.copy(intensity = intensity.coerceIn(0f, 1f)) }

fun Project.replaceEffect(id: String, fx: VideoFx): Project? = updateEffect(id) { it.copy(fx = fx) }

fun Project.duplicateEffect(id: String, newId: String): Project? {
    val e = effects.firstOrNull { it.id == id } ?: return null
    return copy(effects = effects + e.copy(id = newId, startUs = e.endUs))
}
