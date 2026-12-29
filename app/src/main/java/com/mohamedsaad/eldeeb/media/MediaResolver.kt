package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import android.content.Context
import com.mohamedsaad.eldeeb.net.Session
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

data class MediaResult(
    val title: String,
    val durationSeconds: Int,
    val choices: List<MediaChoice>,
    /** Said plainly when the site has no single file that already carries sound and picture. */
    val note: String? = null,
)

/**
 * yt-dlp through youtubedl-android. It answers one question for us: what can this page give,
 * at which sizes, and which of those can be produced without ffmpeg. The download itself is
 * still aria2 - we hand it the direct media URL the site gave yt-dlp, so the queue, the
 * speed, pause and the notification all work exactly as they do for any other file.
 */
class MediaResolver(private val context: Context) {

    @Volatile
    private var started = false

    private val initLock = Any()

    @Volatile
    private var lastRepaired = false

    fun init(): Result<String> = synchronized(initLock) {
        runCatching {
            if (!started) {
                lastRepaired = Extractor.repair(context)
                YoutubeDL.getInstance().init(context)
                started = true
            }
            val version = YoutubeDL.getInstance().version(context).orEmpty()
            val state = Extractor.state(context, version, lastRepaired)
            check(state.ready) { Strings.get(R.string.err_extractor_not_ready, state.problem ?: Strings.get(R.string.err_reason_unknown)) }
            version
        }.onFailure { Diagnose.note(context, "extractor-init", it) }
    }

    fun state(): Extractor.State = Extractor.state(context, version(), lastRepaired)

    fun label(): String = state().label

    fun version(): String? = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull()

