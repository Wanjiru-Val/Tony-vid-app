package com.tonyvid.core.model

/* Project-wide edits added with the timeline-depth milestone: transitions, motion, mixer, markers, slip. */

private fun Project.updateMainClip(clipId: String, transform: (Clip) -> Clip?): Project? {
    val clips = mainTrack.clips
    val i = clips.indexOfFirst { it.id == clipId }
    if (i < 0) return null
    val updated = transform(clips[i]) ?: return null
    return copy(tracks = tracks.map { t -> if (t.kind == TrackKind.MAIN) t.copy(clips = clips.toMutableList().apply { set(i, updated) }) else t })
}

/** Sets the transition after a clip. The last clip can't have one; it would have nothing to cut to. */
fun Project.setTransition(clipId: String, transition: Transition?): Project? {
    if (mainTrack.clips.lastOrNull()?.id == clipId && transition != null) return null
    return updateMainClip(clipId) { it.copy(transitionOut = transition) }
}

fun Project.setTransitionForAll(transition: Transition?): Project {
    val lastId = mainTrack.clips.lastOrNull()?.id
    return copy(tracks = tracks.map { t ->
        if (t.kind != TrackKind.MAIN) t else t.copy(clips = t.clips.map { c -> c.copy(transitionOut = if (c.id == lastId) null else transition) })
    })
}

fun Project.setMotion(clipId: String, motion: Motion): Project? = updateMainClip(clipId) { it.copy(motion = motion) }

/** Shifts which part of the source a clip shows, keeping its length. */
fun Project.slipClip(clipId: String, newSourceStartUs: Micros): Project? = updateMainClip(clipId) { c ->
    val length = c.sourceLengthUs
    val start = newSourceStartUs.coerceIn(0, c.sourceDurationUs - length)
    c.copy(sourceStartUs = start, sourceEndUs = start + length)
}

fun Project.setTrackVolume(trackId: String, volume: Float): Project? {
    if (tracks.none { it.id == trackId }) return null
    return copy(tracks = tracks.map { if (it.id == trackId) it.copy(volume = volume.coerceIn(0f, 2f)) else it })
}

fun Project.setTrackMuted(trackId: String, muted: Boolean): Project? {
    if (tracks.none { it.id == trackId }) return null
    return copy(tracks = tracks.map { if (it.id == trackId) it.copy(muted = muted) else it })
}

/** Adds an audio clip on a voiceover track (new track [newTrackId] if no voice track has room). */
fun Project.addVoiceClip(clip: Clip, newTrackId: String): Project {
    val voiceTracks = audioTracks.filter { it.isVoice }
    val free = voiceTracks.firstOrNull { t -> t.clips.none { it.startUs < clip.endUs && clip.startUs < it.endUs } }
    return if (free != null) {
        copy(tracks = tracks.map { if (it.id == free.id) it.copy(clips = (it.clips + clip).sortedBy { c -> c.startUs }) else it })
    } else {
        copy(tracks = tracks + Track(id = newTrackId, kind = TrackKind.AUDIO, clips = listOf(clip), isVoice = true))
    }
}

/** Timeline ranges where voiceover plays, merged where they touch. */
fun Project.voiceRanges(): List<LongRange> {
    val ranges = audioTracks.filter { it.isVoice && !it.muted }.flatMap { t -> t.clips.filter { it.volume > 0f }.map { it.startUs until it.endUs } }
        .sortedBy { it.first }
    val merged = mutableListOf<LongRange>()
    for (r in ranges) {
        val last = merged.lastOrNull()
        if (last != null && r.first <= last.last + 1) merged[merged.size - 1] = last.first..maxOf(last.last, r.last) else merged += r
    }
    return merged
}

fun Project.toggleMarker(timeUs: Micros): Project {
    val near = markers.firstOrNull { kotlin.math.abs(it - timeUs) < 100_000 }
    return copy(markers = if (near != null) markers - near else (markers + timeUs).sorted())
}

/** Cut points between main-track clips, with the transition of the clip before each cut. */
fun Project.cuts(): List<Pair<Micros, Transition?>> {
    val clips = mainTrack.clips
    val starts = mainTrack.startTimesUs()
    return (1 until clips.size).map { i -> starts[i] to clips[i - 1].transitionOut }
}

fun Project.setAnimations(clipId: String, animations: ClipAnimations): Project? = updateMainClip(clipId) { it.copy(animations = animations) }
