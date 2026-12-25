package com.tonyvid.app.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import com.tonyvid.core.model.AudioEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioEffectsTest {
    private val rate = 48_000

    private fun run(effect: AudioEffect, input: ShortArray): ShortArray {
        val p = AudioEffectProcessor(effect)
        p.configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_16BIT))
        p.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val buf = ByteBuffer.allocateDirect(input.size * 2).order(ByteOrder.nativeOrder())
        input.forEach { buf.putShort(it) }
        buf.flip()
        p.queueInput(buf)
        val out = p.output.order(ByteOrder.nativeOrder())
        return ShortArray(out.remaining() / 2) { out.short }
    }

    @Test
    fun echoRepeatsAfterAQuarterSecond() {
        val input = ShortArray(rate) { if (it < 100) 20_000 else 0 }
        val out = run(AudioEffect.ECHO, input)
        val delay = (rate * 0.28).toInt()
        assertTrue("echo expected near ${delay}", out.slice(delay until delay + 100).maxOf { kotlin.math.abs(it.toInt()) } > 3_000)
        assertTrue(out.slice(delay / 2 until delay / 2 + 100).all { kotlin.math.abs(it.toInt()) < 500 })
    }

    @Test
    fun robotChangesTheSignal() {
        val input = ShortArray(4_800) { (8_000 * kotlin.math.sin(2 * Math.PI * 440 * it / rate)).toInt().toShort() }
        val out = run(AudioEffect.ROBOT, input)
        assertEquals(input.size, out.size)
        assertFalse(out.contentEquals(input))
    }

    @Test
    fun pitchEffectsUseSonic() {
        assertTrue(audioEffectChain(AudioEffect.VOICE_HIGH).single() is SonicAudioProcessor)
        assertTrue(audioEffectChain(AudioEffect.NONE).isEmpty())
        assertTrue(audioEffectChain(AudioEffect.ECHO).single() is AudioEffectProcessor)
    }
}
