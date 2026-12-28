package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException

/**
 * Sites whose pages carry a video and never hand out a URL that ends in a file extension.
 * The browser's media catcher works on extensions, so it can never see these; a link on one
 * of these hosts goes to the extractor instead of the queue.
 */
object VideoSites {
    private val HOSTS = listOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        // Short-form video and photo posts. Both are handled by the extractor that ships in
        // the app, so a link from the browser or the share sheet goes the same way a YouTube
        // link does instead of being fetched as a web page.
        "tiktok.com",
        "www.tiktok.com",
        "m.tiktok.com",
        "vm.tiktok.com",
        "vt.tiktok.com",
        "instagram.com",
        "www.instagram.com",
        "instagr.am",
        // Facebook: a shared video is a page, not a file. Left out of this list, a link he
        // shares went to the queue and came back as an HTML page named "watch".
        "facebook.com",
        "www.facebook.com",
        "m.facebook.com",
        "mbasic.facebook.com",
        "web.facebook.com",
        "fb.watch",
        "fb.me",
    )

    /**
     * The two sites whose pages only the extractor can read, so a failure there is worth one
     * button that actually changes the outcome: a newer extractor.
     */
    fun needsExtractorUpdate(url: String): Boolean {
        if (url.isBlank()) return false
        val host = runCatching { URI(url).host }.getOrNull().orEmpty().lowercase()
        return host.endsWith("tiktok.com") || host.endsWith("instagram.com") ||
            host == "instagr.am"
    }

    fun isVideoPage(url: String): Boolean {
        if (url.isBlank()) return false
        val host = runCatching { URI(url).host }.getOrNull().orEmpty().lowercase()
        if (host.isBlank()) return false
        return HOSTS.any { it == host }
    }
}

/**
 * A resolve that failed every way it was tried, kept with the evidence.
 */
class ResolveFailure(
    val url: String,
    extractor: String?,
    val attempts: List<Pair<String, Throwable?>>,
) : Exception(attempts.firstOrNull()?.second?.message, attempts.firstOrNull()?.second) {

    val primary: Throwable? get() = attempts.firstOrNull()?.second

    val detail: String by lazy { Diagnose.detail(url, extractor, attempts) }
}

/** True when the failure came from the network layer rather than from what the page contained. */
fun Throwable?.isNetwork(): Boolean {
    var current = this
    var depth = 0
    while (current != null && depth < 4) {
        if (current is java.io.IOException) return true
        current = current.cause
        depth++
    }
    return false
}

/**
 * What the person is told when the extractor cannot produce a file. The reason matters: a
 * site asking for a sign-in, a dead connection and a page with no video are three different
 * situations, and only one of them is worth retrying.
 */
object ResolveError {
    val BOT_CHECK: String get() = Strings.get(R.string.err_bot_check)
    val NETWORK: String get() = Strings.get(R.string.err_site_unreachable)
    val NO_VIDEO: String get() = Strings.get(R.string.err_no_video_on_page)
    val OTHER: String get() = Strings.get(R.string.err_cannot_from_page)
    /** Said when the link resolves to a page instead of a media file: no options, no guess. */
    val NOT_A_MEDIA: String get() = Strings.get(R.string.err_no_media_in_link)
    val DROPPED_ROWS: String get() = Strings.get(R.string.msg_options_dropped)
    /** The media URL answered with a refusal: these URLs are minutes old at most. */
    val EXPIRED: String get() = Strings.get(R.string.err_link_expired)
    val EXTRACTOR_CHANGED: String get() = Strings.get(R.string.err_page_changed)
    /**
     * A TikTok photo post is not a video: the page carries a gallery, not a playable file, and
     * no extractor turns it into one. Saying that is better than "unsupported URL".
     */
    val PHOTO_POST: String get() = Strings.get(R.string.err_tiktok_photos)
    val NO_EXTRACTOR: String get() = Strings.get(R.string.err_no_extractor)

    fun message(error: Throwable?): String {
        val text = (error?.message ?: error?.toString() ?: "").lowercase()
        // The Facebook login wall is already written as a sentence for the person; it used to
        // fall through to "مش عارف أنزّل من الصفحة دي" because nothing here recognised it.
        if (text.contains(Strings.get(R.string.msg_facebook_login))) return Facebook.LOGIN_WALL
        return when {
            text.contains("not a bot") ||
                text.contains("sign in to confirm") ||
                text.contains("cookies") -> BOT_CHECK

            error is UnknownHostException ||
                error is SocketTimeoutException ||
                error is ConnectException ||
                text.contains("timed out") ||
                text.contains("timeout") ||
                text.contains("unable to download") ||
                text.contains("name resolution") ||
                text.contains("network is unreachable") ||
                text.contains("connection reset") ||
                text.contains("ssl") -> NETWORK

            text.contains(Strings.get(R.string.err_no_audio_file)) -> NOT_A_MEDIA
            text.contains(Strings.get(R.string.msg_expired)) -> EXPIRED

            text.contains("مستخرج") ||
                text.contains("youtubedl") ||
                text.contains("youtube-dl") ||
                text.contains("initialisation") ||
                text.contains("initialization") -> NO_EXTRACTOR

            text.contains("unsupported url") ||
                text.contains("مفيش صيغة") ||
                text.contains("no video") ||
                text.contains("not a valid url") -> NO_VIDEO

            text.contains("unable to extract") ||
                text.contains("no video formats") -> EXTRACTOR_CHANGED

            else -> OTHER
        }
    }
}
