package com.tonyvid.app.engine

import androidx.media3.transformer.ExportException
import com.tonyvid.core.model.ExportSettings
import com.tonyvid.core.model.Resolution
import com.tonyvid.core.model.VideoCodec

/** Turns an export failure into what happened and what to try next. */
object ExportErrors {
    fun describe(errorCode: Int, settings: ExportSettings): String {
        val lighter = buildList {
            if (settings.resolution == Resolution.P2160 || settings.resolution == Resolution.P1440) add("1080p")
            if (settings.frameRate > 30) add("30 fps")
            if (settings.codec == VideoCodec.HEVC) add("H.264")
            if (settings.hdr) add("HDR off")
        }
        val tryLighter = if (lighter.isEmpty()) "Try the Standard quality setting." else "Try ${lighter.joinToString(", ")}."
        val size = "${settings.resolution.label} ${settings.frameRate} fps ${settings.codec.label}"
        return when (errorCode) {
            ExportException.ERROR_CODE_ENCODER_INIT_FAILED, ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED, ExportException.ERROR_CODE_ENCODING_FAILED ->
                "This phone couldn't write video at $size. $tryLighter"
            ExportException.ERROR_CODE_DECODER_INIT_FAILED, ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, ExportException.ERROR_CODE_DECODING_FAILED ->
                "One of the clips couldn't be read. Try removing or replacing the clip that won't play in the preview."
            ExportException.ERROR_CODE_IO_FILE_NOT_FOUND, ExportException.ERROR_CODE_IO_NO_PERMISSION, ExportException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                "A clip's file was moved or deleted, or the app lost access to it. Try Relink on the clip marked as missing."
            ExportException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED ->
                "An effect couldn't be drawn at $size. $tryLighter If it keeps failing, try removing the newest effect."
            ExportException.ERROR_CODE_AUDIO_PROCESSING_FAILED ->
                "The sound couldn't be processed. Try turning off a voice effect or sound effect on the clips."
            ExportException.ERROR_CODE_MUXING_FAILED, ExportException.ERROR_CODE_MUXING_TIMEOUT, ExportException.ERROR_CODE_MUXING_APPEND ->
                "The finished video couldn't be saved. Try freeing some storage space, then export again."
            else -> "The export stopped unexpectedly. Try again; if it fails twice, $tryLighter"
        }
    }
}
