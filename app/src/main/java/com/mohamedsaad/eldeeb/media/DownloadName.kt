package com.mohamedsaad.eldeeb.media

/**
 * The name a media download is saved under.
 *
 * TikTok's media URLs end in "/" - the file name lives in the query string - so left to itself
 * aria2 calls every one of them "index.html", including the sound. The name has to come from
 * the page title instead, which is also the only name a person recognises in their files.
 */
object DownloadName {

    private const val MAX = 60

    /**
     * The clip's own title is the file's name, and nothing is added to it.
     *
     * It used to be "<title> - صوت" for a sound, which on a sound that carried no title of its
     * own produced "صوت - صوت": a name that says nothing, repeats itself, and is the same for
     * every sound he saves.
     */
    fun forChoice(title: String?, ext: String, audioOnly: Boolean): String {
        val clean = safe(title.orEmpty())
        val base = shorten(clean).ifBlank { if (audioOnly) "صوت" else "فيديو" }
        val suffix = ext.ifBlank { if (audioOnly) "m4a" else "mp4" }.lowercase()
        return base + "." + suffix
    }

    /**
     * A long title is cut at a word, not in the middle of one: "كلمة كلمة كلم" reads as a
     * broken word, while dropping the word that does not fit reads as a title.
     */
    private fun shorten(text: String): String {
        if (text.length <= MAX) return text
        val cut = text.take(MAX)
        val atSpace = cut.lastIndexOf(' ')
        val kept = if (atSpace > MAX / 2) cut.substring(0, atSpace) else cut
        return kept.trim().trimEnd('.', '-', '_', '|', '·')
    }

    /**
     * A page title is not a file name. Hashtags and mentions are the page talking about itself,
     * so they go; everything a file system refuses becomes one space; and the whole thing is
     * trimmed to what a file manager can show without hiding the extension.
     */
    fun safe(raw: String): String = HtmlText.decode(raw)
        .replace(Regex("#\\S+"), " ")
        .replace(Regex("@\\S+"), " ")
        .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F\\u007F-\\u009F]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('.', '-', '_', '|', '·')
}
