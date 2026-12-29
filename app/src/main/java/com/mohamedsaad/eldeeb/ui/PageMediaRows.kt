package com.mohamedsaad.eldeeb.ui

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import java.net.URI

/**
 * The rows of the page media sheet, before and after their sizes are known.
 *
 * A page can ask for the same playlist more than once - once per player, once per retry, once
 * per quality switch - and each request is a new URL that looks like the old one. The sheet is a
 * list of things to download, so the same thing appears once, with a count saying how many
 * requests it stood for.
 */
data class MediaRow(
    val url: String,
    val kind: String,
    val isStream: Boolean,
    val title: String,
    val poster: String?,
    val sizeBytes: Long,
    val duplicates: Int,
)

/** One line as it is drawn: either still being measured, or a real choice. */
data class SheetRow(
    val url: String,
    val title: String,
    val kind: String,
    val isStream: Boolean,
    val poster: String?,
    val sizeBytes: Long,
    val estimated: Boolean,
    val quality: String?,
    val bitrateBps: Long,
    val live: Boolean,
    val duplicates: Int,
    val pending: Boolean,
    /** Seconds the playlist says it holds; 0 when it did not say. */
    val durationSeconds: Int = 0,
    /** `1920x1080` when the playlist or the name said it. */
    val resolution: String? = null,
    /** How many pieces the playlist declared, so the download can check it got them all. */
    val segmentCount: Int = 0,
    /** False for a row that cannot become a file: a live window, or a playlist with no end. */
    val enabled: Boolean = true,
    val reason: String? = null,
)

/**
 * Collapses the media a page asked for into one row per thing. Files are compared by their whole
 * URL; a playlist is compared by host and path, because its query is a per-request token and the
 * same playlist comes back with a different one every time.
 */
fun dedupeMedia(media: List<CaughtMedia>): List<MediaRow> {
    val order = ArrayList<String>()
    val byKey = LinkedHashMap<String, MediaRow>()
    for (item in media) {
        val key = dedupeKey(item.url)
        val seen = byKey[key]
        if (seen == null) {
            order += key
            byKey[key] = MediaRow(
                url = item.url,
                kind = item.kind,
                isStream = item.isStream,
                title = item.name,
                poster = item.poster,
                sizeBytes = item.sizeBytes,
                duplicates = 1,
            )
        } else {
            byKey[key] = seen.copy(
                sizeBytes = if (seen.sizeBytes > 0L) seen.sizeBytes else item.sizeBytes,
                duplicates = seen.duplicates + 1,
            )
        }
    }
    return order.mapNotNull { byKey[it] }
}

/** A playlist loses its query (a token, not an identity); everything else keeps the full URL. */
fun dedupeKey(url: String): String {
    val parsed = runCatching { URI(url) }.getOrNull() ?: return url
    val path = (parsed.path ?: "").lowercase()
    val playlist = path.endsWith(".m3u8") || path.endsWith(".mpd")
    if (!playlist) return url
    val host = parsed.host ?: ""
    return host + (parsed.path ?: "")
}

/** A row that has not been measured yet, drawn with a spinner instead of a wrong number. */
fun pendingRow(row: MediaRow): SheetRow = SheetRow(
    url = row.url,
    title = row.title,
    kind = row.kind,
    isStream = row.isStream,
    poster = row.poster,
    sizeBytes = row.sizeBytes,
    estimated = false,
    quality = null,
    bitrateBps = 0L,
    live = false,
    duplicates = row.duplicates,
    pending = row.isStream || row.sizeBytes <= 0L,
)

/** A plain file whose size the server only told us after a second look. */
fun measuredFileRow(row: MediaRow, sizeBytes: Long): SheetRow = pendingRow(row).copy(
    sizeBytes = sizeBytes,
    pending = false,
)

/** "3.2" out of 3_200_000 bits per second, for the line under a variant's name. */
fun megabits(bitsPerSecond: Long): String {
    if (bitsPerSecond <= 0L) return ""
    val tenths = bitsPerSecond * 10 / 1_000_000
    return (tenths / 10).toString() + "." + (tenths % 10).toString()
}

/**
 * Which slice of a page's media is on screen.
 *
 * A page that plays a film also carries its poster, its trailer, its soundtrack and a pile of
 * thumbnails. Asking for the sound alone meant scrolling past all of that, so the sheet takes a
 * kind and shows only it - the same one-shape pill the download list already uses.
 */
enum class MediaFamily(@androidx.annotation.StringRes val labelRes: Int) {
    All(R.string.media_family_all),
    Video(R.string.media_family_video),
    Audio(R.string.media_family_audio),
    Image(R.string.media_family_image);

    /** Read when it is drawn: an enum keeps its value, a language does not. */
    val label: String get() = Strings.get(labelRes)

    fun accepts(kind: String): Boolean = when (this) {
        All -> true
        else -> familyOf(kind) == this
    }
}

