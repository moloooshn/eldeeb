package com.mohamedsaad.eldeeb.engine

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

/**
 * A finished download is only a download if its bytes are a file.
 *
 * Sites answer an expired or unsigned media link with their own web page, and aria2 saves that
 * page happily: the row reaches 100% and looks like a success. Reading the first bytes is the
 * only honest test, and it has to ignore the file name - TikTok's own media URLs end in "/", so
 * aria2 names the real audio "index.html". A name proves nothing; the bytes do.
 */
object ContentSniff {

    val PAGE: String get() = Strings.get(R.string.err_page_not_file)
    val DATA: String get() = Strings.get(R.string.err_data_not_file)

    /** The reason this head is not a file, or null when it is one. */
    fun reason(head: String): String? {
        val text = head.trimStart()
        if (text.isEmpty()) return null
        return when {
            text.startsWith("<!DOCTYPE", ignoreCase = true) ||
                text.startsWith("<html", ignoreCase = true) ||
                text.startsWith("<head", ignoreCase = true) -> PAGE
            text.startsWith("{") || text.startsWith("[") -> DATA
            else -> null
        }
    }
}
