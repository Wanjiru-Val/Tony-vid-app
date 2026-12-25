package com.tonyvid.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class AudioAnalysisTest {
    private val rate = 16_000

    /** Kick drums at [bpm] over quiet noise, starting at [offsetS]. */
    private fun drumLoop(bpm: Double, seconds: Double, offsetS: Double = 0.25): ShortArray {
        val rnd = Random(7)
        val n = (seconds * rate).toInt()
        val period = 60.0 / bpm
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val sinceBeat = (t - offsetS).let { if (it < 0) 10.0 else it % period }
            val kick = 0.8 * exp(-sinceBeat * 30) * sin(2 * PI * 60 * sinceBeat)
            val noise = (rnd.nextDouble() - 0.5) * 0.02
            ((kick + noise) * 32767).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    @Test
    fun findsTempoAndBeatTimes() {
        val beats = AudioAnalysis.beats(drumLoop(120.0, 10.0), rate)
        assertTrue("found ${beats.size}", beats.size in 18..21)
        assertEquals(120.0, AudioAnalysis.bpm(beats), 3.0)
        // Every detected beat sits within 40 ms of a real one.
        beats.forEach { b ->
            val s = b / 1e6 - 0.25
            val off = abs(s - Math.round(s / 0.5) * 0.5)
            assertTrue("beat at ${b / 1e6}s is $off off", off < 0.04)
        }
    }

    @Test
    fun handlesSlowerTempo() {
        assertEquals(90.0, AudioAnalysis.bpm(AudioAnalysis.beats(drumLoop(90.0, 12.0), rate)), 3.0)
    }

    @Test
    fun silenceHasNoBeats() {
        assertTrue(AudioAnalysis.beats(ShortArray(rate * 5), rate).isEmpty())
    }

    @Test
    fun peaksPerBucket() {
        val p = AudioAnalysis.peaks(ShortArray(rate) { if (it in 8000..8100) 16384 else 0 }, rate, 100_000)
        assertEquals(10, p.size)
        assertEquals(0.5f, p[5], 0.01f)
        assertEquals(0f, p[0], 0.001f)
    }

    @Test
    fun fitClipsToMarkersAndBeatMarkers() {
        val s = MICROS_PER_SECOND
        var p = Project(id = "p", name = "t", createdAtMs = 0, updatedAtMs = 0)
            .addClips(listOf(Clip.image("a", "a"), Clip.image("b", "b"), Clip(id = "v", mediaUri = "v", mediaType = MediaType.VIDEO, sourceDurationUs = 10 * s)))
        val music = Clip(id = "m", mediaUri = "m", mediaType = MediaType.AUDIO, sourceDurationUs = 30 * s, sourceStartUs = 2 * s, startUs = 0)
        p = p.addBeatMarkers(music, listOf(2 * s, 2 * s + 500_000, 3 * s, 3 * s + 500_000, 4 * s), every = 2)
        assertEquals(listOf(0L, 1 * s, 2 * s), p.markers)
        val fitted = p.fitClipsToMarkers()!!
        assertEquals(listOf(1 * s, 1 * s), fitted.mainTrack.clips.take(2).map { it.durationUs })
        assertEquals(10 * s, fitted.mainTrack.clips[2].durationUs) // no marker after its start
    }
}
