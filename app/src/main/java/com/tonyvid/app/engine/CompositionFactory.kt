package com.tonyvid.app.engine

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.tonyvid.core.model.CanvasBackground
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.MediaType
import com.tonyvid.core.model.PixelSize
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.GradeParams
import com.tonyvid.core.model.audioClipsWithinDuration
import com.tonyvid.core.model.voiceRanges
import androidx.media3.effect.OverlayEffect

/**
 * Turns the timeline model into a Media3 [Composition]. Preview and export use the same
 * mapping, so what plays on screen is what gets exported.
 */
@UnstableApi
object CompositionFactory {

    /**
     * Returns null when the project has nothing to play.
     *
     * @param textStore Where text overlays read their items. The preview passes a shared store so
     *     text edits show without a rebuild; export leaves it null.
     */
    fun build(project: Project, outputSize: PixelSize, frameRate: Int, textStore: TextStore? = null): Composition? {
        val clips = project.mainTrack.clips
        if (clips.isEmpty()) return null

        val starts = project.mainTrack.startTimesUs()
        val voice = if (project.ducking.enabled) project.voiceRanges() else emptyList()
        val mainTrack = project.mainTrack
        val items = clips.mapIndexed { i, clip ->
            val gain = gainPlan(clip, mainTrack.volume, starts[i], voice, project.ducking.level)
            editedItem(clip, project, outputSize, frameRate, gain, removeAudio = mainTrack.muted)
        }
        // An audio+video sequence fills photos and muted clips with silence.
        val sequences = mutableListOf(EditedMediaItemSequence.withAudioAndVideoFrom(items))
        project.audioTracks.filter { !it.muted }.forEach { track ->
            val duck = if (track.isVoice) emptyList() else voice
            audioSequence(project.audioClipsWithinDuration(track), project.durationUs) { clip ->
                gainPlan(clip, track.volume, clip.startUs, duck, project.ducking.level)
            }?.let { sequences += it }
        }

        val videoEffects = buildList<Effect> {
            // Motion, transitions and fades act on the canvas; titles go on top, unmoved.
            val plan = TimelinePlan(project)
            if (!plan.isEmpty) add(TimelineEffect(plan))
            if (project.texts.isNotEmpty()) {
                val store = textStore ?: TextStore(project.texts)
                val renderer = TextRenderer(minOf(outputSize.width, outputSize.height))
                add(OverlayEffect(project.texts.map { TextItemOverlay(it.id, store, renderer) }))
            }
        }
        val compositionEffects = if (videoEffects.isEmpty()) Effects.EMPTY else Effects(emptyList(), videoEffects)

        return Composition.Builder(sequences)
            .setEffects(compositionEffects)
            // Mixed HDR and SDR clips are tone-mapped so colours match. HDR output comes later.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    /** One audio track as an audio-only sequence: clips at their positions with silence between. */
    private fun audioSequence(clips: List<Clip>, projectDurationUs: Long, gain: (Clip) -> GainPlan): EditedMediaItemSequence? {
        if (clips.isEmpty()) return null
        val builder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
        var cursor = 0L
        for (clip in clips.sortedBy { it.startUs }) {
            if (clip.startUs > cursor) builder.addGap(clip.startUs - cursor)
            builder.addItem(audioItem(clip, gain(clip)))
            cursor = maxOf(cursor, clip.startUs) + clip.durationUs
        }
        // Pad to the end so every sequence is the same length as the video.
        if (projectDurationUs > cursor) builder.addGap(projectDurationUs - cursor)
        return builder.build()
    }

    private fun audioItem(clip: Clip, gain: GainPlan): EditedMediaItem {
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(clip.mediaUri))
            .apply { clip.mimeType?.let { setMimeType(it) } }
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionUs(clip.sourceStartUs)
                    .setEndPositionUs(clip.sourceEndUs)
                    .build(),
            )
            .build()
        val builder = EditedMediaItem.Builder(mediaItem).setDurationUs(clip.sourceDurationUs)
        if (clip.speed != 1f) builder.setSpeed(ConstantSpeedProvider(clip.speed))
        if (clip.volume == 0f) builder.setRemoveAudio(true)
        val processors = if (gain.isUnity) emptyList() else listOf<AudioProcessor>(GainProcessor(PlanGainProvider(gain)))
        return builder.setEffects(Effects(processors, emptyList())).build()
    }

    /** Volume (clip x track), fades and ducking under voiceover, for a clip starting at [timelineStartUs]. */
    private fun gainPlan(clip: Clip, trackVolume: Float, timelineStartUs: Long, voice: List<LongRange>, duckLevel: Float): GainPlan {
        val end = timelineStartUs + clip.durationUs
        val duck = voice.filter { it.first < end + GainPlan.RAMP_US && it.last > timelineStartUs - GainPlan.RAMP_US }
            .map { (it.first - timelineStartUs)..(it.last - timelineStartUs) }
        return GainPlan(clip.volume * trackVolume, clip.durationUs, clip.fadeInUs, clip.fadeOutUs, duck, duckLevel)
    }

    private fun editedItem(
        clip: Clip,
        project: Project,
        outputSize: PixelSize,
        frameRate: Int,
        gain: GainPlan,
        removeAudio: Boolean,
    ): EditedMediaItem {
        val uri = Uri.parse(clip.mediaUri)
        val builder = when (clip.mediaType) {
            MediaType.IMAGE -> {
                val mediaItem = MediaItem.Builder()
                    .setUri(uri)
                    .apply { clip.mimeType?.let { setMimeType(it) } }
                    .setImageDurationMs(clip.sourceLengthUs / 1000)
                    .build()
                EditedMediaItem.Builder(mediaItem).setDurationUs(clip.sourceLengthUs)
            }

            MediaType.VIDEO, MediaType.AUDIO -> {
                val clipping = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionUs(clip.sourceStartUs)
                    .setEndPositionUs(clip.sourceEndUs)
                    .build()
                val mediaItem = MediaItem.Builder()
                    .setUri(uri)
                    .apply { clip.mimeType?.let { setMimeType(it) } }
                    .setClippingConfiguration(clipping)
                    .build()
                EditedMediaItem.Builder(mediaItem).setDurationUs(clip.sourceDurationUs)
            }
        }

        if (clip.speed != 1f) builder.setSpeed(ConstantSpeedProvider(clip.speed))
        val silent = removeAudio || clip.volume == 0f
        if (silent) builder.setRemoveAudio(true)

        val audioProcessors = if (silent || gain.isUnity) emptyList() else listOf<AudioProcessor>(GainProcessor(PlanGainProvider(gain)))
        val background = project.canvas.background
        val grade = clip.color.resolve()
        val videoEffects = listOfNotNull<Effect>(
            ColorGradeEffect(grade).takeIf { grade != GradeParams.IDENTITY },
            CanvasEffect(
                outputWidth = outputSize.width,
                outputHeight = outputSize.height,
                fit = clip.fit,
                blurBackground = background is CanvasBackground.Blur,
                backgroundArgb = (background as? CanvasBackground.Solid)?.argb ?: 0xFF000000,
            ),
        )

        return builder
            .setFrameRate(frameRate)
            .setEffects(Effects(audioProcessors, videoEffects))
            .build()
    }

    private class ConstantSpeedProvider(private val speed: Float) : SpeedProvider {
        override fun getSpeed(timeUs: Long): Float = speed
        override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
    }
}
