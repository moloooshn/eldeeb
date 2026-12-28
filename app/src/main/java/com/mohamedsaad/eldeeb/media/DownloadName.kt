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

    fun forChoice(title: String?, ext: String, audioOnly: Boolean): String {
        val clean = safe(title.orEmpty()).ifBlank { if (audioOnly) "صوت" else "فيديو" }
        val base = (if (audioOnly) clean + " - صوت" else clean).take(MAX).trim().trimEnd('.')
        val suffix = ext.ifBlank { if (audioOnly) "m4a" else "mp4" }.lowercase()
        return base + "." + suffix
    }

    /**
     * A page title is not a file name. Hashtags and mentions are the page talking about itself,
     * so they go; everything a file system refuses becomes one space; and the whole thing is
     * trimmed to what a file manager can show without hiding the extension.
     */
    fun safe(raw: String): String = raw
        .replace(Regex("#\\S+"), " ")
        .replace(Regex("@\\S+"), " ")
        .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('.', '-', '_', '|', '·')
}
