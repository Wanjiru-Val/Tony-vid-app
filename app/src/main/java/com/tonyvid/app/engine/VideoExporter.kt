package com.tonyvid.app.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.tonyvid.core.model.ExportSettings
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.VideoCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Renders a project to an MP4 and saves it to the phone's Gallery (Movies/[ALBUM]). */
@UnstableApi
class VideoExporter(private val context: Context) {

    /**
     * Exports and returns the Gallery URI of the saved video. Cancelling the coroutine stops the
     * export and deletes the partial file. [onProgress] receives 0–100.
     */
    suspend fun export(project: Project, settings: ExportSettings, onProgress: (Int) -> Unit): Uri {
        val size = settings.outputSize(project.canvas.aspectRatio)
        val keepHdr = settings.hdr && settings.codec == VideoCodec.HEVC
        val composition = CompositionFactory.build(context, project, size, settings.frameRate, keepHdr = keepHdr)
            ?: throw IllegalStateException("The project has no clips to export.")

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // Leftovers from an interrupted export.
        val output = File(dir, "export.mp4")

        try {
            withContext(Dispatchers.Main) { runTransformer(composition, settings, project, output, onProgress) }
            return saveToGallery(output, project.name)
        } finally {
            output.delete()
        }
    }

    private suspend fun runTransformer(
        composition: Composition,
        settings: ExportSettings,
        project: Project,
        output: File,
        onProgress: (Int) -> Unit,
    ) = coroutineScope {
        val encoderSettings = VideoEncoderSettings.Builder()
            .setBitrate(settings.bitrate(project.canvas.aspectRatio))
            .build()
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(encoderSettings)
            .setEnableFallback(true)
            .build()

        val done = CompletableDeferred<Unit>()
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(if (settings.codec == VideoCodec.HEVC) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    done.complete(Unit)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    done.completeExceptionally(exportException)
                }
            })
            .build()
        transformer.start(composition, output.absolutePath)

        val progressJob = launch {
            val holder = ProgressHolder()
            while (isActive) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                delay(250)
            }
        }
        try {
            done.await()
            onProgress(100)
        } catch (e: CancellationException) {
            transformer.cancel()
            throw e
        } finally {
            progressJob.cancel()
        }
    }

    private suspend fun saveToGallery(file: File, projectName: String): Uri = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName = projectName.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { "Video" }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "${safeName}_$stamp.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$ALBUM")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IllegalStateException("Could not create the file in the Gallery.")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        uri
    }

    companion object {
        const val ALBUM = "Video Editor"
    }
}
