package com.mohamedsaad.eldeeb.files

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

/**
 * Copies a finished download into the public Downloads folder (Downloads/ElDeeb) through
 * MediaStore, so it shows up in the phone's Files app instead of staying in app storage.
 */
object FileSaver {

    const val FOLDER = "ElDeeb"

    /**
     * Where files land, spelled once. Android calls the public folder "Download" (singular);
     * the app used to print "Downloads" in one place and write "Download" in another, and a
     * file manager showing the real path then reads like "Download//ElDeeb".
     */
    const val DISPLAY_PATH = "Download/ElDeeb"
    private const val RELATIVE_PATH = "Download/ElDeeb"

    fun publish(context: Context, source: File): Uri? {
        if (!source.exists() || source.length() <= 0L) return null
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
            put(MediaStore.MediaColumns.MIME_TYPE, guessMime(source.name))
            put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return null

        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            } ?: return null
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            uri
        }.getOrElse {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus" -> "audio/opus"
        "pdf" -> "application/pdf"
        "zip" -> "application/zip"
        "rar" -> "application/vnd.rar"
        "7z" -> "application/x-7z-compressed"
        "apk" -> "application/vnd.android.package-archive"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "txt" -> "text/plain"
        "iso" -> "application/x-iso9660-image"
        else -> "application/octet-stream"
    }
}
