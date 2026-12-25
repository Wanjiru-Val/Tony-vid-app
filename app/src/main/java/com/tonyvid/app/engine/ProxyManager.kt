package com.tonyvid.app.engine

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.tonyvid.core.model.Clip
import com.tonyvid.core.model.MediaType
import com.tonyvid.core.model.Project
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Makes light 720p stand-in copies of heavy clips (larger than 1080p, such as 4K and 8K) so the
 * preview stays smooth. Export always reads the originals. Copies are made one at a time in the
 * background and kept in app storage.
 */
@UnstableApi
class ProxyManager(private val context: Context, private val scope: CoroutineScope) {
    private val dir = File(context.filesDir, "proxies").apply { mkdirs() }
    private val queue = ArrayDeque<String>()
    private var worker: Job? = null

    /** Number of copies still to make, for a quiet status line. */
    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending.asStateFlow()

    /** Bumps when a new copy is ready, so the preview can reload. */
    private val _ready = MutableStateFlow(0)
    val ready: StateFlow<Int> = _ready.asStateFlow()

    private fun fileFor(uri: String) = File(dir, MessageDigest.getInstance("SHA-1").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) } + ".mp4")

    /** The stand-in for [clip], if one is ready; otherwise the original. */
    fun uriFor(clip: Clip): String {
        if (clip.mediaType != MediaType.VIDEO) return clip.mediaUri
        val f = fileFor(clip.mediaUri)
        return if (f.exists() && f.length() > 0) Uri.fromFile(f).toString() else clip.mediaUri
    }

    private fun needsProxy(clip: Clip) = clip.mediaType == MediaType.VIDEO && clip.width.toLong() * clip.height > 1920L * 1088

    /** Queues copies for every heavy video in the project that doesn't have one yet. */
    fun ensure(project: Project) {
        val heavy = project.tracks.flatMap { it.clips }.filter(::needsProxy).map { it.mediaUri }.distinct()
            .filter { !fileFor(it).exists() && it !in queue }
        if (heavy.isEmpty()) return
        queue.addAll(heavy)
        _pending.value = queue.size
        if (worker?.isActive != true) worker = scope.launch { drain() }
    }

    private suspend fun drain() {
        while (queue.isNotEmpty()) {
            val uri = queue.first()
            runCatching { make(uri) }
            queue.removeFirst()
            _pending.value = queue.size
        }
    }

    private suspend fun make(uri: String) {
        val out = fileFor(uri)
        val tmp = File(dir, out.name + ".part").apply { delete() }
        val done = CompletableDeferred<Unit>()
        withContext(Dispatchers.Main) {
            val item = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setEffects(Effects(emptyList(), listOf(Presentation.createForShortSide(720))))
                .build()
            Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { done.complete(Unit) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        done.completeExceptionally(exportException)
                    }
                })
                .build()
                .start(item, tmp.absolutePath)
        }
        try {
            done.await()
            if (tmp.renameTo(out)) _ready.value++
        } finally {
            tmp.delete()
        }
    }
}
