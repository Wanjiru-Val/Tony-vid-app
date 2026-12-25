package com.tonyvid.app.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.tonyvid.core.model.AudioEffect
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One second-order filter (RBJ cookbook), per channel state. */
internal class Biquad(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double, channels: Int) {
    private val x1 = DoubleArray(channels)
    private val x2 = DoubleArray(channels)
    private val y1 = DoubleArray(channels)
    private val y2 = DoubleArray(channels)

    fun process(ch: Int, x: Double): Double {
        val y = b0 * x + b1 * x1[ch] + b2 * x2[ch] - a1 * y1[ch] - a2 * y2[ch]
        x2[ch] = x1[ch]; x1[ch] = x; y2[ch] = y1[ch]; y1[ch] = y
        return y
    }

    fun reset() {
        x1.fill(0.0); x2.fill(0.0); y1.fill(0.0); y2.fill(0.0)
    }

    companion object {
        private fun make(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double, ch: Int) =
            Biquad(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0, ch)

        fun highPass(f: Double, rate: Int, ch: Int, q: Double = 0.707): Biquad {
            val w = 2 * PI * f / rate; val a = sin(w) / (2 * q); val c = cos(w)
            return make((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + a, -2 * c, 1 - a, ch)
        }

        fun lowPass(f: Double, rate: Int, ch: Int, q: Double = 0.707): Biquad {
            val w = 2 * PI * f / rate; val a = sin(w) / (2 * q); val c = cos(w)
            return make((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + a, -2 * c, 1 - a, ch)
        }

        fun peak(f: Double, gainDb: Double, rate: Int, ch: Int, q: Double = 1.0): Biquad {
            val A = 10.0.pow(gainDb / 40); val w = 2 * PI * f / rate; val a = sin(w) / (2 * q); val c = cos(w)
            return make(1 + a * A, -2 * c, 1 - a * A, 1 + a / A, -2 * c, 1 - a / A, ch)
        }

        fun lowShelf(f: Double, gainDb: Double, rate: Int, ch: Int): Biquad {
            val A = 10.0.pow(gainDb / 40); val w = 2 * PI * f / rate; val c = cos(w); val a = sin(w) / 2 * sqrt(2.0)
            val s = 2 * sqrt(A) * a
            return make(A * ((A + 1) - (A - 1) * c + s), 2 * A * ((A - 1) - (A + 1) * c), A * ((A + 1) - (A - 1) * c - s),
                (A + 1) + (A - 1) * c + s, -2 * ((A - 1) + (A + 1) * c), (A + 1) + (A - 1) * c - s, ch)
        }

        fun highShelf(f: Double, gainDb: Double, rate: Int, ch: Int): Biquad {
            val A = 10.0.pow(gainDb / 40); val w = 2 * PI * f / rate; val c = cos(w); val a = sin(w) / 2 * sqrt(2.0)
            val s = 2 * sqrt(A) * a
            return make(A * ((A + 1) + (A - 1) * c + s), -2 * A * ((A - 1) + (A + 1) * c), A * ((A + 1) + (A - 1) * c - s),
                (A + 1) - (A - 1) * c + s, 2 * ((A - 1) - (A + 1) * c), (A + 1) - (A - 1) * c - s, ch)
        }
    }
}

/**
 * Applies an [AudioEffect] preset: filters, plus a downward expander for noise reduction.
 * Works on 16-bit and float PCM.
 */
@UnstableApi
class AudioEffectProcessor(private val effect: AudioEffect) : BaseAudioProcessor() {
    private var filters: List<Biquad> = emptyList()
    private var gate = false
    private var envelope = DoubleArray(0)
    private var gateGain = DoubleArray(0)
    private var channels = 1
    private var sampleRate = 48_000
    private var isFloat = false
    private var delay: Array<DoubleArray> = emptyArray()
    private var delayPos = 0
    private var sampleIndex = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        // Pitch effects are done by Media3's Sonic processor (see [audioEffectChain]).
        if (effect == AudioEffect.NONE || effect == AudioEffect.VOICE_HIGH || effect == AudioEffect.VOICE_LOW) return AudioProcessor.AudioFormat.NOT_SET
        channels = inputAudioFormat.channelCount
        sampleRate = inputAudioFormat.sampleRate
        isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val r = sampleRate
        val ch = channels
        filters = when (effect) {
            AudioEffect.NONE -> emptyList()
            AudioEffect.VOICE_CLARITY -> listOf(Biquad.highPass(90.0, r, ch), Biquad.peak(250.0, -2.5, r, ch), Biquad.peak(3200.0, 4.0, r, ch), Biquad.highShelf(9000.0, 2.0, r, ch))
            AudioEffect.NOISE_GATE -> listOf(Biquad.highPass(70.0, r, ch), Biquad.lowPass(12000.0, r, ch))
            AudioEffect.REDUCE_RUMBLE -> listOf(Biquad.highPass(120.0, r, ch), Biquad.highPass(120.0, r, ch))
            AudioEffect.BASS_BOOST -> listOf(Biquad.lowShelf(110.0, 6.0, r, ch))
            AudioEffect.TREBLE_BOOST -> listOf(Biquad.highShelf(6000.0, 5.0, r, ch))
            AudioEffect.TELEPHONE -> listOf(Biquad.highPass(400.0, r, ch), Biquad.highPass(400.0, r, ch), Biquad.lowPass(3200.0, r, ch), Biquad.lowPass(3200.0, r, ch))
            AudioEffect.ROBOT -> listOf(Biquad.highPass(150.0, r, ch), Biquad.peak(1500.0, 4.0, r, ch))
            AudioEffect.ECHO -> listOf(Biquad.highPass(60.0, r, ch))
            AudioEffect.MEGAPHONE -> listOf(Biquad.highPass(600.0, r, ch), Biquad.highPass(600.0, r, ch), Biquad.lowPass(3500.0, r, ch), Biquad.peak(1800.0, 6.0, r, ch))
            AudioEffect.VOICE_HIGH, AudioEffect.VOICE_LOW -> emptyList()
        }
        delay = if (effect == AudioEffect.ECHO) Array(ch) { DoubleArray((r * 0.28).toInt().coerceAtLeast(1)) } else emptyArray()
        delayPos = 0
        sampleIndex = 0L
        gate = effect == AudioEffect.NOISE_GATE
        envelope = DoubleArray(ch)
        gateGain = DoubleArray(ch) { 1.0 }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytesPerSample = if (isFloat) 4 else 2
        val remaining = inputBuffer.remaining()
        val out = replaceOutputBuffer(remaining)
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val attack = 1 - kotlin.math.exp(-1.0 / (0.005 * sampleRate))
        val release = 1 - kotlin.math.exp(-1.0 / (0.15 * sampleRate))
        var ch = 0
        while (input.remaining() >= bytesPerSample) {
            var x = if (isFloat) input.float.toDouble() else input.short / 32768.0
            for (f in filters) x = f.process(ch, x)
            if (gate) {
                // Downward expander: quiet passages (below about -45 dBFS) are pulled down further.
                val level = abs(x)
                envelope[ch] += (level - envelope[ch]) * (if (level > envelope[ch]) attack else release)
                val target = if (envelope[ch] > GATE_THRESHOLD) 1.0 else (envelope[ch] / GATE_THRESHOLD).pow(2.0)
                gateGain[ch] += (target - gateGain[ch]) * (if (target > gateGain[ch]) attack else release)
                x *= gateGain[ch]
            }
            when (effect) {
                // Ring modulation at 55 Hz gives the metallic voice.
                AudioEffect.ROBOT -> x = 0.35 * x + 0.9 * x * kotlin.math.sin(2 * PI * 55.0 * sampleIndex / sampleRate)
                AudioEffect.ECHO -> {
                    val line = delay[ch]
                    val echoed = line[delayPos]
                    line[delayPos] = x + echoed * 0.38
                    x += echoed * 0.45
                }
                AudioEffect.MEGAPHONE -> x = kotlin.math.tanh(x * 3.0) / kotlin.math.tanh(3.0) * 0.8
                else -> Unit
            }
            if (isFloat) out.putFloat(x.toFloat()) else out.putShort((x.coerceIn(-1.0, 1.0) * 32767).toInt().toShort())
            ch = (ch + 1) % channels
            if (ch == 0) {
                sampleIndex++
                if (delay.isNotEmpty()) delayPos = (delayPos + 1) % delay[0].size
            }
        }
        out.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        filters.forEach { it.reset() }
        delay.forEach { it.fill(0.0) }
        delayPos = 0
        envelope.fill(0.0)
        gateGain.fill(1.0)
    }

    private companion object {
        const val GATE_THRESHOLD = 0.0056 // about -45 dBFS
    }
}

/** The processors for an [AudioEffect]: pitch effects use Media3's Sonic, the rest use [AudioEffectProcessor]. */
@UnstableApi
fun audioEffectChain(effect: AudioEffect): List<AudioProcessor> = when (effect) {
    AudioEffect.NONE -> emptyList()
    AudioEffect.VOICE_HIGH -> listOf(androidx.media3.common.audio.SonicAudioProcessor().apply { setPitch(1.6f) })
    AudioEffect.VOICE_LOW -> listOf(androidx.media3.common.audio.SonicAudioProcessor().apply { setPitch(0.72f) })
    else -> listOf(AudioEffectProcessor(effect))
}
