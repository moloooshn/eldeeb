package com.mohamedsaad.eldeeb.engine

import java.io.File

/**
 * A file name that is not already taken, so a second download of the same name never lands on
 * the first one.
 *
 * The bug this answers: the app handed aria2 the same `out` name every time, and with
 * `continue=true` aria2 found the old, already-complete file, called the new download finished
 * on the spot, and nothing new was ever written - the row went to 100% and the folder did not
 * change. Android's own file manager then showed a "name (1).apk" that was a copy of the old
 * file, not a new download.
 */
object UniqueName {

    private val COUNTER = Regex("\\s\\((\\d+)\\)$")

    /**
     * [name], or the first free "name (n).ext" after it. An existing " (n)" suffix is folded
     * back into the base first, so "app (1).apk" becomes "app (2).apk" and not "app (1) (1).apk".
     */
    fun free(name: String, exists: (String) -> Boolean): String {
        val cleaned = name.ifBlank { "ملف" }
        if (!exists(cleaned)) return cleaned

        val dot = cleaned.lastIndexOf('.')
        val hasExt = dot > 0 && dot < cleaned.length - 1
        val rawBase = if (hasExt) cleaned.substring(0, dot) else cleaned
        val ext = if (hasExt) cleaned.substring(dot) else ""
        val base = rawBase.replace(COUNTER, "").trim().ifBlank { "ملف" }

        var index = 1
        while (index < 1000) {
            val candidate = "$base ($index)$ext"
            if (!exists(candidate)) return candidate
            index++
        }
        // A thousand copies of one name is not a naming problem any more; a timestamp is.
        return "$base (${System.currentTimeMillis()})$ext"
    }

    /** The same rule against a real folder. */
    fun free(dir: File, name: String): String = free(name) { File(dir, it).exists() }
}
