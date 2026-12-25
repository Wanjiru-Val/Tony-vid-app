package com.tonyvid.core.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Sound analysis on mono 16-bit samples: waveform peaks and beat times. */
object AudioAnalysis {

    /** Peak level (0–1) of each [bucketUs] slice, for drawing a waveform. */
    fun peaks(samples: ShortArray, rate: Int, bucketUs: Long = 50_000): FloatArray {
        val per = (rate * bucketUs / 1_000_000L).toInt().coerceAtLeast(1)
        val n = (samples.size + per - 1) / per
        return FloatArray(n) { b ->
            var m = 0
            val end = minOf(samples.size, (b + 1) * per)
            for (i in b * per until end) m = max(m, abs(samples[i].toInt()))
            m / 32768f
        }
    }

    /**
     * Beat times in microseconds from the start of [samples].
     *
     * Onsets come from rises in short-term energy above a moving threshold. The tempo is the most
     * common gap between onsets (folded into 70–180 BPM), and the beat grid is laid from the
     * strongest onset in both directions, each beat nudged onto a nearby onset when there is one.
     */
    fun beats(samples: ShortArray, rate: Int): List<Long> {
        val hop = (rate * 0.01).roundToInt().coerceAtLeast(1) // 10 ms
        val win = hop * 2
        val frames = (samples.size - win) / hop
        if (frames < 50) return emptyList()
        val energy = DoubleArray(frames) { f ->
            var sum = 0.0
            for (i in f * hop until f * hop + win) { val v = samples[i] / 32768.0; sum += v * v }
            sqrt(sum / win)
        }
        // Onset strength: positive change in energy.
        val flux = DoubleArray(frames) { f -> if (f == 0) 0.0 else max(0.0, energy[f] - energy[f - 1]) }
        val onsets = mutableListOf<Pair<Int, Double>>()
        val half = 50 // 0.5 s each side for the moving threshold
        var last = -1000
        for (f in 1 until frames - 1) {
            val lo = max(0, f - half)
            val hi = minOf(frames, f + half)
            var mean = 0.0
            for (i in lo until hi) mean += flux[i]
            mean /= (hi - lo)
            var variance = 0.0
            for (i in lo until hi) variance += (flux[i] - mean) * (flux[i] - mean)
            val threshold = mean + 1.5 * sqrt(variance / (hi - lo))
            val isPeak = flux[f] > threshold && flux[f] >= flux[f - 1] && flux[f] >= flux[f + 1] && flux[f] > 1e-4
            if (isPeak && f - last >= 20) { // at least 200 ms apart
                onsets += f to flux[f]
                last = f
            }
        }
        if (onsets.size < 4) return onsets.map { it.first.toLong() * hop * 1_000_000L / rate }

        // Tempo: histogram of gaps between onsets (and every other onset), folded into 70–180 BPM.
        val votes = DoubleArray(200)
        for (i in onsets.indices) for (j in i + 1 until minOf(onsets.size, i + 4)) {
            var gap = (onsets[j].first - onsets[i].first).toDouble() // frames of 10 ms
            while (gap < 33.3) gap *= 2 // faster than 180 BPM
            while (gap > 85.7) gap /= 2 // slower than 70 BPM
            val k = gap.roundToInt()
            if (k in votes.indices) {
                votes[k] += 1.0
                if (k > 0) votes[k - 1] += 0.5
                if (k + 1 < votes.size) votes[k + 1] += 0.5
            }
        }
        val period = votes.indices.maxByOrNull { votes[it] }!!.toDouble()
        val anchor = onsets.maxByOrNull { it.second }!!.first

        // Lay the grid both ways from the anchor, snapping to onsets within 60 ms.
        val onsetFrames = onsets.map { it.first }
        val grid = mutableListOf<Int>()
        var pos = anchor.toDouble()
        while (pos >= 0) { grid += snap(pos, onsetFrames); pos -= period }
        pos = anchor + period
        while (pos < frames) { grid += snap(pos, onsetFrames); pos += period }
        return grid.distinct().sorted().map { it.toLong() * hop * 1_000_000L / rate }
    }

    private fun snap(pos: Double, onsets: List<Int>): Int {
        val near = onsets.minByOrNull { abs(it - pos) }
        return if (near != null && abs(near - pos) <= 6) near else pos.roundToInt()
    }

    /** Beats per minute implied by a list of beat times. */
    fun bpm(beatsUs: List<Long>): Double {
        if (beatsUs.size < 2) return 0.0
        val gaps = beatsUs.zipWithNext { a, b -> b - a }.sorted()
        return 60_000_000.0 / gaps[gaps.size / 2]
    }
}

/**
 * Lines the main-track cuts up with the markers: each clip ends on the first marker at least
 * [minUs] after it starts. Photos are stretched or shortened; videos are trimmed (never
 * stretched past their footage). Clips after the last marker are left alone.
 */
fun Project.fitClipsToMarkers(minUs: Micros = 300_000L): Project? {
    if (markers.isEmpty() || mainTrack.clips.isEmpty()) return null
    val sorted = markers.sorted()
    var start = 0L
    val fitted = mainTrack.clips.map { clip ->
        val target = sorted.firstOrNull { it >= start + minUs }
        val result = if (target == null) clip else {
            val want = target - start
            val sourceWant = (want * clip.speed.toDouble()).toLong()
            when (clip.mediaType) {
                MediaType.IMAGE -> clip.copy(sourceStartUs = 0, sourceEndUs = sourceWant.coerceIn(Clip.MIN_DURATION_US, clip.sourceDurationUs))
                else -> {
                    val end = (clip.sourceStartUs + sourceWant).coerceAtMost(clip.sourceDurationUs)
                    if (end - clip.sourceStartUs >= Clip.MIN_DURATION_US) clip.copy(sourceEndUs = end) else clip
                }
            }
        }
        start += result.durationUs
        result
    }
    return copy(tracks = tracks.map { if (it.kind == TrackKind.MAIN) it.copy(clips = fitted) else it })
}

/** Turns beats found in an audio clip's source into timeline markers, keeping every [every]th beat. */
fun Project.addBeatMarkers(clip: Clip, beatsInSourceUs: List<Long>, every: Int = 1): Project {
    val times = beatsInSourceUs
        .filter { it in clip.sourceStartUs until clip.sourceEndUs }
        .filterIndexed { i, _ -> i % every.coerceAtLeast(1) == 0 }
        .map { clip.startUs + ((it - clip.sourceStartUs) / clip.speed.toDouble()).toLong() }
    val merged = (markers + times).sorted().fold(mutableListOf<Long>()) { acc, t ->
        if (acc.isEmpty() || t - acc.last() > 80_000) acc += t
        acc
    }
    return copy(markers = merged)
}
