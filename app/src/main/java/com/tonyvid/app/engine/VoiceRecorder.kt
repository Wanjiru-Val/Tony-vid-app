package com.tonyvid.app.engine

import android.content.Context
import android.media.MediaRecorder
import android.net.Uri
import java.io.File
import java.util.UUID

/** Records voiceover from the microphone to an AAC file in app storage. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    val isRecording: Boolean get() = recorder != null

    fun start() {
        check(recorder == null) { "Already recording" }
        val dir = File(context.filesDir, "voice").apply { mkdirs() }
        val out = File(dir, "${UUID.randomUUID()}.m4a")
        recorder = MediaRecorder(context).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(48_000)
            setAudioEncodingBitRate(160_000)
            setOutputFile(out.absolutePath)
            prepare()
            start()
        }
        file = out
    }

    /** Stops and returns the recording, or null if nothing usable was recorded. */
    fun stop(): Uri? {
        val r = recorder ?: return null
        recorder = null
        val out = file
        file = null
        return try {
            r.stop()
            out?.let { Uri.fromFile(it) }
        } catch (e: RuntimeException) {
            // Stopping straight after starting throws; there's no audio to keep.
            out?.delete()
            null
        } finally {
            r.release()
        }
    }

    fun cancel() {
        stop()?.path?.let { File(it).delete() }
    }
}