    /** Pulls a fresh yt-dlp, which is how the app keeps working when a site changes. */
    fun update(): Result<String> = runCatching {
        init().getOrThrow()
        YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE).toString()
    }

    fun resolve(url: String): Result<MediaResult> {
        // A share link (fb.watch, /share/) is a redirect, not a page: the extractor answers
        // "no video" for it. The real address is one hop away.
        //
        // Guarded, because a broken redirect used to throw out of here and out of resolve()
        // entirely, and the caller's coroutine took the app down with it.
        val target = runCatching { Facebook.unwrapShareLink(url) }.getOrNull()
        var unwrappedError: Throwable? = null
        if (target != null && target != url) {
            val unwrapped = resolve(target)
            if (unwrapped.isSuccess) return unwrapped
            // Kept: the page the link actually points at is the one that knows why it failed
            // (a login wall, a dead video). The short link only ever says "unsupported URL".
            unwrappedError = unwrapped.exceptionOrNull()
        }
        // Instagram hands a plain client one real picture and nothing else (see Instagram.kt),
        // so it is read from its own page before the extractor is asked for a video it cannot
        // produce from a post.
        if (Instagram.isInstagram(url)) {
            val insta = attempt(url, "instagram") { resolveInstagram(url) }
            if (insta.isSuccess) return insta
        }
        val tikTok = TikTok.isTikTok(url)
        val first = attempt(url, if (tikTok) "page" else "extractor") {
            if (tikTok) resolveTikTok(url) else resolveEngine(url)
        }
        if (first.isSuccess) return first

        val firstError = first.exceptionOrNull()
        var retry: Result<MediaResult>? = null
        if (firstError.isNetwork()) {
            runCatching { Thread.sleep(400) }
            retry = attempt(url, "retry") {
                if (tikTok) resolveTikTok(url) else resolveEngine(url)
            }
            if (retry.isSuccess) return retry
        }

        val fallback = if (tikTok) {
            attempt(url, "extractor-fallback") { resolveEngine(url) }
        } else {
            null
        }
        if (fallback != null && fallback.isSuccess) return fallback

        // Facebook answers a login wall with "no video formats", which reads like a broken
        // link. Say what actually happened. The unwrapped page's error is read first: on a
        // share link the original URL always fails with "Unsupported URL", which would label
        // every share-link failure a login wall.
        val raw = (unwrappedError?.message ?: firstError?.message).orEmpty()
        if (Facebook.isFacebook(url) &&
            (raw.contains("No video formats", ignoreCase = true) ||
                raw.contains("login", ignoreCase = true) ||
                raw.contains("Unsupported URL", ignoreCase = true))
        ) {
            return Result.failure(IllegalStateException(Facebook.LOGIN_WALL))
        }

        val attempts = listOfNotNull(
            unwrappedError?.let { "share-link" to it },
            "first" to firstError,
            retry?.let { "retry" to it.exceptionOrNull() },
            fallback?.let { "fallback" to it.exceptionOrNull() },
        )
        return Result.failure(ResolveFailure(url, version(), attempts))
    }

    private fun attempt(
        url: String,
        label: String,
        block: () -> MediaResult,
    ): Result<MediaResult> {
        val result = runCatching(block)
        result.exceptionOrNull()?.let { Diagnose.note(context, label + " " + url, it) }
        return result
    }

    private fun resolveEngine(url: String): MediaResult {
        init().getOrThrow()
        // The extractor goes out as the page, not as yt-dlp: same user agent, same cookies.
        val jar = File(context.cacheDir, "eldeeb-cookies.txt")
        val hasJar = Session.cookieJarFor(listOf(url, Session.pageUrl()), jar)
        try {
            val request = YoutubeDLRequest(url)
                .addOption("--no-playlist")
                .addOption("--no-warnings")
                .addOption("--user-agent", Session.userAgent())
            if (hasJar) request.addOption("--cookies", jar.absolutePath)
            val info = YoutubeDL.getInstance().getInfo(request)
            val raws = info.formats.orEmpty().map { f ->
                RawFormat(
                    formatId = f.formatId.orEmpty(),
                    ext = f.ext.orEmpty(),
                    vcodec = f.vcodec ?: "unknown",
                    acodec = f.acodec ?: "unknown",
                    height = f.height,
                    abr = f.abr,
                    sizeBytes = if (f.fileSize > 0L) f.fileSize else f.fileSizeApproximate,
                    // A number the site estimated is not a number this app measured.
                    sizeApprox = f.fileSize <= 0L && f.fileSizeApproximate > 0L,
                    url = f.url,
                    manifestUrl = f.manifestUrl,
                    headers = f.httpHeaders ?: emptyMap(),
                    note = f.formatNote,
                )
            }
            val choices = MediaPicker.choose(raws)
            check(choices.isNotEmpty()) { Strings.get(R.string.err_no_format) }
            return MediaResult(
                title = info.title ?: url,
                durationSeconds = info.duration,
                choices = choices,
                note = MediaPicker.noteFor(raws),
            )
        } finally {
            // The jar is a secret sitting in the cache: it does not outlive the request.
            if (hasJar) jar.delete()
        }
    }

    /**
     * TikTok's own fields, each one asked what it really is before it becomes an option.
     *
     * The site hands out page URLs in the same fields it uses for media, and a page offered as
     * "الصوت" is how a 389 KB index.html reached a phone looking like a finished download. A
     * candidate that answers with a page, or refuses, is dropped; if nothing survives there is
     * no sheet, only an Arabic sentence saying the link could not be read.
     */
    /**
     * A TikTok photo post: every image in the post as one download, and the sound that plays
     * over them when the post has one. The images are signed CDN links, so they are handed
     * straight to the queue with the same headers the page was read with.
     */
    private fun photoResult(photo: TikTok.Photo): MediaResult {
        val headers = LinkedHashMap<String, String>()
        headers["Referer"] = "https://www.tiktok.com/"
        headers["User-Agent"] = TikTok.MOBILE_UA
        val choices = ArrayList<MediaChoice>()
        choices += MediaChoice(
            kind = MediaChoice.Kind.IMAGE,
            formatId = "tt-photos",
            ext = "jpg",
            label = Strings.get(R.string.media_all_photos, photo.images.size),
            sizeBytes = -1L,
            url = photo.images.first(),
            headers = headers,
            enabled = true,
            reason = null,
            gallery = photo.images,
        )
        photo.audioUrl?.let { audio ->
            choices += MediaChoice(
                kind = MediaChoice.Kind.AUDIO,
                formatId = "tt-photos-audio",
                ext = "m4a",
                label = Strings.get(R.string.media_audio_over_photos),
                sizeBytes = -1L,
                url = audio,
                headers = headers,
                enabled = true,
                reason = null,
            )
        }
        return MediaResult(
            title = photo.title ?: Strings.get(R.string.media_tiktok_post),
            durationSeconds = 0,
            choices = choices,
            note = Strings.get(R.string.media_photo_post_note, photo.images.size),
        )
    }

    /**
     * An Instagram post or reel: the one picture the public page carries, and the caption.
     *
     * The sheet says what it is in the row's own label and in the note under it, because a post
     * with six photos will produce one of them and the person has to know that before tapping.
     */
    private fun resolveInstagram(url: String): MediaResult {
        val post = Instagram.fetch(url) ?: error(ResolveError.NOT_A_MEDIA)
        val headers = LinkedHashMap<String, String>()
        headers["Referer"] = "https://www.instagram.com/"
        headers["User-Agent"] = Instagram.CRAWLER_UA
        val choices = listOf(
            MediaChoice(
                kind = MediaChoice.Kind.IMAGE,
                formatId = "ig-cover",
                ext = "jpg",
                label = Strings.get(R.string.media_ig_cover),
                sizeBytes = -1L,
                url = post.imageUrl,
                headers = headers,
                enabled = true,
                reason = null,
            ),
        )
        return MediaResult(
            title = post.title ?: Strings.get(R.string.media_ig_post),
            durationSeconds = 0,
            choices = choices,
            note = Strings.get(R.string.media_ig_note),
        )
    }

    private fun resolveTikTok(url: String): MediaResult {
        // A photo post carries a gallery, not a playable file: it is read from the page before
        // anything asks the extractor, because no extractor turns a gallery into a video.
        val html = TikTok.photoPage(url) ?: error(ResolveError.NOT_A_MEDIA)
        // The video is asked for first. A video post also carries a cover image, and the cover
        // is served under the same photomode template as a gallery, so taking "there is an
        // image here" as the answer is what handed Mo a picture when he pasted a video.
        if (TikTok.parse(html) == null) {
            TikTok.parsePhoto(html)?.let { return photoResult(it) }
        }

        val fetched = TikTok.fetch(url) ?: run {
            error(if (TikTok.looksLikePhotoPost(html)) ResolveError.PHOTO_POST else ResolveError.NOT_A_MEDIA)
        }
        val (page, jar) = fetched
        val headers = LinkedHashMap<String, String>()
        if (jar.isNotBlank()) headers["Cookie"] = jar
        headers["Referer"] = "https://www.tiktok.com/"
        headers["User-Agent"] = TikTok.MOBILE_UA

        var droppedPage = 0
        var droppedStatus = 0
        val choices = ArrayList<MediaChoice>()

        page.audioUrl?.let { audio ->
            val probe = TikTok.probe(audio, jar)
            when {
                probe == null -> droppedStatus++
                probe.isMedia -> {
                    val ext = probe.container ?: "m4a"
                    choices += MediaChoice(
                        kind = MediaChoice.Kind.AUDIO,
                        formatId = "tt-audio",
                        // The bytes name the file, not the header: an ID3 tag is an mp3 whatever
                        // the CDN calls it.
                        ext = ext,
                        label = Strings.get(R.string.media_audio_as_is, ext),
                        sizeBytes = probe.sizeBytes,
                        url = audio,
                        headers = headers,
                        enabled = true,
                        reason = null,
                    )
                    // Only offer the conversion when the file is not already an mp3: a second
                    // row that re-encodes an mp3 would lose quality for nothing.
                    if (ext != "mp3") {
                        choices += MediaChoice(
                            kind = MediaChoice.Kind.AUDIO,
                            formatId = "tt-audio-mp3",
                            ext = "mp3",
                            label = Strings.get(R.string.media_mp3_128),
                            sizeBytes = -1L,
                            url = audio,
                            headers = headers,
                            enabled = true,
                            reason = null,
                            mp3 = true,
                        )
                    }
                }
                probe.isPage -> droppedPage++
                else -> droppedStatus++
            }
        }

        val videoProbe = TikTok.probe(page.videoUrl, jar)
        when {
            videoProbe == null -> droppedStatus++
            videoProbe.isMedia -> choices += MediaChoice(
                kind = MediaChoice.Kind.VIDEO,
                formatId = "tt-video",
                ext = "mp4",
                label = Strings.get(R.string.media_video_mp4),
                sizeBytes = videoProbe.sizeBytes,
                url = page.videoUrl,
                headers = headers,
                enabled = true,
                reason = null,
            )
            videoProbe.isPage -> droppedPage++
            else -> droppedStatus++
        }

        if (choices.isEmpty()) {
            error(if (droppedPage > 0) ResolveError.NOT_A_MEDIA else ResolveError.EXPIRED)
        }
        return MediaResult(
            title = page.title ?: Strings.get(R.string.media_tiktok_video),
            durationSeconds = 0,
            choices = choices,
            note = if (droppedPage + droppedStatus > 0) ResolveError.DROPPED_ROWS else null,
        )
    }
}
