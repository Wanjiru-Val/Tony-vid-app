package com.tonyvid.app.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Pulls full-resolution still frames out of videos. */
class FrameGrabber(private val context: Context) {

    private suspend fun grab(uri: String, timeUs: Long): Bitmap = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uri))
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: throw IllegalStateException("Couldn't read that frame.")
        } finally {
            retriever.release()
        }
    }

    /** Saves the frame in app storage, for a freeze-frame clip. Returns a file URI. */
    suspend fun freezeFrame(uri: String, timeUs: Long): Uri {
        val bitmap = grab(uri, timeUs)
        return withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "stills").apply { mkdirs() }
            val file = File(dir, "${UUID.randomUUID()}.jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            bitmap.recycle()
            Uri.fromFile(file)
        }
    }

    /** Saves the frame to the Gallery under Pictures/[VideoExporter.ALBUM]. */
    suspend fun saveToGallery(uri: String, timeUs: Long): Uri {
        val bitmap = grab(uri, timeUs)
        return withContext(Dispatchers.IO) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Still_$stamp.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/${VideoExporter.ALBUM}")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val out = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IllegalStateException("Could not create the file in the Gallery.")
            resolver.openOutputStream(out)!!.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            resolver.update(out, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            bitmap.recycle()
            out
        }
    }
}
