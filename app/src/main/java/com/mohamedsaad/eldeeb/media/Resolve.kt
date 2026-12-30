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
        // Facebook: not extracted any more, but still listed so a shared link is recognised
        // and told it needs an account, instead of being queued and saved as an HTML page
        // named "watch".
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
        // Instagram used to be here. It is not extracted at all now, so there is nothing an
        // updated extractor could do for it.
        return host.endsWith("tiktok.com")
    }

    /**
     * The two sites that only serve their media to a signed-in browser.
     *
     * Facebook answers anything that is not a real browser with the same JavaScript shell: four
     * real video ids, no `og:video`, no `playable_url`, nothing to extract. Instagram gives a
     * plain client one picture and a login wall behind it. That is their choice, not a bug of
     * ours, so these links are recognised and told the truth instead of being fetched, guessed
     * at, or worked around with somebody's account.
     */
    fun needsAccount(url: String): Boolean {
        val host = hostOf(url) ?: return false
        return host == "facebook.com" || host.endsWith(".facebook.com") ||
            host == "fb.watch" || host.endsWith(".fb.watch") ||
            host == "fb.me" || host.endsWith(".fb.me") ||
            host == "instagram.com" || host.endsWith(".instagram.com") ||
            host == "instagr.am" || host.endsWith(".instagr.am")
    }

    /** The sentence for a link that needs an account, or null for anything else. */
    fun accountMessage(url: String): String? {
        if (!needsAccount(url)) return null
        val host = hostOf(url).orEmpty()
        return if (host.contains("facebook") || host == "fb.watch" || host == "fb.me") {
            Strings.get(R.string.err_facebook_needs_account)
        } else {
            Strings.get(R.string.err_instagram_needs_account)
        }
    }

    private fun hostOf(url: String): String? =
        if (url.isBlank()) null
        else runCatching { URI(url).host }.getOrNull().orEmpty().lowercase().ifBlank { null }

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
