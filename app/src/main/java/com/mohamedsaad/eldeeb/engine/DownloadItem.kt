package com.mohamedsaad.eldeeb.engine

import com.mohamedsaad.eldeeb.PlainError
import org.json.JSONObject
import java.io.File

/** One download as aria2 reports it. */
data class DownloadItem(
    val gid: String,
    val name: String,
    val totalBytes: Long,
    val doneBytes: Long,
    val speedBps: Long,
    val status: Status,
    val connections: Int,
    val sources: Int,
    val dir: String,
    val error: String?,
    /**
     * aria2's own message, untranslated, kept for the details sheet and for telling one
     * failure from another. The card never shows it; the sheet shows it as a technical line.
     */
    val errorRaw: String? = null,
    val isTorrent: Boolean,
    val isSingleServer: Boolean,
    /** Peers known to be seeding, when aria2 has reported them. */
    val seeders: Int,
    /** A file a web page produced in memory. It has no aria2 gid and cannot be paused. */
    val isBlob: Boolean = false,
    /** An HLS stream the app assembles itself: a playlist, not a file, so not an aria2 gid. */
    val isHls: Boolean = false,
    /**
     * Something the row has to say that is not a failure: the file came down as a transport
     * stream and stayed one, because the rewrapping did not finish. A note, not an error -
     * "failed with" on a finished download would be a lie.
     */
    val note: String? = null,
) {
    enum class Status { ACTIVE, WAITING, PAUSED, COMPLETE, ERROR, REMOVED, VERIFYING, SEEDING }

    val progress: Float
        get() = if (totalBytes > 0L) (doneBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val etaSeconds: Long
        get() = if (speedBps > 0L && totalBytes > doneBytes) (totalBytes - doneBytes) / speedBps else -1L

    val isRunning: Boolean
        get() = status == Status.ACTIVE || status == Status.WAITING ||
            status == Status.VERIFYING || status == Status.SEEDING

    companion object {
        val KEYS = listOf(
            "gid", "status", "totalLength", "completedLength", "downloadSpeed",
            "connections", "files", "dir", "errorCode", "errorMessage", "bittorrent",
            "verifiedLength", "verifyIntegrityPending", "seeder",
        )

        fun from(json: JSONObject): DownloadItem {
            val files = json.optJSONArray("files")
            var path = ""
            var uriCount = 0
            if (files != null && files.length() > 0) {
                val file = files.optJSONObject(0)
                path = file?.optString("path").orEmpty()
                val uris = file?.optJSONArray("uris")
                uriCount = uris?.length() ?: 0
            }
            val name = if (path.isNotBlank()) File(path).name else json.optString("gid")
            // aria2 calls a torrent "active" while it verifies pieces and while it seeds.
            // Without these three fields both look exactly like a download in progress.
            val torrentInfo = json.optJSONObject("bittorrent")
            val isTorrent = torrentInfo != null
            val seeders = torrentInfo?.optString("numSeeders", "0")?.toIntOrNull() ?: 0
            val totalLength = json.optString("totalLength", "0").toLongOrNull() ?: 0L
            val completedLength = json.optString("completedLength", "0").toLongOrNull() ?: 0L
            val speed = json.optString("downloadSpeed", "0").toLongOrNull() ?: 0L
            val seeding = json.optString("seeder", "false") == "true"
            val verifyPending = json.optString("verifyIntegrityPending", "false") == "true"
            val errorCode = json.optString("errorCode", "0")
            val errorMessage = json.optString("errorMessage").takeIf { it.isNotBlank() }
            val status = when (json.optString("status")) {
                "active" -> when {
                    isTorrent && (verifyPending ||
                        (!seeding && totalLength > 0 && completedLength >= totalLength && speed == 0L)) ->
                        Status.VERIFYING
                    isTorrent && seeding -> Status.SEEDING
                    else -> Status.ACTIVE
                }
                "waiting" -> Status.WAITING
                "paused" -> Status.PAUSED
                "complete" -> Status.COMPLETE
                "error" -> Status.ERROR
                else -> Status.REMOVED
            }
            return DownloadItem(
                gid = json.optString("gid"),
                name = name,
                totalBytes = totalLength,
                doneBytes = completedLength,
                speedBps = speed,
                status = status,
                connections = json.optString("connections", "0").toIntOrNull() ?: 0,
                sources = uriCount,
                dir = json.optString("dir"),
                // aria2 reports in English and in numbers. The row carries the Arabic
                // sentence for it, so no error code ever reaches the card or the details sheet.
                error = when {
                    errorMessage != null -> PlainError.forAria2(
                        errorCode.toIntOrNull() ?: 0,
                        errorMessage,
                    )
                    errorCode != "0" && errorCode.isNotBlank() ->
                        PlainError.forAria2(errorCode.toIntOrNull() ?: 0)
                    else -> null
                },
                errorRaw = when {
                    errorMessage != null && errorCode != "0" && errorCode.isNotBlank() ->
                        "aria2 " + errorCode + ": " + errorMessage
                    errorMessage != null -> errorMessage
                    errorCode != "0" && errorCode.isNotBlank() -> "aria2 error " + errorCode
                    else -> null
                },
                isTorrent = isTorrent,
                isSingleServer = !isTorrent && uriCount <= 1,
                seeders = seeders,
            )
        }
    }
}
