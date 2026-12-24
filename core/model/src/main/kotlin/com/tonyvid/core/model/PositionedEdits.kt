package com.tonyvid.core.model

/*
 * Edits for audio clips and text items. Unlike the main track, these sit at a fixed timeline
 * position ([Clip.startUs] / [TextItem.startUs]) and can leave gaps.
 *
 * Clips on one audio track never overlap. Adding a clip where every track is busy creates a new
 * track, so music, sound effects and voiceover can play together.
 */

/** Tracks whose clips sit at fixed positions: audio and overlay layers. */
val Project.positionedTracks: List<Track> get() = tracks.filter { it.kind != TrackKind.MAIN }

val Project.overlayTracks: List<Track> get() = tracks.filter { it.kind == TrackKind.OVERLAY }

private fun Project.updateAudioClip(clipId: String, transform: (Track, Clip) -> Clip?): Project? {
    val track = positionedTracks.firstOrNull { t -> t.clips.any { it.id == clipId } } ?: return null
    val clip = track.clips.first { it.id == clipId }
    val updated = transform(track, clip) ?: return null
    return copy(tracks = tracks.map { t ->
        if (t.id != track.id) t else t.copy(clips = t.clips.map { if (it.id == clipId) updated else it }.sortedBy { it.startUs })
    })
}

private fun Track.isFree(startUs: Micros, endUs: Micros, ignoreId: String? = null) =
    clips.none { it.id != ignoreId && it.startUs < endUs && startUs < it.endUs }

fun Project.findAudioClip(clipId: String): Clip? = audioTracks.firstNotNullOfOrNull { t -> t.clips.firstOrNull { it.id == clipId } }

fun Project.findOverlayClip(clipId: String): Clip? = overlayTracks.firstNotNullOfOrNull { t -> t.clips.firstOrNull { it.id == clipId } }

/** Adds a clip at its [Clip.startUs], on the first track of [kind] with room, or a new track [newTrackId]. */
fun Project.addAudioClip(clip: Clip, newTrackId: String, kind: TrackKind = TrackKind.AUDIO): Project {
    val start = clip.startUs.coerceAtLeast(0)
    val placed = clip.copy(startUs = start)
    val free = tracks.filter { it.kind == kind && !it.isVoice }.firstOrNull { it.isFree(start, placed.endUs) }
    return if (free != null) {
        copy(tracks = tracks.map { if (it.id == free.id) it.copy(clips = (it.clips + placed).sortedBy { c -> c.startUs }) else it })
    } else {
        copy(tracks = tracks + Track(id = newTrackId, kind = kind, clips = listOf(placed)))
    }
}

fun Project.addOverlayClip(clip: Clip, newTrackId: String): Project = addAudioClip(clip, newTrackId, TrackKind.OVERLAY)

fun Project.setOverlay(clipId: String, overlay: OverlayStyle): Project? = updateAudioClip(clipId) { _, c -> c.copy(overlay = overlay) }

fun Project.setAudioEffect(clipId: String, effect: AudioEffect): Project? {
    findAudioClip(clipId)?.let { return updateAudioClip(clipId) { _, c -> c.copy(audioEffect = effect) } }
    val main = mainTrack.clips.indexOfFirst { it.id == clipId }
    if (main < 0) return null
    return copy(tracks = tracks.map { t -> if (t.kind != TrackKind.MAIN) t else t.copy(clips = t.clips.map { if (it.id == clipId) it.copy(audioEffect = effect) else it }) })
}

/** Moves an audio clip, stopping at its neighbours on the same track and at zero. */
fun Project.moveAudioClip(clipId: String, newStartUs: Micros): Project? = updateAudioClip(clipId) { track, clip ->
    val others = track.clips.filter { it.id != clipId }
    val prevEnd = others.filter { it.startUs < clip.startUs }.maxOfOrNull { it.endUs } ?: 0L
    val nextStart = others.filter { it.startUs >= clip.startUs }.minOfOrNull { it.startUs } ?: Long.MAX_VALUE
    val maxStart = (nextStart - clip.durationUs).coerceAtLeast(prevEnd)
    clip.copy(startUs = newStartUs.coerceIn(prevEnd, maxStart))
}

/**
 * Trims an audio clip. Moving the in-point also moves [Clip.startUs], so the clip's end stays
 * where it is on the timeline (the left edge follows the finger).
 */
fun Project.trimAudioClip(clipId: String, sourceStartUs: Micros, sourceEndUs: Micros): Project? = updateAudioClip(clipId) { track, clip ->
    val minSource = (Clip.MIN_DURATION_US * clip.speed.toDouble()).toLong()
    if (clip.sourceDurationUs < minSource) return@updateAudioClip null
    var start = sourceStartUs.coerceIn(0L, clip.sourceDurationUs - minSource)
    val end = sourceEndUs.coerceIn(start + minSource, clip.sourceDurationUs)
    // Don't let the left edge go before zero or into the previous clip.
    val prevEnd = track.clips.filter { it.id != clipId && it.startUs < clip.startUs }.maxOfOrNull { it.endUs } ?: 0L
    var newStartUs = clip.startUs + ((start - clip.sourceStartUs) / clip.speed.toDouble()).toLong()
    if (newStartUs < prevEnd) {
        start += ((prevEnd - newStartUs) * clip.speed.toDouble()).toLong()
        newStartUs = prevEnd
    }
    val updated = clip.copy(sourceStartUs = start.coerceAtMost(end - minSource), sourceEndUs = end, startUs = newStartUs)
    if (!track.isFree(updated.startUs, updated.endUs, ignoreId = clipId)) null else updated
}

