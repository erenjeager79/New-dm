package dev.flux.app.data.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import dev.flux.engine.controller.FilePublisher
import dev.flux.engine.model.DownloadTask
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Publishes verified temporary files into MediaStore Downloads or a user-chosen SAF directory.
 * Throws on any failure so FluxController preserves the temporary file for retry without redownloading.
 */
class MediaStorePublisher(
    private val context: Context,
    private val customTreeUriProvider: () -> String?
) : FilePublisher {

    override suspend fun publish(task: DownloadTask, tempFile: File): String {
        val customTree = customTreeUriProvider()
        if (!customTree.isNullOrBlank()) {
            return publishToSafTree(Uri.parse(customTree), task, tempFile)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            publishToMediaStore(task, tempFile)
        } else {
            publishToAppDownloads(task, tempFile)
        }
    }

    private fun publishToMediaStore(task: DownloadTask, tempFile: File): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, task.fileName)
            put(MediaStore.Downloads.MIME_TYPE, task.mimeType ?: "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Flux")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Failed to allocate MediaStore entry for ${task.fileName}")

        return try {
            val out = resolver.openOutputStream(uri)
                ?: throw IOException("Failed to open MediaStore output stream")
            out.use { output ->
                FileInputStream(tempFile).use { input -> input.copyTo(output, bufferSize = 64 * 1024) }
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

    private fun publishToSafTree(treeUri: Uri, task: DownloadTask, tempFile: File): String {
        val resolver = context.contentResolver
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val created = DocumentsContract.createDocument(
            resolver,
            parentUri,
            task.mimeType ?: "application/octet-stream",
            task.fileName
        ) ?: throw IOException("Failed to create SAF document for ${task.fileName}")

        return try {
            val out = resolver.openOutputStream(created)
                ?: throw IOException("Failed to open SAF output stream")
            out.use { output ->
                FileInputStream(tempFile).use { input -> input.copyTo(output, bufferSize = 64 * 1024) }
            }
            created.toString()
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            throw e
        }
    }

    private fun publishToAppDownloads(task: DownloadTask, tempFile: File): String {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val dir = File(base, "Flux").apply { mkdirs() }
        val dest = File(dir, task.fileName)
        tempFile.copyTo(dest, overwrite = true)
        return Uri.fromFile(dest).toString()
    }
}
