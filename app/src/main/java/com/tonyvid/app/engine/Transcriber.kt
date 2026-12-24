package com.tonyvid.app.engine

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognitionPart
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Part of the edit whose speech should be captioned. */
data class SpeechSource(val uri: String, val sourceStartUs: Long, val sourceEndUs: Long, val timelineStartUs: Long, val speed: Float)

/** One recognised word at its place on the timeline. */
data class TimedWord(val text: String, val timelineUs: Long)

class TranscriptionException(message: String) : Exception(message)

/**
 * Turns speech into timed words using Android's on-device speech recogniser, fed with decoded
 * audio. Nothing leaves the phone.
 */
class Transcriber(private val context: Context) {

    fun isAvailable(): Boolean = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    suspend fun transcribe(sources: List<SpeechSource>, onProgress: (Float) -> Unit): List<TimedWord> {
        if (!isAvailable()) throw TranscriptionException("On-device speech recognition isn't available. Install or update \"Speech Recognition & Synthesis from Google\" and try again.")
        val words = mutableListOf<TimedWord>()
        sources.forEachIndexed { i, src ->
            val pcm = withContext(Dispatchers.IO) { AudioDecoder.decodeMono16k(context, Uri.parse(src.uri), src.sourceStartUs, src.sourceEndUs) }
            if (pcm.isNotEmpty()) {
                val durationMs = pcm.size * 1000L / AudioDecoder.RATE
                val result = recognise(pcm)
                result.forEachIndexed { index, (text, ms) ->
                    // Words without timing are spread across the clip.
                    val atMs = ms ?: (durationMs * index / result.size.coerceAtLeast(1))
                    words += TimedWord(text, src.timelineStartUs + (atMs * 1000 / src.speed).toLong())
                }
            }
            onProgress((i + 1f) / sources.size)
        }
        return words.sortedBy { it.timelineUs }
    }

    /** Runs one recognition session over [pcm]; returns words with their time in ms when known. */
    private suspend fun recognise(pcm: ShortArray): List<Pair<String, Long?>> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            val pipe = ParcelFileDescriptor.createPipe()
            val words = mutableListOf<Pair<String, Long?>>()

            fun collect(bundle: Bundle) {
                val timed = Build.VERSION.SDK_INT >= 34 && collectTimedParts(bundle, words)
                if (!timed) {
                    bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        ?.split(Regex("\\s+"))?.filter { it.isNotBlank() }?.forEach { words += it to null }
                }
            }

            fun finish(error: Throwable? = null) {
                if (!cont.isActive) return
                recognizer.destroy()
                runCatching { pipe[0].close() }
                if (error != null && words.isEmpty()) cont.resumeWithException(error) else cont.resume(words.toList())
            }

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onSegmentResults(segmentResults: Bundle) = collect(segmentResults)
                override fun onEndOfSegmentedSession() = finish()
                override fun onResults(results: Bundle?) {
                    results?.let(::collect)
                    finish()
                }

                override fun onError(error: Int) {
                    // "No match" on a silent clip just means there's nothing to caption.
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) finish()
                    else finish(TranscriptionException("Speech recognition failed (code $error)."))
                }
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_REQUEST_WORD_TIMING, true)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, AudioDecoder.RATE)
                putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
            }
            recognizer.startListening(intent)

            // Feed the audio from a background thread; closing the pipe ends the session.
            thread(name = "transcriber-feed") {
                runCatching {
                    FileOutputStream(pipe[1].fileDescriptor).use { out ->
                        val buf = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
                        var i = 0
                        while (i < pcm.size) {
                            buf.clear()
                            while (buf.remaining() >= 2 && i < pcm.size) buf.putShort(pcm[i++])
                            out.write(buf.array(), 0, buf.position())
                        }
                    }
                }
                runCatching { pipe[1].close() }
            }
            cont.invokeOnCancellation { runCatching { recognizer.cancel(); recognizer.destroy() } }
        }
    }
}

/** Adds words with timestamps from [bundle]; false if the recogniser gave no timing. */
@androidx.annotation.RequiresApi(34)
private fun collectTimedParts(bundle: Bundle, words: MutableList<Pair<String, Long?>>): Boolean {
    val parts = bundle.getParcelableArrayList(SpeechRecognizer.RECOGNITION_PARTS, RecognitionPart::class.java)
    if (parts.isNullOrEmpty()) return false
    parts.forEach { p -> (p.formattedText ?: p.rawText)?.takeIf { it.isNotBlank() }?.let { words += it.trim() to p.timestampMillis } }
    return true
}

/** Decodes part of a media file's audio to 16 kHz mono 16-bit PCM. */
object AudioDecoder {
    const val RATE = 16_000

    fun decodeMono16k(context: Context, uri: Uri, startUs: Long, endUs: Long): ShortArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return ShortArray(0).also { extractor.release() }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

        val out = ShortBuilder()
        var inRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var isFloat = false
        var resamplePos = 0.0
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0 || extractor.sampleTime > endUs) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        inRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIndex >= 0 -> {
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        val buffer = codec.getOutputBuffer(outIndex)!!.order(ByteOrder.nativeOrder())
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val bytesPerSample = if (isFloat) 4 else 2
                        val frames = info.size / bytesPerSample / channels
                        var frameTimeUs = info.presentationTimeUs
                        val step = inRate.toDouble() / RATE
                        for (f in 0 until frames) {
                            var sum = 0.0
                            for (c in 0 until channels) sum += if (isFloat) buffer.float.toDouble() else buffer.short / 32768.0
                            if (frameTimeUs in startUs..endUs) {
                                // Simple decimation to 16 kHz (speech doesn't need better).
                                resamplePos += 1.0
                                if (resamplePos >= step) {
                                    resamplePos -= step
                                    out.add(((sum / channels).coerceIn(-1.0, 1.0) * 32767).toInt().toShort())
                                }
                            }
                            frameTimeUs += 1_000_000L / inRate
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.presentationTimeUs > endUs) outputDone = true
                    }
                }
            }
        } finally {
            codec.stop()
            codec.release()
            extractor.release()
        }
        return out.toArray()
    }

    private class ShortBuilder {
        private var data = ShortArray(1 shl 16)
        private var size = 0
        fun add(v: Short) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }
        fun toArray(): ShortArray = data.copyOf(size)
    }
}
