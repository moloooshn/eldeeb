package com.mohamedsaad.eldeeb.files

import android.os.StatFs
import java.io.File

/**
 * The phone's storage, as the files screen draws it: a bar of what is used and the two numbers
 * beside it. Read straight from the volume the downloads land on, so the number is the phone's
 * own answer rather than something the app remembered.
 */
data class StorageInfo(val totalBytes: Long, val freeBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)

    /** 0f when the volume reports nothing usable, so the bar draws empty instead of dividing by zero. */
    val usedFraction: Float
        get() = if (totalBytes > 0) (usedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

/**
 * Reads the volume a download folder sits on.
 *
 * `StatFs` and not a cached number: free space changes while the app is open - every finished
 * download moves it - and a stale bar is the kind of small lie that makes a screen untrustworthy.
 * A folder that cannot be read yields null and the screen says so instead of drawing a zero.
 */
fun readStorage(dir: File?): StorageInfo? {
    if (dir == null) return null
    return runCatching {
        val stat = StatFs(dir.absolutePath)
        StorageInfo(totalBytes = stat.totalBytes, freeBytes = stat.availableBytes)
    }.getOrNull()
}
