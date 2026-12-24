package com.tonyvid.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionedEditsTest {
    private val s = MICROS_PER_SECOND

    private fun audio(id: String, seconds: Long, startS: Long) = Clip(
        id = id, mediaUri = "content://a/$id", mediaType = MediaType.AUDIO,
        sourceDurationUs = seconds * s, startUs = startS * s,
    )

    private fun video(id: String, seconds: Long) = Clip(
        id = id, mediaUri = "content://v/$id", mediaType = MediaType.VIDEO, sourceDurationUs = seconds * s,
    )

    private val base = Project(id = "p", name = "t", createdAtMs = 0, updatedAtMs = 0)
        .addClips(listOf(video("v1", 10), video("v2", 10)))

    @Test
    fun overlappingAudioGoesOnNewTrack() {
        val p = base.addAudioClip(audio("a", 5, 0), "t1").addAudioClip(audio("b", 5, 2), "t2").addAudioClip(audio("c", 5, 6), "t3")
        assertEquals(2, p.audioTracks.size)
        assertEquals(listOf("a", "c"), p.audioTracks[0].clips.map { it.id })
        assertEquals(listOf("b"), p.audioTracks[1].clips.map { it.id })
    }

    @Test
    fun moveStopsAtNeighbours() {
        val p = base.addAudioClip(audio("a", 5, 0), "t1").addAudioClip(audio("c", 5, 10), "t1")
        assertEquals(5 * s, p.moveAudioClip("c", 1 * s)!!.findAudioClip("c")!!.startUs)
        assertEquals(5 * s, p.moveAudioClip("a", 8 * s)!!.findAudioClip("a")!!.startUs)
        assertEquals(0L, p.moveAudioClip("a", -3 * s)!!.findAudioClip("a")!!.startUs)
    }

    @Test
    fun trimmingInPointKeepsEndFixed() {
        val p = base.addAudioClip(audio("a", 10, 2), "t1").trimAudioClip("a", 3 * s, 10 * s)!!
        val c = p.findAudioClip("a")!!
        assertEquals(5 * s, c.startUs)
        assertEquals(12 * s, c.endUs)
    }

    @Test
    fun splitAndRemove() {
        val p = base.addAudioClip(audio("a", 10, 2), "t1").splitAudioAt("a", 6 * s, "a2")!!
        val (first, second) = p.audioTracks.single().clips
        assertEquals(6 * s, first.endUs)
        assertEquals(6 * s, second.startUs)
        assertEquals(4 * s, second.sourceStartUs)
        val removed = p.removeAudioClip("a")!!.removeAudioClip("a2")!!
        assertTrue(removed.audioTracks.isEmpty())
    }

    @Test
    fun detachAudioMutesVideoAndCreatesAlignedClip() {
        val p = base.detachAudio("v2", "a", "t1")!!
        assertEquals(0f, p.mainTrack.clips[1].volume)
        val a = p.findAudioClip("a")!!
        assertEquals(10 * s, a.startUs)
        assertEquals(MediaType.AUDIO, a.mediaType)
        assertNull(p.detachAudio("v2", "x", "t2")) // already muted
    }

    @Test
    fun audioIsCutAtEndOfVideo() {
        val p = base.addAudioClip(audio("a", 30, 15), "t1").addAudioClip(audio("b", 5, 46), "t1")
        val clips = p.audioClipsWithinDuration(p.audioTracks.single())
        assertEquals(1, clips.size)
        assertEquals(20 * s, clips.single().endUs)
    }

    @Test
    fun fadesAreCappedAtHalfTheClip() {
        val p = base.addAudioClip(audio("a", 4, 0), "t1").setAudioFades("a", 5 * s, 1 * s)!!
        assertEquals(2 * s, p.findAudioClip("a")!!.fadeInUs)
    }

    @Test
    fun textEdits() {
        val t = TextItem(id = "t", text = "Hello", startUs = 2 * s)
        var p = base.addText(t)
        p = p.trimText("t", 1 * s, 1 * s)!!
        assertEquals(MIN_TEXT_DURATION_US, p.texts.single().durationUs)
        p = p.moveText("t", -5)!!
        assertEquals(0L, p.texts.single().startUs)
        p = p.duplicateText("t", "t2")!!
        assertEquals(p.texts[0].endUs, p.texts[1].startUs)
        assertNotNull(p.removeText("t"))
    }

    @Test
    fun noneFilterIsIdentity() {
        assertTrue(ColorGrade().isIdentity)
        assertTrue(!ColorGrade(filter = Filter.MONO).isIdentity)
        assertTrue(ColorGrade(filter = Filter.MONO, filterIntensity = 0f).isIdentity)
        assertEquals(-0.5f, ColorGrade(filter = Filter.MONO, filterIntensity = 0.5f).resolve().saturation)
    }
}
