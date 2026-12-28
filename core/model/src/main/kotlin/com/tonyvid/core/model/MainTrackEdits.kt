package com.tonyvid.core.model

/**
 * Edits on the main (magnetic) track. Clips there play back to back, so removing or
 * shortening a clip closes the gap automatically.
 *
 * Every edit is a pure function: it returns a new [Project], or null when the edit is not
 * possible (for example a split that would leave a clip shorter than [Clip.MIN_DURATION_US]).
 */

private fun Project.updateMain(transform: (List<Clip>) -> List<Clip>?): Project? {
    val newClips = transform(mainTrack.clips) ?: return null
    return copy(tracks = tracks.map { if (it.kind == TrackKind.MAIN) it.copy(clips = newClips) else it })
}

/** Locates the clip under [timelineUs] and the offset into it. */
data class ClipPosition(val index: Int, val clip: Clip, val clipStartUs: Micros, val offsetUs: Micros)

fun Project.clipAt(timelineUs: Micros): ClipPosition? {
    val clips = mainTrack.clips
    val starts = mainTrack.startTimesUs()
    for (i in clips.indices) {
        val start = starts[i]
        if (timelineUs >= start && timelineUs < start + clips[i].durationUs) {
            return ClipPosition(i, clips[i], start, timelineUs - start)
        }
    }
    return null
}

/** Inserts clips at [index] (default: the end of the track). */
fun Project.addClips(newClips: List<Clip>, index: Int = mainTrack.clips.size): Project =
    updateMain { clips ->
        val at = index.coerceIn(0, clips.size)
        clips.subList(0, at) + newClips + clips.subList(at, clips.size)
    }!!

/** Splits the clip under the playhead into two clips. [newId] names the second part. */
fun Project.splitAt(timelineUs: Micros, newId: String): Project? {
    val pos = clipAt(timelineUs) ?: return null
    val clip = pos.clip
    if (pos.offsetUs < Clip.MIN_DURATION_US || clip.durationUs - pos.offsetUs < Clip.MIN_DURATION_US) return null

    val sourceOffset = clip.sourceOffsetFor(pos.offsetUs)
    val (first, second) = if (!clip.reversed) {
        val cut = clip.sourceStartUs + sourceOffset
        clip.copy(sourceEndUs = cut) to clip.copy(id = newId, sourceStartUs = cut)
    } else {
        // A reversed clip plays from sourceEnd back to sourceStart.
        val cut = clip.sourceEndUs - sourceOffset
        clip.copy(sourceStartUs = cut) to clip.copy(id = newId, sourceEndUs = cut)
    }
    return updateMain { clips -> clips.toMutableList().apply { set(pos.index, first); add(pos.index + 1, second) } }
}

/** Sets a clip's in and out points in the source. Values are clamped to the source and minimum length. */
fun Project.trimClip(clipId: String, sourceStartUs: Micros, sourceEndUs: Micros): Project? = updateMain { clips ->
    val i = clips.indexOfFirst { it.id == clipId }
    if (i < 0) return@updateMain null
    val clip = clips[i]
    val minSource = (Clip.MIN_DURATION_US * clip.speed.toDouble()).toLong()
    if (clip.sourceDurationUs < minSource) return@updateMain null
    val start = sourceStartUs.coerceIn(0L, clip.sourceDurationUs - minSource)
    val end = sourceEndUs.coerceIn(start + minSource, clip.sourceDurationUs)
    clips.toMutableList().apply { set(i, clip.copy(sourceStartUs = start, sourceEndUs = end)) }
}

fun Project.moveClip(fromIndex: Int, toIndex: Int): Project? = updateMain { clips ->
    if (fromIndex !in clips.indices || toIndex !in clips.indices) return@updateMain null
    clips.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
}

fun Project.removeClip(clipId: String): Project? = updateMain { clips ->
    if (clips.none { it.id == clipId }) null else clips.filterNot { it.id == clipId }
}

/** Places a copy of the clip straight after the original. */
fun Project.duplicateClip(clipId: String, newId: String): Project? = updateMain { clips ->
    val i = clips.indexOfFirst { it.id == clipId }
    if (i < 0) null else clips.toMutableList().apply { add(i + 1, clips[i].copy(id = newId)) }
}

/** Changes playback speed. Returns null if the clip would become shorter than the minimum. */
fun Project.setClipSpeed(clipId: String, speed: Float): Project? = updateMain { clips ->
    val i = clips.indexOfFirst { it.id == clipId }
    if (i < 0) return@updateMain null
    val s = speed.coerceIn(Clip.MIN_SPEED, Clip.MAX_SPEED)
    val updated = clips[i].copy(speed = s)
    if (updated.durationUs < Clip.MIN_DURATION_US) null else clips.toMutableList().apply { set(i, updated) }
}

fun Project.setClipReversed(clipId: String, reversed: Boolean): Project? = updateMain { clips ->
    val i = clips.indexOfFirst { it.id == clipId }
    if (i < 0) null else clips.toMutableList().apply { set(i, clips[i].copy(reversed = reversed)) }
}

fun Project.setClipVolume(clipId: String, volume: Float): Project? = updateMain { clips ->
    val i = clips.indexOfFirst { it.id == clipId }
    if (i < 0) null else clips.toMutableList().apply { set(i, clips[i].copy(volume = volume.coerceIn(0f, 2f))) }
}

fun Project.setClipFit(clipId: String, fit: FitMode): Project? = updateMain { clips ->
    val i = clips.indexOfFirst { it.id == clipId }
    if (i < 0) null else clips.toMutableList().apply { set(i, clips[i].copy(fit = fit)) }
}

/** Sets a clip's length on the timeline by moving its out-point. Used for photos. */
fun Project.setClipDuration(clipId: String, durationUs: Micros): Project? {
    val clip = mainTrack.clips.firstOrNull { it.id == clipId } ?: return null
    val sourceLength = (durationUs * clip.speed.toDouble()).toLong()
    return trimClip(clipId, clip.sourceStartUs, clip.sourceStartUs + sourceLength)
}

/**
 * Points every clip that used [oldUri] at [newUri] (a moved or replacement file). Trims that still
 * fit the new file are kept; ones that run past its end keep their length from the start.
 */
fun Project.relinkMedia(oldUri: String, newUri: String, newDurationUs: Micros, mimeType: String?): Project = copy(
    tracks = tracks.map { t ->
        t.copy(clips = t.clips.map { c ->
            if (c.mediaUri != oldUri) c
            else {
                val duration = if (c.mediaType == MediaType.IMAGE) c.sourceDurationUs else newDurationUs.coerceAtLeast(Clip.MIN_DURATION_US)
                val length = c.sourceLengthUs.coerceAtMost(duration)
                val start = if (c.sourceEndUs <= duration) c.sourceStartUs else 0L
                c.copy(mediaUri = newUri, mimeType = mimeType ?: c.mimeType, sourceDurationUs = duration, sourceStartUs = start, sourceEndUs = start + length)
            }
        })
    },
)
