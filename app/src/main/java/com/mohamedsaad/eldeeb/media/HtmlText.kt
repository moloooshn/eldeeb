package com.mohamedsaad.eldeeb.media

/**
 * What a page writes into a title, turned into the text a person reads.
 *
 * Instagram hands back its title escaped as HTML, and in places escaped twice: the sheet showed
 * `Hamed Alidoost … Instagram&amp;#x200e;: "&amp;#x6af;…` where the caption should have been. A
 * file named from that title carried the same garbage into storage, which is worse - it is the
 * name he sees in a file manager weeks later.
 *
 * Two things happen here. Entities are decoded, named and numeric, repeatedly until the text
 * stops changing, because `&amp;#x200e;` is a mark written twice. Then the invisible marks that
 * pages put around Arabic and Hebrew text are removed: they are direction hints for a browser,
 * not part of the words, and they show up as boxes in some players.
 */
object HtmlText {

    /** The named entities that turn up in titles. Anything else is left as it was written. */
    private val NAMED = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "hellip" to "…",
        "mdash" to "—",
        "ndash" to "–",
        "lsquo" to "'",
        "rsquo" to "'",
        "ldquo" to "\"",
        "rdquo" to "\"",
        "middot" to "·",
        "bull" to "•",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "deg" to "°",
        "times" to "×",
        "laquo" to "«",
        "raquo" to "»",
        // The marks themselves: decoded to nothing on purpose.
        "zwnj" to "",
        "zwj" to "",
        "lrm" to "",
        "rlm" to "",
    )

    private val ENTITY = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z][a-zA-Z0-9]{1,31});")

    /** Zero-width and bidi-control characters: not words, and invisible until they are not. */
    private val MARKS = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u2069\\uFEFF\\u00AD]")

    private val RUNS = Regex("[ \\t\\u00A0]{2,}")

    fun decode(raw: String): String {
        var text = raw
        // Three passes at most: an entity that decodes into another entity is the double
        // escaping Instagram writes, and a third pass covers an escape of that.
        for (pass in 1..3) {
            val next = ENTITY.replace(text) { match ->
                val body = match.groupValues[1]
                when {
                    body.startsWith("#x") || body.startsWith("#X") ->
                        body.substring(2).toIntOrNull(16)?.let(::character) ?: match.value
                    body.startsWith("#") ->
                        body.substring(1).toIntOrNull()?.let(::character) ?: match.value
                    else -> NAMED[body.lowercase()] ?: match.value
                }
            }
            if (next == text) break
            text = next
        }
        return RUNS.replace(MARKS.replace(text, ""), " ").trim()
    }

    /** A code point as text; anything outside the range, or a lone surrogate, disappears. */
    private fun character(code: Int): String =
        if (code in 0x1..0x10FFFF && code !in 0xD800..0xDFFF) {
            String(Character.toChars(code))
        } else {
            ""
        }
}