/**
 * The family a row's extension belongs to, or null for a kind the app has no opinion about.
 * A row with no opinion is only shown under «الكل», never hidden behind a filter it cannot
 * belong to.
 */
fun familyOf(kind: String): MediaFamily? {
    val clean = kind.trim().lowercase().substringAfterLast('.')
    return when (clean) {
        "mp4", "mkv", "webm", "mov", "ts", "m3u8", "mpd", "avi", "flv", "3gp", "m4v", "mpg",
        "mpeg", "wmv" -> MediaFamily.Video
        "mp3", "m4a", "aac", "opus", "ogg", "wav", "flac", "m4b", "amr", "wma" -> MediaFamily.Audio
        "jpg", "jpeg", "png", "webp", "gif", "avif", "bmp", "heic", "heif", "tiff" -> MediaFamily.Image
        else -> null
    }
}

/** Hosts that serve adverts and nothing else: their media is never the thing he asked for. */
private val AD_HOSTS = listOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google",
    "adsystem.com", "adnxs.com", "taboola.com", "outbrain.com", "popads.net", "popcash.net",
    "propellerads.com", "propellerpops.com", "juicyads.com", "exoclick.com", "exosrv.com",
    "trafficjunky.net", "hilltopads.net", "mgid.com", "revcontent.com", "zergnet.com",
    "adsterra.com", "clickadu.com", "onclckds.com", "adcash.com", "adnium.com", "tsyndicate.com",
    "bet365.com", "1xbet.com", "melbet.com", "mostbet.com", "1win.com", "betway.com",
    "vavadacasino.com", "casino.com", "spinbetter.com", "22bet.com", "parimatch.com",
)

/** Words that only ever appear on a betting or casino advert. */
private val AD_WORDS = listOf(
    "1xbet", "xbet", "bet365", "melbet", "mostbet", "1win", "vavada", "casino", "jackpot",
    "slotmachine", "freespins", "bonuscode", "betting", "bookmaker", "sportsbet",
)

/** Words that mean a clip is a trailer or a preview rather than the film. */
private val PREVIEW_WORDS = listOf("trailer", "preview", "teaser", "preroll", "promo", "sample", "advert")

/** True for a URL that is an advert: an ad network's host, or a betting/casino asset. */
fun looksLikeAd(url: String, name: String): Boolean {
    val haystack = (url + " " + name).lowercase()
    if (AD_HOSTS.any { haystack.contains(it) }) return true
    return AD_WORDS.any { word ->
        // Whole tokens only: "1xbet_city.mp4" matches, "better.mp4" must not.
        Regex("(^|[^a-z0-9])" + Regex.escape(word) + "([^a-z0-9]|$)").containsMatchIn(haystack)
    }
}

/** `1920x1080` -> (1920, 1080); anything else -> null. */
fun resolutionOf(resolution: String?): Pair<Int, Int>? {
    val text = resolution?.trim()?.lowercase() ?: return null
    val width = text.substringBefore('x').toIntOrNull() ?: return null
    val height = text.substringAfter('x', "").toIntOrNull() ?: return null
    if (width <= 0 || height <= 0) return null
    return width to height
}

/**
 * Why a row is probably not the film he wants, or null when there is no reason to doubt it.
 *
 * A vertical clip of half a minute next to an hour long landscape one is a preview or an advert
 * inside the player, not the feature. The row is labelled rather than hidden, because a page
 * that really does serve a short clip should still be downloadable.
 */
fun previewReason(row: SheetRow, all: List<SheetRow>): String? {
    val named = PREVIEW_WORDS.any { word -> (row.url + " " + row.title).lowercase().contains(word) }
    val dims = resolutionOf(row.resolution)
    val portrait = dims != null && dims.second > dims.first
    val short = row.durationSeconds in 1..59
    if (!named && !(portrait && short)) return null
    val longer = all.any { other ->
        other.url != row.url && (
            other.durationSeconds >= 60 ||
                resolutionOf(other.resolution)?.let { it.first > it.second } == true
            )
    }
    return when {
        named && longer -> Strings.get(R.string.media_named_preview)
        named -> Strings.get(R.string.media_named_preview)
        longer -> Strings.get(R.string.media_short_preview)
        else -> null
    }
}

/** One thing the sheet is about to download, with the numbers it showed for it. */
data class MediaPick(
    val url: String,
    val durationSeconds: Int,
    val segments: Int,
)

/**
 * One row per URL: two playlists can resolve to the same variant, and ticking one then looked
 * like it ticked two and started the same download twice.
 */
fun uniqueRows(rows: List<SheetRow>): List<SheetRow> {
    val seen = LinkedHashMap<String, SheetRow>()
    for (row in rows) {
        val existing = seen[row.url]
        seen[row.url] = if (existing == null) row else existing.copy(
            duplicates = maxOf(existing.duplicates, row.duplicates),
        )
    }
    return seen.values.toList()
}