fun Project.setAudioVolume(clipId: String, volume: Float): Project? =
    updateAudioClip(clipId) { _, c -> c.copy(volume = volume.coerceIn(0f, 2f)) }

fun Project.setAudioFades(clipId: String, fadeInUs: Micros, fadeOutUs: Micros): Project? = updateAudioClip(clipId) { _, c ->
    val half = c.durationUs / 2
    c.copy(fadeInUs = fadeInUs.coerceIn(0, half), fadeOutUs = fadeOutUs.coerceIn(0, half))
}

fun Project.removeAudioClip(clipId: String): Project? {
    if (positionedTracks.none { t -> t.clips.any { it.id == clipId } }) return null
    return copy(tracks = tracks.mapNotNull { t ->
        if (t.kind == TrackKind.MAIN) t
        else t.copy(clips = t.clips.filterNot { it.id == clipId }).takeIf { it.clips.isNotEmpty() }
    })
}

/** Splits the audio clip under [timelineUs] on the track holding [clipId]. */
fun Project.splitAudioAt(clipId: String, timelineUs: Micros, newId: String): Project? {
    val clip = positionedTracks.firstNotNullOfOrNull { t -> t.clips.firstOrNull { it.id == clipId } } ?: return null
    val offset = timelineUs - clip.startUs
    if (offset < Clip.MIN_DURATION_US || clip.durationUs - offset < Clip.MIN_DURATION_US) return null
    val cut = clip.sourceStartUs + (offset * clip.speed.toDouble()).toLong()
    val first = clip.copy(sourceEndUs = cut, fadeOutUs = 0)
    val second = clip.copy(id = newId, sourceStartUs = cut, startUs = timelineUs, fadeInUs = 0)
    return copy(tracks = tracks.map { t ->
        if (t.clips.none { it.id == clipId }) t
        else t.copy(clips = t.clips.flatMap { if (it.id == clipId) listOf(first, second) else listOf(it) })
    })
}

/**
 * Moves a video clip's sound to an audio track (where it can be trimmed and faded on its own)
 * and mutes the video clip.
 */
fun Project.detachAudio(mainClipId: String, newClipId: String, newTrackId: String): Project? {
    val index = mainTrack.clips.indexOfFirst { it.id == mainClipId }
    if (index < 0) return null
    val clip = mainTrack.clips[index]
    if (clip.mediaType != MediaType.VIDEO || clip.volume == 0f) return null
    val audio = clip.copy(
        id = newClipId,
        mediaType = MediaType.AUDIO,
        startUs = mainTrack.startTimesUs()[index],
        fit = FitMode.FIT,
        color = ColorGrade(),
    )
    return setClipVolume(mainClipId, 0f)?.addAudioClip(audio, newTrackId)
}

// region Text

private fun Project.updateText(id: String, transform: (TextItem) -> TextItem?): Project? {
    val item = texts.firstOrNull { it.id == id } ?: return null
    val updated = transform(item) ?: return null
    return copy(texts = texts.map { if (it.id == id) updated else it })
}

const val MIN_TEXT_DURATION_US: Micros = 300_000L

fun Project.addText(item: TextItem): Project = copy(texts = texts + item)

fun Project.editText(id: String, transform: (TextItem) -> TextItem): Project? = updateText(id) { transform(it) }

fun Project.removeText(id: String): Project? = if (texts.none { it.id == id }) null else copy(texts = texts.filterNot { it.id == id })

fun Project.moveText(id: String, newStartUs: Micros): Project? = updateText(id) { it.copy(startUs = newStartUs.coerceAtLeast(0)) }

/** Sets a text item's start and end; the end can't come before the start plus [MIN_TEXT_DURATION_US]. */
fun Project.trimText(id: String, startUs: Micros, endUs: Micros): Project? = updateText(id) { item ->
    val s = startUs.coerceIn(0, endUs - MIN_TEXT_DURATION_US).coerceAtLeast(0)
    item.copy(startUs = s, durationUs = (endUs - s).coerceAtLeast(MIN_TEXT_DURATION_US))
}

fun Project.duplicateText(id: String, newId: String): Project? {
    val item = texts.firstOrNull { it.id == id } ?: return null
    return copy(texts = texts + item.copy(id = newId, startUs = item.endUs))
}

// endregion

/** Every positioned clip (audio or overlay), trimmed to the end of the video. Clips that start after it are dropped. */
fun Project.audioClipsWithinDuration(track: Track): List<Clip> {
    val end = durationUs
    return track.clips.mapNotNull { clip ->
        when {
            clip.startUs >= end -> null
            clip.endUs <= end -> clip
            else -> {
                val keepSource = ((end - clip.startUs) * clip.speed.toDouble()).toLong()
                if (keepSource < 1000) null
                else clip.copy(sourceEndUs = clip.sourceStartUs + keepSource, fadeOutUs = clip.fadeOutUs.coerceAtMost(end - clip.startUs))
            }
        }
    }
}
