package com.tonyvid.core.model

import kotlinx.serialization.Serializable

/** Ready-made looks. Each is a set of adjustments, scaled by [ColorGrade.filterIntensity]. */
@Serializable
enum class Filter(val label: String) {
    NONE("None"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    SUNSET("Sunset"),
    TEAL_ORANGE("Teal & orange"),
    FADE("Faded"),
    VINTAGE("Vintage"),
    DRAMA("Drama"),
    MONO("Mono"),
    NOIR("Noir"),
}

/**
 * Colour settings for one clip. Every adjustment runs from -1 to 1 with 0 meaning no change
 * (vignette and sharpen run from 0 to 1).
 */
@Serializable
data class ColorGrade(
    val filter: Filter = Filter.NONE,
    val filterIntensity: Float = 1f,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val vignette: Float = 0f,
    val sharpen: Float = 0f,
    /** A .cube colour lookup table saved in app storage, applied after the other adjustments. */
    val lutPath: String? = null,
    val lutName: String? = null,
) {
    val isIdentity: Boolean get() = resolve() == GradeParams.IDENTITY

    /** Combines the filter (scaled by its intensity) with the manual adjustments. */
    fun resolve(): GradeParams {
        val f = filterParams(filter).scaled(filterIntensity)
        return GradeParams(
            exposure = f.exposure + exposure,
            contrast = f.contrast + contrast,
            saturation = f.saturation + saturation,
            temperature = f.temperature + temperature,
            tint = f.tint + tint,
            highlights = f.highlights + highlights,
            shadows = f.shadows + shadows,
            vignette = (f.vignette + vignette).coerceIn(0f, 1f),
            sharpen = (f.sharpen + sharpen).coerceIn(0f, 1f),
            fade = f.fade,
            sepia = f.sepia,
            shadowTint = f.shadowTint,
            highlightTint = f.highlightTint,
        )
    }
}

/** Shader-ready colour parameters. Tints are RGB offsets. */
data class GradeParams(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val vignette: Float = 0f,
    val sharpen: Float = 0f,
    val fade: Float = 0f,
    val sepia: Float = 0f,
    val shadowTint: List<Float> = ZERO3,
    val highlightTint: List<Float> = ZERO3,
) {
    fun scaled(k: Float) = GradeParams(
        exposure * k, contrast * k, saturation * k, temperature * k, tint * k, highlights * k, shadows * k,
        vignette * k, sharpen * k, fade * k, sepia * k, shadowTint.map { it * k }, highlightTint.map { it * k },
    )

    companion object {
        val ZERO3 = listOf(0f, 0f, 0f)
        val IDENTITY = GradeParams()
    }
}

private fun filterParams(filter: Filter): GradeParams = when (filter) {
    Filter.NONE -> GradeParams.IDENTITY
    Filter.VIVID -> GradeParams(contrast = 0.15f, saturation = 0.35f, highlights = -0.1f)
    Filter.WARM -> GradeParams(temperature = 0.35f, saturation = 0.1f)
    Filter.COOL -> GradeParams(temperature = -0.35f, tint = -0.05f)
    Filter.SUNSET -> GradeParams(temperature = 0.5f, tint = 0.15f, saturation = 0.2f, highlights = -0.1f)
    Filter.TEAL_ORANGE -> GradeParams(
        contrast = 0.1f, saturation = 0.1f,
        shadowTint = listOf(-0.04f, 0.03f, 0.06f), highlightTint = listOf(0.07f, 0.02f, -0.05f),
    )
    Filter.FADE -> GradeParams(contrast = -0.15f, saturation = -0.25f, fade = 0.12f)
    Filter.VINTAGE -> GradeParams(contrast = -0.1f, sepia = 0.6f, fade = 0.08f, vignette = 0.3f)
    Filter.DRAMA -> GradeParams(contrast = 0.35f, saturation = -0.15f, highlights = -0.25f, shadows = -0.1f, vignette = 0.35f)
    Filter.MONO -> GradeParams(saturation = -1f, contrast = 0.1f)
    Filter.NOIR -> GradeParams(saturation = -1f, contrast = 0.45f, shadows = -0.15f, vignette = 0.45f)
}
