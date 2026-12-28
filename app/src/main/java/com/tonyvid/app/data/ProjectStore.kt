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

    private fun backupFor(id: String) = File(dir, "$id.json.bak")

    private fun read(file: File): Project? = runCatching { ProjectJson.decode(file.readText()) }.getOrNull()

    /** Reads a project, falling back to the previous save if the file is damaged (and repairing it). */
    private fun readWithFallback(id: String): Project? {
        read(fileFor(id))?.let { return it }
        val backup = backupFor(id)
        val restored = read(backup) ?: return null
        runCatching { backup.copyTo(fileFor(id), overwrite = true) }
        return restored
    }

    private fun ids(): List<String> = dir.listFiles { f -> f.extension == "json" }.orEmpty().map { it.nameWithoutExtension }

    suspend fun list(): List<Project> = withContext(Dispatchers.IO) {
        ids().mapNotNull(::readWithFallback).sortedByDescending { it.updatedAtMs }
    }

    /** Projects whose file and backup are both damaged. Their files are kept, never deleted here. */
    suspend fun unreadable(): List<String> = withContext(Dispatchers.IO) {
        ids().filter { readWithFallback(it) == null }
    }

    /** The damaged file itself, so it can be shared for repair. */
    fun damagedFile(id: String): File = fileFor(id)

    suspend fun load(id: String): Project? = withContext(Dispatchers.IO) { readWithFallback(id) }

    suspend fun save(project: Project): Project = withContext(Dispatchers.IO) {
        val stamped = project.copy(updatedAtMs = clock())
        // Write to a temp file then rename, so a crash mid-write never corrupts a project.
        val tmp = File(dir, "${project.id}.json.tmp")
        tmp.writeText(ProjectJson.encode(stamped))
        // Keep the last good save as a backup before replacing it.
        val current = fileFor(project.id)
        if (read(current) != null) current.copyTo(backupFor(project.id), overwrite = true)
        check(tmp.renameTo(current)) { "Could not save project ${project.id}" }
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
        backupFor(id).delete()
        Unit
    }
}
