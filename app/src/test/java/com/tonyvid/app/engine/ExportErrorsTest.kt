package com.tonyvid.app.engine

import androidx.media3.transformer.ExportException
import com.tonyvid.core.model.ExportSettings
import com.tonyvid.core.model.Resolution
import com.tonyvid.core.model.VideoCodec
import org.junit.Assert.assertTrue
import org.junit.Test

/** Catches: raw technical text shown when an export fails. */
class ExportErrorsTest {
    @Test
    fun encoderProblemsSuggestLighterSettings() {
        val msg = ExportErrors.describe(ExportException.ERROR_CODE_ENCODER_INIT_FAILED, ExportSettings(Resolution.P2160, 60, VideoCodec.HEVC))
        assertTrue(msg, msg.contains("4K") && msg.contains("1080p"))
    }

    @Test
    fun missingFilesPointToRelink() {
        val msg = ExportErrors.describe(ExportException.ERROR_CODE_IO_FILE_NOT_FOUND, ExportSettings())
        assertTrue(msg, msg.contains("moved or deleted"))
    }

    @Test
    fun everyMessageSaysWhatToDo() {
        listOf(
            ExportException.ERROR_CODE_UNSPECIFIED, ExportException.ERROR_CODE_DECODING_FAILED,
            ExportException.ERROR_CODE_MUXING_FAILED, ExportException.ERROR_CODE_IO_NO_PERMISSION,
            ExportException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
        ).forEach { code ->
            val msg = ExportErrors.describe(code, ExportSettings())
            assertTrue("no next step in: $msg", msg.contains("Try") || msg.contains("try"))
        }
    }
}
