package com.mohamedsaad.eldeeb.media

import java.io.File
import java.io.RandomAccessFile
import java.util.Base64

/**
 * Receives a file that only exists inside a web page: the page reads its own blob and hands it
 * over in base64 chunks, and this writes each chunk at its offset instead of holding the file
 * in memory.
 *
 * Chunks may arrive out of order, a chunk may be shorter than the announced size (the last
 * one always is), and the page may repeat one. Progress counts each offset once, so a repeated
 * chunk cannot push the bar past the real total.
 */
class BlobSink(
    private val target: File,
    private val totalBytes: Long,
    val chunkSize: Int,
) {
    private val part = File(target.parentFile, target.name + ".part")
    private var file: RandomAccessFile? = null
    private val seen = HashSet<Int>()

    var receivedBytes: Long = 0L
        private set
    var finished: Boolean = false
        private set
    private var cancelled = false

    val progress: Float
        get() = if (totalBytes <= 0L) 0f else (receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)

    private fun open(): RandomAccessFile {
        file?.let { return it }
        target.parentFile?.mkdirs()
        val opened = RandomAccessFile(part, "rw")
        opened.setLength(0L)
        file = opened
        return opened
    }

    /** Returns false when the chunk is a duplicate, malformed, or arrives after a cancel. */
    fun accept(index: Int, base64: String): Boolean {
        if (cancelled || finished || index < 0) return false
        val bytes = runCatching { Base64.getDecoder().decode(base64) }.getOrNull() ?: return false
        if (bytes.isEmpty()) return false
        val offset = index.toLong() * chunkSize.toLong()
        if (totalBytes > 0L && offset + bytes.size > totalBytes + chunkSize) return false
        synchronized(this) {
            if (cancelled) return false
            if (!seen.add(index)) return false
            runCatching {
                open().seek(offset)
                file?.write(bytes)
            }.onFailure { return false }
            receivedBytes += bytes.size.toLong()
        }
        return true
    }

    /** Closes the file and puts it at its final name. Null when nothing usable arrived. */
    fun finish(): File? {
        synchronized(this) {
            if (cancelled) return null
            val current = file
            runCatching { current?.fd?.sync() }
            runCatching { current?.close() }
            file = null
            finished = true
            if (!part.exists() || part.length() == 0L) return null
            if (target.exists()) target.delete()
            return if (part.renameTo(target)) target else null
        }
    }

    fun cancel() {
        synchronized(this) {
            cancelled = true
            runCatching { file?.close() }
            file = null
            runCatching { part.delete() }
        }
    }
}
