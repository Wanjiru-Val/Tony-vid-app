package com.tonyvid.core.model

import kotlinx.serialization.Serializable

/** All times in the model are microseconds, stored as Long, to avoid rounding drift. */
typealias Micros = Long

const val MICROS_PER_SECOND: Micros = 1_000_000L

@Serializable
data class Project(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val canvas: Canvas = Canvas(),
    val exportSettings: ExportSettings = ExportSettings(),
    val tracks: List<Track> = listOf(Track(id = MAIN_TRACK_ID, kind = TrackKind.MAIN)),
    val texts: List<TextItem> = emptyList(),
    /** Fade from black at the start and to black at the end. */
    val fadeInUs: Micros = 0L,
    val fadeOutUs: Micros = 0L,
    val ducking: Ducking = Ducking(),
    val markers: List<Micros> = emptyList(),
    /** Video effects from the library, on their own track. */
    val effects: List<EffectItem> = emptyList(),
    val schemaVersion: Int = SCHEMA_VERSION,
) {
    val mainTrack: Track get() = tracks.first { it.kind == TrackKind.MAIN }

    /** Music, sound and voice tracks. Clips on these are positioned by [Clip.startUs]. */
    val audioTracks: List<Track> get() = tracks.filter { it.kind == TrackKind.AUDIO }

    /** Length of the edit, set by the main track. */
    val durationUs: Micros get() = mainTrack.durationUs

    companion object {
        const val SCHEMA_VERSION = 1
        const val MAIN_TRACK_ID = "main"
    }
}

@Serializable
data class Canvas(
    val aspectRatio: AspectRatio = AspectRatio.LANDSCAPE_16_9,
    val background: CanvasBackground = CanvasBackground.Blur,
)

@Serializable
enum class AspectRatio(val width: Int, val height: Int, val label: String) {
    LANDSCAPE_16_9(16, 9, "16:9"),
    PORTRAIT_9_16(9, 16, "9:16"),
    SQUARE_1_1(1, 1, "1:1"),
    PORTRAIT_4_5(4, 5, "4:5"),
    CINEMA_21_9(21, 9, "21:9"),
}

@Serializable
sealed interface CanvasBackground {
    @Serializable
    data object Blur : CanvasBackground

    /** Colour as 0xAARRGGBB. */
    @Serializable
    data class Solid(val argb: Long) : CanvasBackground
}

/** Lowers music and other sound while voiceover plays. */
@Serializable
data class Ducking(val enabled: Boolean = true, val level: Float = 0.3f)

@Serializable
enum class TrackKind { MAIN, OVERLAY, TEXT, AUDIO }

@Serializable
data class Track(
    val id: String,
    val kind: TrackKind,
    val clips: List<Clip> = emptyList(),
    val muted: Boolean = false,
    /** Track level, multiplied with each clip's volume. */
    val volume: Float = 1f,
    /** Voiceover tracks lower the music while they play, when ducking is on. */
    val isVoice: Boolean = false,
) {
    /** On the main track clips play back to back, so the duration is the sum of clip durations. */
    val durationUs: Micros get() = clips.sumOf { it.durationUs }

    /** Timeline start of each clip on a sequential (main) track. */
    fun startTimesUs(): List<Micros> = clips.runningFold(0L) { acc, clip -> acc + clip.durationUs }.dropLast(1)
}

@Serializable
enum class MediaType { VIDEO, IMAGE, AUDIO }

/**
 * A reference to part of a source file. The source file itself is never modified.
 *
 * @property sourceStartUs In-point within the source media.
 * @property sourceEndUs Out-point within the source media (exclusive).
 * @property speed Playback speed; 2.0 plays twice as fast and halves the timeline duration.
 */
@Serializable
data class Clip(
    val id: String,
    val mediaUri: String,
    val mediaType: MediaType,
    val sourceDurationUs: Micros,
    val mimeType: String? = null,
    val sourceStartUs: Micros = 0L,
    val sourceEndUs: Micros = sourceDurationUs,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val reversed: Boolean = false,
    val fit: FitMode = FitMode.FIT,
    /** Timeline start. Used on positioned tracks (audio); ignored on the main track, where clips play back to back. */
    val startUs: Micros = 0L,
    val fadeInUs: Micros = 0L,
    val fadeOutUs: Micros = 0L,
    val color: ColorGrade = ColorGrade(),
    /** Display name, e.g. a music file's title. */
    val name: String? = null,
    val motion: Motion = Motion(),
    /** Effect across the cut after this clip (main track only). */
    val transitionOut: Transition? = null,
    /** Display size of the source (rotation applied), when known. */
    val width: Int = 0,
    val height: Int = 0,
    /** Placement and keying when this clip is a picture-in-picture layer. */
    val overlay: OverlayStyle = OverlayStyle(),
    val audioEffect: AudioEffect = AudioEffect.NONE,
    val animations: ClipAnimations = ClipAnimations(),
    /** A speed ramp over the clip, on top of [speed]. */
    val speedCurve: SpeedCurve? = null,
) {
    init {
        require(sourceStartUs >= 0) { "sourceStartUs must be >= 0" }
        require(sourceEndUs > sourceStartUs) { "sourceEndUs must be after sourceStartUs" }
        require(sourceEndUs <= sourceDurationUs) { "sourceEndUs must be within the source" }
        require(speed in MIN_SPEED..MAX_SPEED) { "speed must be between $MIN_SPEED and $MAX_SPEED" }
    }

    /** Length of the trimmed source range. */
    val sourceLengthUs: Micros get() = sourceEndUs - sourceStartUs

    /** Length the clip occupies on the timeline after speed is applied. */
    val durationUs: Micros get() = speedCurve?.timelineLength(sourceLengthUs, speed) ?: (sourceLengthUs / speed.toDouble()).toLong()

    /** Timeline end, for clips on positioned tracks. */
    val endUs: Micros get() = startUs + durationUs

    companion object {
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 4f

        /** Shortest clip allowed after a trim or split. */
        const val MIN_DURATION_US: Micros = 100_000L

        /** Default on-screen time for a photo. */
        const val DEFAULT_IMAGE_DURATION_US: Micros = 3 * MICROS_PER_SECOND

        /** Photos have no length of their own; this is the longest a photo clip can be stretched. */
        const val MAX_IMAGE_DURATION_US: Micros = 600 * MICROS_PER_SECOND

        fun image(id: String, mediaUri: String, mimeType: String? = null) = Clip(
            id = id,
            mediaUri = mediaUri,
            mediaType = MediaType.IMAGE,
            mimeType = mimeType,
            sourceDurationUs = MAX_IMAGE_DURATION_US,
            sourceEndUs = DEFAULT_IMAGE_DURATION_US,
        )
    }
}

/** How a clip sits in the canvas when their shapes differ. */
@Serializable
enum class FitMode {
    /** Show the whole picture; the canvas background fills the rest. */
    FIT,

    /** Fill the canvas, cropping the edges of the picture. */
    FILL,
}
