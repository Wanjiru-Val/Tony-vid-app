package com.tonyvid.app.data

import com.tonyvid.core.model.Project
import com.tonyvid.core.model.ProjectJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Stores each project as one JSON file in the app's private storage.
 * Projects only reference media; the user's original files are never copied or changed.
 */
class ProjectStore(rootDir: File, private val clock: () -> Long = System::currentTimeMillis) {

    private val dir = File(rootDir, "projects").apply { mkdirs() }

    private fun fileFor(id: String) = File(dir, "$id.json")

    suspend fun list(): List<Project> = withContext(Dispatchers.IO) {
        dir.listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { runCatching { ProjectJson.decode(it.readText()) }.getOrNull() }
            .sortedByDescending { it.updatedAtMs }
    }

    suspend fun load(id: String): Project? = withContext(Dispatchers.IO) {
        fileFor(id).takeIf { it.exists() }?.let { ProjectJson.decode(it.readText()) }
    }

    suspend fun save(project: Project): Project = withContext(Dispatchers.IO) {
        val stamped = project.copy(updatedAtMs = clock())
        // Write to a temp file then rename, so a crash mid-write never corrupts a project.
        val tmp = File(dir, "${project.id}.json.tmp")
        tmp.writeText(ProjectJson.encode(stamped))
        check(tmp.renameTo(fileFor(project.id))) { "Could not save project ${project.id}" }
        stamped
    }

    suspend fun create(name: String): Project {
        val now = clock()
        return save(Project(id = UUID.randomUUID().toString(), name = name, createdAtMs = now, updatedAtMs = now))
    }

    suspend fun rename(id: String, name: String) {
        load(id)?.let { save(it.copy(name = name)) }
    }

    suspend fun duplicate(id: String): Project? {
        val original = load(id) ?: return null
        val now = clock()
        return save(original.copy(id = UUID.randomUUID().toString(), name = "${original.name} copy", createdAtMs = now))
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        fileFor(id).delete()
        Unit
    }
}
