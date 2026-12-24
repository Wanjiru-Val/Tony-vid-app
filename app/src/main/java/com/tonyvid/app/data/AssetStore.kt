package com.tonyvid.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.ProjectJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** A file the user imported once and can reuse: a font, a LUT or a template. */
data class Asset(val name: String, val path: String)

/**
 * Keeps imported fonts and LUTs in app storage so they can be reused across projects. File names
 * hold the display name: "<name>__<id>.<ext>".
 */
class AssetStore(private val context: Context) {

    private fun dir(kind: String) = File(context.filesDir, kind).apply { mkdirs() }

    private fun list(kind: String, ext: String): List<Asset> = dir(kind).listFiles { f -> f.extension.equals(ext, true) }.orEmpty()
        .sortedByDescending { it.lastModified() }
        .map { f -> Asset(f.nameWithoutExtension.substringBefore("__").ifBlank { f.nameWithoutExtension }, f.absolutePath) }

    fun fonts(): List<Asset> = list("fonts", "ttf") + list("fonts", "otf")

    fun luts(): List<Asset> = list("luts", "cube")

    /** Copies [uri] into storage; [validate] can reject it by throwing. */
    suspend fun import(kind: String, uri: Uri, defaultExt: String, validate: (File) -> Unit = {}): Asset = withContext(Dispatchers.IO) {
        val display = displayName(uri) ?: "Imported.$defaultExt"
        val base = display.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9 _-]"), "").ifBlank { "Imported" }
        val ext = display.substringAfterLast('.', defaultExt).lowercase().takeIf { it.length in 2..4 } ?: defaultExt
        val file = File(dir(kind), "${base}__${UUID.randomUUID().toString().take(8)}.$ext")
        context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        try {
            validate(file)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        Asset(base, file.absolutePath)
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    // region Templates

    suspend fun templates(): List<Project> = withContext(Dispatchers.IO) {
        dir("templates").listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { runCatching { ProjectJson.decode(it.readText()) }.getOrNull() }
            .sortedByDescending { it.updatedAtMs }
    }

    suspend fun saveTemplate(project: Project, name: String) = withContext(Dispatchers.IO) {
        val template = project.copy(id = UUID.randomUUID().toString(), name = name, updatedAtMs = System.currentTimeMillis())
        File(dir("templates"), "${template.id}.json").writeText(ProjectJson.encode(template))
    }

    suspend fun deleteTemplate(id: String) = withContext(Dispatchers.IO) { File(dir("templates"), "$id.json").delete() }

    // endregion
}
