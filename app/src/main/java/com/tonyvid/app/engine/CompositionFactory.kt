package com.tonyvid.app.engine

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.DefaultGainProvider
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

        val items = clips.map { clip -> editedItem(clip, project, outputSize, frameRate) }
        // An audio+video sequence fills photos and muted clips with silence.
        val sequences = mutableListOf(EditedMediaItemSequence.withAudioAndVideoFrom(items))
        project.audioTracks.forEach { track ->
            audioSequence(project.audioClipsWithinDuration(track), project.durationUs)?.let { sequences += it }
        }

        val compositionEffects = if (project.texts.isEmpty()) Effects.EMPTY else {
            val store = textStore ?: TextStore(project.texts)
            val renderer = TextRenderer(minOf(outputSize.width, outputSize.height))
            val overlays = project.texts.map { TextItemOverlay(it.id, store, renderer) }
            Effects(emptyList(), listOf(OverlayEffect(overlays)))
        }

        return Composition.Builder(sequences)
            .setEffects(compositionEffects)
            // Mixed HDR and SDR clips are tone-mapped so colours match. HDR output comes later.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    /** One audio track as an audio-only sequence: clips at their positions with silence between. */
    private fun audioSequence(clips: List<Clip>, projectDurationUs: Long): EditedMediaItemSequence? {
        if (clips.isEmpty()) return null
        val builder = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
        var cursor = 0L
        for (clip in clips.sortedBy { it.startUs }) {
            if (clip.startUs > cursor) builder.addGap(clip.startUs - cursor)
            builder.addItem(audioItem(clip))
            cursor = maxOf(cursor, clip.startUs) + clip.durationUs
        }
        // Pad to the end so every sequence is the same length as the video.
        if (projectDurationUs > cursor) builder.addGap(projectDurationUs - cursor)
        return builder.build()
    }

    private fun audioItem(clip: Clip): EditedMediaItem {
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
        val processors = gainProcessor(clip)?.let { listOf<AudioProcessor>(it) } ?: emptyList()
        return builder.setEffects(Effects(processors, emptyList())).build()
    }

    /** Volume and fades. A fade replaces the default gain, so each fade shape includes the volume. */
    private fun gainProcessor(clip: Clip): GainProcessor? {
        val volume = clip.volume
        if (volume == 1f && clip.fadeInUs <= 1 && clip.fadeOutUs <= 1) return null
        val builder = DefaultGainProvider.Builder(volume)
        if (clip.fadeInUs > 1) {
            builder.addFadeAt(0, clip.fadeInUs) { i, n -> volume * DefaultGainProvider.FADE_IN_EQUAL_POWER.getGainFactorAt(i, n) }
        }
        if (clip.fadeOutUs > 1) {
            val start = (clip.durationUs - clip.fadeOutUs).coerceAtLeast(0)
            builder.addFadeAt(start, clip.fadeOutUs) { i, n -> volume * DefaultGainProvider.FADE_OUT_EQUAL_POWER.getGainFactorAt(i, n) }
        }
        return GainProcessor(builder.build())
    }

    private fun editedItem(clip: Clip, project: Project, outputSize: PixelSize, frameRate: Int): EditedMediaItem {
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
        if (clip.volume == 0f) builder.setRemoveAudio(true)

        val audioProcessors = if (clip.volume == 0f) emptyList() else listOfNotNull<AudioProcessor>(gainProcessor(clip))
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
