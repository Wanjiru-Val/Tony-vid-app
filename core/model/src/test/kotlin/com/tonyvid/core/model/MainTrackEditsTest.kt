package com.tonyvid.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MainTrackEditsTest {

    private val s = MICROS_PER_SECOND

    private fun clip(id: String, seconds: Long, speed: Float = 1f) =
        Clip(id = id, mediaUri = "content://media/$id", mediaType = MediaType.VIDEO, sourceDurationUs = seconds * s, speed = speed)

    private fun project(vararg clips: Clip) =
        Project(id = "p", name = "Test", createdAtMs = 0, updatedAtMs = 0).addClips(clips.toList())

    @Test
    fun durationIsSumOfClips() {
        val p = project(clip("a", 5), clip("b", 3))
        assertEquals(8 * s, p.durationUs)
        assertEquals(listOf(0L, 5 * s), p.mainTrack.startTimesUs())
    }

    @Test
    fun clipAtFindsClipAndOffset() {
        val p = project(clip("a", 5), clip("b", 3))
        val pos = p.clipAt(6 * s)!!
        assertEquals("b", pos.clip.id)
        assertEquals(1 * s, pos.offsetUs)
        assertNull(p.clipAt(8 * s))
    }

    @Test
    fun splitCreatesTwoClipsCoveringTheOriginal() {
        val p = project(clip("a", 10)).splitAt(4 * s, newId = "a2")!!
        val (first, second) = p.mainTrack.clips
        assertEquals(0L, first.sourceStartUs)
        assertEquals(4 * s, first.sourceEndUs)
        assertEquals(4 * s, second.sourceStartUs)
        assertEquals(10 * s, second.sourceEndUs)
        assertEquals("a2", second.id)
        assertEquals(10 * s, p.durationUs)
    }

    @Test
    fun splitRespectsSpeed() {
        // 10 s of source at 2x occupies 5 s; splitting at 1 s on the timeline cuts 2 s into the source.
        val p = project(clip("a", 10, speed = 2f)).splitAt(1 * s, newId = "a2")!!
        assertEquals(2 * s, p.mainTrack.clips[0].sourceEndUs)
        assertEquals(5 * s, p.durationUs)
    }

    @Test
    fun splitOnReversedClipCutsFromTheEnd() {
        val p = project(clip("a", 10)).setClipReversed("a", true)!!.splitAt(3 * s, newId = "a2")!!
        val (first, second) = p.mainTrack.clips
        assertEquals(7 * s, first.sourceStartUs)
        assertEquals(10 * s, first.sourceEndUs)
        assertEquals(0L, second.sourceStartUs)
        assertEquals(7 * s, second.sourceEndUs)
    }

    @Test
    fun splitTooCloseToEdgeIsRejected() {
        val p = project(clip("a", 10))
        assertNull(p.splitAt(50_000, newId = "x"))
        assertNull(p.splitAt(10 * s - 50_000, newId = "x"))
    }

    @Test
    fun trimClampsToSourceAndMinimumLength() {
        val p = project(clip("a", 10)).trimClip("a", sourceStartUs = -5 * s, sourceEndUs = 20 * s)!!
        val c = p.mainTrack.clips.single()
        assertEquals(0L, c.sourceStartUs)
        assertEquals(10 * s, c.sourceEndUs)

        val tiny = project(clip("a", 10)).trimClip("a", sourceStartUs = 5 * s, sourceEndUs = 5 * s)!!
        assertEquals(Clip.MIN_DURATION_US, tiny.mainTrack.clips.single().durationUs)
    }

    @Test
    fun moveRemoveDuplicate() {
        val p = project(clip("a", 1), clip("b", 1), clip("c", 1))
        assertEquals(listOf("b", "c", "a"), p.moveClip(0, 2)!!.mainTrack.clips.map { it.id })
        assertEquals(listOf("a", "c"), p.removeClip("b")!!.mainTrack.clips.map { it.id })
        assertEquals(listOf("a", "a-copy", "b", "c"), p.duplicateClip("a", "a-copy")!!.mainTrack.clips.map { it.id })
        assertNull(p.removeClip("missing"))
        assertNull(p.moveClip(0, 5))
    }

    @Test
    fun speedChangesDurationAndIsClamped() {
        val p = project(clip("a", 8))
        assertEquals(4 * s, p.setClipSpeed("a", 2f)!!.durationUs)
        assertEquals(2 * s, p.setClipSpeed("a", 100f)!!.durationUs) // clamped to 4x
    }

    @Test
    fun historyUndoRedo() {
        var h = EditHistory(0)
        h = h.push(1).push(2)
        assertTrue(h.canUndo)
        h = h.undo()
        assertEquals(1, h.present)
        assertTrue(h.canRedo)
        h = h.redo()
        assertEquals(2, h.present)
        h = h.undo().push(5)
        assertFalse(h.canRedo)
        assertEquals(5, h.present)
    }

    @Test
    fun historyRespectsLimit() {
        var h = EditHistory(0, limit = 2)
        h = h.push(1).push(2).push(3)
        h = h.undo().undo().undo()
        assertEquals(1, h.present)
    }

    @Test
    fun jsonRoundTrip() {
        val p = project(clip("a", 5), clip("b", 3, speed = 1.5f))
            .copy(canvas = Canvas(AspectRatio.PORTRAIT_9_16, CanvasBackground.Solid(0xFF000000)))
        assertEquals(p, ProjectJson.decode(ProjectJson.encode(p)))
    }
}
