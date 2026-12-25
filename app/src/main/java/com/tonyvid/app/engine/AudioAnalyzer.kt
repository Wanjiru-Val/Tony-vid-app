package com.tonyvid.app.engine

import android.content.Context
import android.net.Uri
import com.tonyvid.core.model.AudioAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/** Waveform peaks (every 50 ms) and beat times (µs from the file's start) for one audio file. */
class AudioInfo(val peaks: FloatArray, val beatsUs: List<Long>) {
    companion object {
        const val BUCKET_US = 50_000L
    }
}

/** Decodes and analyses audio files once, caching the result in app storage. */
class AudioAnalyzer(private val context: Context) {
    private val dir = File(context.filesDir, "analysis").apply { mkdirs() }

    suspend fun analyse(uri: String): AudioInfo? = withContext(Dispatchers.Default) {
        val file = File(dir, key(uri) + ".bin")
        read(file) ?: runCatching {
            val pcm = AudioDecoder.decodeMono16k(context, Uri.parse(uri), 0, Long.MAX_VALUE)
            if (pcm.isEmpty()) null
            else AudioInfo(AudioAnalysis.peaks(pcm, AudioDecoder.RATE, AudioInfo.BUCKET_US), AudioAnalysis.beats(pcm, AudioDecoder.RATE))
                .also { write(file, it) }
        }.getOrNull()
    }

    private fun key(uri: String) = MessageDigest.getInstance("SHA-1").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun write(file: File, info: AudioInfo) = runCatching {
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(VERSION)
            out.writeInt(info.peaks.size); info.peaks.forEach { out.writeFloat(it) }
            out.writeInt(info.beatsUs.size); info.beatsUs.forEach { out.writeLong(it) }
        }
    }

    private fun read(file: File): AudioInfo? = runCatching {
        if (!file.exists()) return null
        DataInputStream(file.inputStream().buffered()).use { inp ->
            if (inp.readInt() != VERSION) return null
            val peaks = FloatArray(inp.readInt()) { inp.readFloat() }
            val beats = List(inp.readInt()) { inp.readLong() }
            AudioInfo(peaks, beats)
        }
    }.getOrNull()

    private companion object {
        const val VERSION = 1
    }
}
