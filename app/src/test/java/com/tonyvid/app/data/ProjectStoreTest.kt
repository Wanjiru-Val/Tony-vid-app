package com.tonyvid.app.data

import com.tonyvid.core.model.Project
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Catches: a damaged project file making a project vanish from the list. */
class ProjectStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun store() = ProjectStore(tmp.root) { 1000L }
    private fun file(id: String) = File(tmp.root, "projects/$id.json")

    @Test
    fun damagedFileFallsBackToThePreviousSave() = runBlocking {
        val s = store()
        val p = s.create("Trip")
        s.save(p.copy(name = "Trip v2"))
        file(p.id).writeText("{ this is not json")
        val loaded = s.load(p.id)
        assertNotNull(loaded)
        assertEquals("Trip", loaded!!.name) // the save before the damaged one
        assertEquals(listOf(p.id), s.list().map { it.id })
    }

    @Test
    fun damagedFileWithNoBackupIsReportedNotDropped() = runBlocking {
        val s = store()
        val p = s.create("Only copy")
        file(p.id).writeText("garbage")
        File(tmp.root, "projects/${p.id}.json.bak").delete()
        assertTrue(s.list().isEmpty())
        assertEquals(listOf(p.id), s.unreadable())
        assertTrue("the damaged file is kept", file(p.id).exists())
    }

    @Test
    fun deleteRemovesTheBackupToo() = runBlocking {
        val s = store()
        val p = s.create("Gone")
        s.save(p.copy(name = "Gone 2"))
        s.delete(p.id)
        assertTrue(s.list().isEmpty())
        assertTrue(s.unreadable().isEmpty())
    }

    @Suppress("unused")
    private fun unused(p: Project) = p
}
