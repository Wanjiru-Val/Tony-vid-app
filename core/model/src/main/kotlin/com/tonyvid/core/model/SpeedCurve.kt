package com.tonyvid.core.model

import kotlinx.serialization.Serializable

/**
 * Speed ramps. Each is a shape over the clip's trimmed source (x from 0 to 1) giving a speed
 * multiplier, applied on top of the clip's own speed. Media3 plays it as [SEGMENTS] steps.
 */
@Serializable
enum class SpeedCurve(val label: String, val points: List<Pair<Float, Float>>) {
    MONTAGE("Montage", listOf(0f to 1f, 0.2f to 1.6f, 0.45f to 0.5f, 0.55f to 0.5f, 0.8f to 1.6f, 1f to 1f)),
    HERO("Hero", listOf(0f to 1f, 0.3f to 1f, 0.45f to 0.3f, 0.6f to 0.3f, 0.75f to 1.5f, 1f to 1.5f)),
    BULLET("Bullet", listOf(0f to 1.5f, 0.35f to 1.5f, 0.45f to 0.25f, 0.6f to 0.25f, 0.7f to 1.5f, 1f to 1.5f)),
    JUMP_CUT("Jump cut", listOf(0f to 1f, 0.35f to 1f, 0.4f to 4f, 0.6f to 4f, 0.65f to 1f, 1f to 1f)),
    FLASH_IN("Flash in", listOf(0f to 4f, 0.3f to 2f, 0.6f to 1f, 1f to 1f)),
    FLASH_OUT("Flash out", listOf(0f to 1f, 0.4f to 1f, 0.7f to 2f, 1f to 4f)),
    RAMP_UP("Speed up", listOf(0f to 0.5f, 1f to 2f)),
    RAMP_DOWN("Slow down", listOf(0f to 2f, 1f to 0.5f));

    /** Multiplier at [x] (0–1), by straight lines between the points. */
    fun at(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        val i = points.indexOfLast { it.first <= c }.coerceIn(0, points.size - 2)
        val (x0, y0) = points[i]
        val (x1, y1) = points[i + 1]
        val t = if (x1 > x0) (c - x0) / (x1 - x0) else 0f
        return y0 + (y1 - y0) * t
    }

    companion object {
        const val SEGMENTS = 24
    }
}

/** One step of a ramp: a slice of the trimmed source (µs from its start) and the speed for it. */
data class SpeedSegment(val sourceFromUs: Micros, val sourceToUs: Micros, val speed: Float)

/** The ramp as constant-speed steps over [sourceLengthUs], including the clip's base [speed]. */
fun SpeedCurve.segments(sourceLengthUs: Micros, speed: Float): List<SpeedSegment> {
    val n = SpeedCurve.SEGMENTS
    return (0 until n).map { i ->
        val from = sourceLengthUs * i / n
        val to = sourceLengthUs * (i + 1) / n
        SpeedSegment(from, to, (speed * at((i + 0.5f) / n)).coerceIn(0.1f, 16f))
    }
}

/** Timeline length of a trimmed source of [sourceLengthUs] played with this ramp. */
fun SpeedCurve.timelineLength(sourceLengthUs: Micros, speed: Float): Micros =
    segments(sourceLengthUs, speed).sumOf { ((it.sourceToUs - it.sourceFromUs) / it.speed.toDouble()).toLong() }

/** How far into the trimmed source the clip is after [timelineOffsetUs] on the timeline. */
fun Clip.sourceOffsetFor(timelineOffsetUs: Micros): Micros {
    val curve = speedCurve ?: return (timelineOffsetUs * speed.toDouble()).toLong()
    var t = 0L
    for (seg in curve.segments(sourceLengthUs, speed)) {
        val segTimeline = ((seg.sourceToUs - seg.sourceFromUs) / seg.speed.toDouble()).toLong()
        if (timelineOffsetUs <= t + segTimeline) return seg.sourceFromUs + ((timelineOffsetUs - t) * seg.speed.toDouble()).toLong()
        t += segTimeline
    }
    return sourceLengthUs
}

fun Project.setSpeedCurve(clipId: String, curve: SpeedCurve?): Project? {
    val i = mainTrack.clips.indexOfFirst { it.id == clipId }
    if (i < 0) return null
    val updated = mainTrack.clips[i].copy(speedCurve = curve)
    if (updated.durationUs < Clip.MIN_DURATION_US) return null
    return copy(tracks = tracks.map { t -> if (t.kind == TrackKind.MAIN) t.copy(clips = t.clips.toMutableList().apply { set(i, updated) }) else t })
}
