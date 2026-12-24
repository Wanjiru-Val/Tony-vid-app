package com.tonyvid.app.engine

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** Reads basic facts about picked media and turns it into clips. */
class MediaProbe(private val context: Context) {

    /**
     * Builds clips for the picked files, in order. Files that can't be read are skipped and
     * reported in the second value.
     */
    suspend fun toClips(uris: List<Uri>): Pair<List<Clip>, Int> = withContext(Dispatchers.IO) {
        var failed = 0
        val clips = uris.mapNotNull { uri ->
            runCatching { probe(uri) }.getOrNull().also { if (it == null) failed++ }
        }
        clips to failed
    }

    private fun probe(uri: Uri): Clip? {
        keepAccess(uri)
        val mime = context.contentResolver.getType(uri)
        val id = UUID.randomUUID().toString()
        if (mime?.startsWith("image/") == true) return Clip.image(id, uri.toString(), mime)

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            if (durationMs <= 0) return null
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            return Clip(
                id = id,
                mediaUri = uri.toString(),
                mediaType = if (hasVideo) MediaType.VIDEO else MediaType.AUDIO,
                sourceDurationUs = durationMs * 1000,
                mimeType = mime,
                name = title?.takeIf { it.isNotBlank() } ?: displayName(uri),
            )
        } finally {
            retriever.release()
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.substringBeforeLast('.') else null
        }
    }.getOrNull()

    /** Keeps read access after the app restarts, so projects can reopen their media. */
    private fun keepAccess(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Some sources don't offer lasting access; the clip still works until the app restarts.
        }
    }
}
