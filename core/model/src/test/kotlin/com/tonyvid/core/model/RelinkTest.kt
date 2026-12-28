package com.tonyvid.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Catches: no way to repair a project after its media was moved. */
class RelinkTest {
    private val s = MICROS_PER_SECOND

    @Test
    fun relinkReplacesEveryUseAndKeepsTrimsThatStillFit() {
        val a = Clip(id = "a", mediaUri = "old", mediaType = MediaType.VIDEO, sourceDurationUs = 20 * s, sourceStartUs = 2 * s, sourceEndUs = 6 * s)
        val b = Clip(id = "b", mediaUri = "old", mediaType = MediaType.VIDEO, sourceDurationUs = 20 * s, sourceStartUs = 15 * s, sourceEndUs = 19 * s)
        val c = Clip(id = "c", mediaUri = "other", mediaType = MediaType.VIDEO, sourceDurationUs = 5 * s)
        val p = Project(id = "p", name = "t", createdAtMs = 0, updatedAtMs = 0).addClips(listOf(a, b, c))
        val r = p.relinkMedia("old", "new", newDurationUs = 10 * s, mimeType = "video/mp4")
        val (ra, rb, rc) = r.mainTrack.clips
        assertEquals("new", ra.mediaUri)
        assertEquals(2 * s to 6 * s, ra.sourceStartUs to ra.sourceEndUs) // still fits in 10 s
        assertEquals("new", rb.mediaUri)
        assertEquals(0L to 4 * s, rb.sourceStartUs to rb.sourceEndUs) // past the end: same length from the start
        assertEquals("other", rc.mediaUri)
        assertEquals(10 * s, rb.sourceDurationUs)
    }
}
