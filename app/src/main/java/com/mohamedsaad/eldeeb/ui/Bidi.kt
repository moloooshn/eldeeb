package com.mohamedsaad.eldeeb.ui

/**
 * Isolates a run of text so the bidi algorithm cannot reorder it against the Arabic around it.
 *
 * Two forms, because the two cases are genuinely different:
 *  - ltr() for a run we know is left-to-right: a number, a URL, a host, a version string.
 *  - auto() for content that may be Arabic or Latin - a file name, a video title. It lets the
 *    run pick its own direction from its first strong character, which is the only safe
 *    choice when the name came from the user or from a site.
 *
 * Both wrap in U+2066/U+2068 .. U+2069, which the bidi algorithm treats as opaque: what is
 * inside keeps its own order and what is outside cannot bleed in.
 */
object Bidi {
    private const val LRI = "\u2066"
    private const val FSI = "\u2068"
    private const val PDI = "\u2069"

    fun ltr(value: String): String = if (value.isEmpty()) value else LRI + value + PDI

    fun ltr(value: Long): String = ltr(value.toString())

    fun ltr(value: Int): String = ltr(value.toString())

    fun auto(value: String): String = if (value.isEmpty()) value else FSI + value + PDI
}
