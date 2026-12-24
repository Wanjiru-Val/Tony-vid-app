package com.tonyvid.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionsTest {
    private val s = MICROS_PER_SECOND
    private var n = 0
    private fun id() = "c${n++}"

    @Test
    fun groupsBreakOnPausesSentencesAndLength() {
        val words = listOf(
            CaptionWord("Hello", 0), CaptionWord("there.", 400_000),
            CaptionWord("This", 900_000), CaptionWord("is", 1_100_000), CaptionWord("a", 1_200_000),
            CaptionWord("test", 1_400_000),
            CaptionWord("after", 4 * s), CaptionWord("pause", 4 * s + 300_000),
        )
        val caps = Captions.group(words, 10 * s, ::id)
        assertEquals(listOf("Hello there.", "This is a test", "after pause"), caps.map { it.text })
        assertEquals(900_000L, caps[0].endUs) // ends where the next caption starts
        assertTrue(caps.all { it.isCaption })
    }

    @Test
    fun srtFormat() {
        val caps = listOf(Captions.style("a", "Hi", 1_500_000, 1_000_000), TextItem(id = "t", text = "Title", startUs = 0))
        assertEquals("1\n00:00:01,500 --> 00:00:02,500\nHi\n", Captions.toSrt(caps))
    }

    @Test
    fun templateKeepsSlotsLookAndText() {
        val slot = Clip(id = "s", mediaUri = "old", mediaType = MediaType.VIDEO, sourceDurationUs = 20 * s, sourceStartUs = 5 * s, sourceEndUs = 8 * s,
            color = ColorGrade(filter = Filter.WARM), transitionOut = Transition(TransitionType.FLASH))
        val template = Project(id = "t", name = "Tpl", createdAtMs = 0, updatedAtMs = 0).addClips(listOf(slot, slot.copy(id = "s2")))
            .addText(TextItem(id = "x", text = "Title", startUs = 0))
        val media = listOf(
            Clip(id = "n1", mediaUri = "new1", mediaType = MediaType.VIDEO, sourceDurationUs = 2 * s),
            Clip.image("n2", "new2"),
        )
        val p = template.applyTemplate(media, "p", "Mine", 42)
        val (a, b) = p.mainTrack.clips
        assertEquals(2 * s, a.durationUs) // new video shorter than the 3 s slot
        assertEquals(Filter.WARM, a.color.filter)
        assertEquals(3 * s, b.durationUs) // photo takes the slot length
        assertEquals("Title", p.texts.single().text)
        assertEquals("p", p.id)
    }
}
