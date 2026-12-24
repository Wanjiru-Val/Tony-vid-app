package com.tonyvid.app.engine

import androidx.media3.common.C
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.util.UnstableApi
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Gain for one clip: volume, fade in/out and ducking. Times are microseconds from the start of
 * the clip as it plays on the timeline.
 */
internal class GainPlan(
    val volume: Float,
    val durationUs: Long,
    val fadeInUs: Long,
    val fadeOutUs: Long,
    /** Ranges (relative to the clip start) where voiceover plays and this clip should dip. */
    val duckRanges: List<LongRange>,
    val duckLevel: Float,
) {
    val isUnity: Boolean get() = volume == 1f && fadeInUs <= 0 && fadeOutUs <= 0 && duckRanges.isEmpty()

    fun gainAt(timeUs: Long): Float {
        var g = volume
        if (fadeInUs > 0 && timeUs < fadeInUs) g *= sin(timeUs.toFloat() / fadeInUs * PI.toFloat() / 2f)
        val outStart = durationUs - fadeOutUs
        if (fadeOutUs > 0 && timeUs > outStart) g *= cos(min(1f, (timeUs - outStart).toFloat() / fadeOutUs) * PI.toFloat() / 2f)
        if (duckRanges.isNotEmpty()) g *= duckFactor(timeUs)
        return g.coerceAtLeast(0f)
    }

    /** 1 outside voice ranges, [duckLevel] inside, with short ramps either side. */
    private fun duckFactor(timeUs: Long): Float {
        var factor = 1f
        for (r in duckRanges) {
            val f = when {
                timeUs in r -> duckLevel
                timeUs < r.first && r.first - timeUs < RAMP_US -> 1f - (1f - duckLevel) * (1f - (r.first - timeUs).toFloat() / RAMP_US)
                timeUs > r.last && timeUs - r.last < RAMP_US -> 1f - (1f - duckLevel) * (1f - (timeUs - r.last).toFloat() / RAMP_US)
                else -> 1f
            }
            factor = min(factor, f)
        }
        return factor
    }

    companion object {
        const val RAMP_US = 300_000L
    }
}

@UnstableApi
internal class PlanGainProvider(private val plan: GainPlan) : GainProcessor.GainProvider {
    override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float =
        plan.gainAt(samplePosition * 1_000_000L / sampleRate)

    override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long =
        if (plan.isUnity) C.TIME_END_OF_SOURCE else C.TIME_UNSET
}
