package dev.flux.browser.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dev.flux.engine.controller.FilePublisher
import dev.flux.engine.model.DownloadTask
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Publishes verified temporary files from :engine into Downloads/FluxBrowserProto.
 * Throws on failure so FluxController preserves the partial file rather than deleting it.
 */
class PrototypeFilePublisher(
    private val context: Context
) : FilePublisher {

    override suspend fun publish(task: DownloadTask, tempFile: File): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            publishToMediaStore(task, tempFile)
        } else {
            publishToAppDownloads(task, tempFile)
        }

    private fun publishToMediaStore(task: DownloadTask, tempFile: File): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, task.fileName)
            put(MediaStore.Downloads.MIME_TYPE, task.mimeType ?: "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/FluxBrowserProto")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Failed to create MediaStore entry for ${task.fileName}")

        return try {
            val out = resolver.openOutputStream(uri)
                ?: throw IOException("Failed to open MediaStore output stream")
            out.use { output ->
                FileInputStream(tempFile).use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri.toString()
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun publishToAppDownloads(task: DownloadTask, tempFile: File): String {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val dir = File(base, "FluxBrowserProto").apply { mkdirs() }
        val dest = File(dir, task.fileName)
        tempFile.copyTo(dest, overwrite = true)
        return Uri.fromFile(dest).toString()
    }
}
