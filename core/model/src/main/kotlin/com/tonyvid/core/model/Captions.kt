package com.tonyvid.core.model

data class CaptionWord(val text: String, val timeUs: Micros)

object Captions {
    private const val MAX_WORDS = 7
    private const val MAX_US = 3_200_000L
    private const val GAP_US = 800_000L
    private const val TAIL_US = 600_000L

    /** The default look for new captions: bottom centre, white on a dark box. */
    fun style(id: String, text: String, startUs: Micros, durationUs: Micros) = TextItem(
        id = id,
        text = text,
        startUs = startUs,
        durationUs = durationUs,
        y = 0.86f,
        size = 0.052f,
        background = TextBackground.BOX,
        accentArgb = 0xB0000000,
        font = TextFont.SANS_BOLD,
        animationIn = TextAnimation.NONE,
        animationOut = TextAnimation.NONE,
        isCaption = true,
    )

    /**
     * Groups timed words into short captions: a new caption starts after [MAX_WORDS] words,
     * [MAX_US] of speech, a pause longer than [GAP_US], or the end of a sentence.
     */
    fun group(words: List<CaptionWord>, endLimitUs: Micros, newId: () -> String): List<TextItem> {
        val sorted = words.filter { it.text.isNotBlank() }.sortedBy { it.timeUs }
        val groups = mutableListOf<MutableList<CaptionWord>>()
        for (w in sorted) {
            val current = groups.lastOrNull()
            val breakHere = current == null ||
                current.size >= MAX_WORDS ||
                w.timeUs - current.first().timeUs > MAX_US ||
                w.timeUs - current.last().timeUs > GAP_US ||
                current.last().text.last() in ".?!"
            if (breakHere) groups += mutableListOf(w) else current!! += w
        }
        return groups.mapIndexed { i, g ->
            val start = g.first().timeUs
            val nextStart = groups.getOrNull(i + 1)?.first()?.timeUs ?: Long.MAX_VALUE
            val end = minOf(g.last().timeUs + TAIL_US, nextStart, endLimitUs).coerceAtLeast(start + MIN_TEXT_DURATION_US)
            style(newId(), g.joinToString(" ") { it.text }, start, end - start)
        }
    }

    /** SubRip (.srt) subtitles for the project's captions. */
    fun toSrt(texts: List<TextItem>): String = texts.filter { it.isCaption }.sortedBy { it.startUs }
        .mapIndexed { i, t -> "${i + 1}\n${srtTime(t.startUs)} --> ${srtTime(t.endUs)}\n${t.text}\n" }
        .joinToString("\n")

    private fun srtTime(us: Micros): String {
        val ms = us / 1000
        return "%02d:%02d:%02d,%03d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
    }
}

/**
 * Builds a new project from a template: the template's main-track clips are replaced, in order,
 * by [media], keeping each slot's length (where the new media is long enough), look, motion and
 * transition. Text, music and layers are kept.
 */
fun Project.applyTemplate(media: List<Clip>, id: String, name: String, nowMs: Long): Project {
    val slots = mainTrack.clips
    val filled = slots.zip(media).map { (slot, m) ->
        val length = when (m.mediaType) {
            MediaType.IMAGE -> slot.durationUs.coerceIn(Clip.MIN_DURATION_US, Clip.MAX_IMAGE_DURATION_US)
            else -> minOf((slot.durationUs * slot.speed).toLong(), m.sourceDurationUs)
        }
        m.copy(
            sourceStartUs = 0,
            sourceEndUs = length.coerceAtLeast(Clip.MIN_DURATION_US).coerceAtMost(m.sourceDurationUs),
            speed = if (m.mediaType == MediaType.IMAGE) 1f else slot.speed,
            fit = slot.fit,
            color = slot.color,
            motion = slot.motion,
            transitionOut = slot.transitionOut,
            audioEffect = slot.audioEffect,
            volume = slot.volume,
        )
    } + media.drop(slots.size)
    return copy(
        id = id,
        name = name,
        createdAtMs = nowMs,
        updatedAtMs = nowMs,
        tracks = tracks.map { if (it.kind == TrackKind.MAIN) it.copy(clips = filled) else it },
    )
}
