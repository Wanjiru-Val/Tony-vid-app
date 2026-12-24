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

/**
 * Turns the timeline model into a Media3 [Composition]. Preview and export use the same
 * mapping, so what plays on screen is what gets exported.
 */
@UnstableApi
object CompositionFactory {

    /** Returns null when the project has nothing to play. */
    fun build(project: Project, outputSize: PixelSize, frameRate: Int): Composition? {
        val clips = project.mainTrack.clips
        if (clips.isEmpty()) return null

        val items = clips.map { clip -> editedItem(clip, project, outputSize, frameRate) }
        // An audio+video sequence fills photos and muted clips with silence.
        val mainSequence = EditedMediaItemSequence.withAudioAndVideoFrom(items)

        return Composition.Builder(mainSequence)
            // Mixed HDR and SDR clips are tone-mapped so colours match. HDR output comes later.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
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

        val audioProcessors = buildList<AudioProcessor> {
            if (clip.volume != 0f && clip.volume != 1f) {
                add(GainProcessor(DefaultGainProvider.Builder(clip.volume).build()))
            }
        }
        val background = project.canvas.background
        val videoEffects = listOf<Effect>(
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
