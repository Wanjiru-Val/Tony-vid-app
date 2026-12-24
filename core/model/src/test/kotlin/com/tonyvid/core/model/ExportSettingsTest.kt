package com.tonyvid.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSettingsTest {
    @Test
    fun outputSizesFollowAspectRatio() {
        assertEquals(PixelSize(1920, 1080), outputSize(AspectRatio.LANDSCAPE_16_9, 1080))
        assertEquals(PixelSize(1080, 1920), outputSize(AspectRatio.PORTRAIT_9_16, 1080))
        assertEquals(PixelSize(1080, 1080), outputSize(AspectRatio.SQUARE_1_1, 1080))
        assertEquals(PixelSize(1080, 1350), outputSize(AspectRatio.PORTRAIT_4_5, 1080))
        assertEquals(PixelSize(3840, 2160), outputSize(AspectRatio.LANDSCAPE_16_9, 2160))
        assertEquals(PixelSize(2520, 1080), outputSize(AspectRatio.CINEMA_21_9, 1080))
    }

    @Test
    fun hevcUsesLowerBitrateThanH264() {
        val h264 = ExportSettings(codec = VideoCodec.H264).bitrate(AspectRatio.LANDSCAPE_16_9)
        val hevc = ExportSettings(codec = VideoCodec.HEVC).bitrate(AspectRatio.LANDSCAPE_16_9)
        assertTrue(hevc < h264)
        // 1080p30 High H.264 is about 7.5 Mbps.
        assertEquals(7_464_960, h264)
    }

    @Test
    fun photoDurationCanBeChanged() {
        val p = Project(id = "p", name = "t", createdAtMs = 0, updatedAtMs = 0)
            .addClips(listOf(Clip.image("img", "content://img")))
        assertEquals(Clip.DEFAULT_IMAGE_DURATION_US, p.durationUs)
        assertEquals(7 * MICROS_PER_SECOND, p.setClipDuration("img", 7 * MICROS_PER_SECOND)!!.durationUs)
    }
}
