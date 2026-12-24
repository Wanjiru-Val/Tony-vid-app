package com.tonyvid.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class Resolution(val shortSide: Int, val label: String) {
    P720(720, "720p"),
    P1080(1080, "1080p"),
    P1440(1440, "1440p"),
    P2160(2160, "4K"),
}

@Serializable
enum class VideoCodec(val label: String) { H264("H.264"), HEVC("HEVC (H.265)") }

/** Bits per pixel per frame; multiplied by the pixel rate to give the encoder bitrate. */
@Serializable
enum class Quality(val bitsPerPixel: Double, val label: String) {
    STANDARD(0.08, "Standard"),
    HIGH(0.12, "High"),
    MAXIMUM(0.2, "Maximum"),
}

@Serializable
data class ExportSettings(
    val resolution: Resolution = Resolution.P1080,
    val frameRate: Int = 30,
    val codec: VideoCodec = VideoCodec.HEVC,
    val quality: Quality = Quality.HIGH,
    /** Keep HDR when the clips are HDR (HEVC only). Otherwise everything is converted to standard range. */
    val hdr: Boolean = false,
) {
    fun outputSize(aspectRatio: AspectRatio): PixelSize = outputSize(aspectRatio, resolution.shortSide)

    /** Target video bitrate in bits per second. HEVC needs roughly 30% fewer bits for the same quality. */
    fun bitrate(aspectRatio: AspectRatio): Int {
        val size = outputSize(aspectRatio)
        val codecFactor = if (codec == VideoCodec.HEVC) 0.7 else 1.0
        return (size.width.toLong() * size.height * frameRate * quality.bitsPerPixel * codecFactor).toInt()
    }

    companion object {
        val FRAME_RATES = listOf(24, 25, 30, 50, 60)
    }
}

data class PixelSize(val width: Int, val height: Int)

/** Pixel size for an aspect ratio whose shorter side is [shortSide]. Both sides are rounded to even numbers, as encoders require. */
fun outputSize(aspectRatio: AspectRatio, shortSide: Int): PixelSize {
    val w = aspectRatio.width.toDouble()
    val h = aspectRatio.height.toDouble()
    fun even(v: Double) = (Math.round(v / 2.0) * 2).toInt()
    return if (w >= h) PixelSize(even(shortSide * w / h), shortSide) else PixelSize(shortSide, even(shortSide * h / w))
}
