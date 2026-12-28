package com.mohamedsaad.eldeeb.engine

import java.io.File
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

/**
 * The check that has to pass before a row may say «خلص».
 *
 * aria2 saying "complete" is not the same as a file being on the phone: a name that already
 * existed, a folder that refused the write, a size that does not match what the server
 * promised - all of those ended as a 100% card with nothing behind it. This answers one
 * question, in Arabic, when the answer is no.
 */
object Completion {

    /** Null when the file is really there and really the size it should be. */
    fun problem(dir: File, name: String, expectedBytes: Long): String? {
        val file = File(dir, name)
        if (!file.exists()) {
            return Strings.get(R.string.cmp_missing)
        }
        if (file.length() <= 0L) {
            return Strings.get(R.string.cmp_empty)
        }
        if (expectedBytes > 0L && file.length() != expectedBytes) {
            return Strings.get(R.string.cmp_partial, human(file.length()), human(expectedBytes))
        }
        return null
    }

    private fun human(bytes: Long): String {
        val mb = bytes / 1024.0 / 1024.0
        return if (mb >= 1.0) {
            Strings.get(R.string.unit_mb, String.format(java.util.Locale.US, "%.1f", mb))
        } else {
            Strings.get(R.string.unit_kb, (bytes / 1024).toString())
        }
    }
}
