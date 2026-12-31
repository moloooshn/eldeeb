package com.mohamedsaad.eldeeb.engine

import com.mohamedsaad.eldeeb.settings.SpeedSettings

/**
 * Maps [SpeedSettings] onto aria2 options. Every option here is one aria2 honours.
 *
 * Honest ceiling: aria2 never opens more than 16 connections to a single server
 * (max-connection-per-server, max 16). `split` above that still divides the file into
 * more pieces, which only helps with mirrors or many torrent peers.
 */
object Aria2Options {

    const val MIN_SPLIT_SIZE = "1M"

    fun globalOptions(settings: SpeedSettings, unlimited: Boolean): Map<String, String> {
        val perFile = if (unlimited) SpeedSettings.MAX_CONNECTIONS_PER_FILE else settings.connectionsPerFile
        val perServer = if (unlimited) SpeedSettings.MAX_CONNECTIONS_PER_SERVER else settings.connectionsPerServer
        val overall = if (!unlimited && settings.globalCapEnabled && settings.globalCapKbps > 0) {
            kbps(settings.globalCapKbps)
        } else {
            "0"
        }
        return mapOf(
            "max-concurrent-downloads" to settings.maxConcurrent
                .coerceIn(1, SpeedSettings.MAX_CONCURRENT_DOWNLOADS).toString(),
            "split" to perFile.coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_FILE).toString(),
            "max-connection-per-server" to perServer.coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_SERVER).toString(),
            "min-split-size" to MIN_SPLIT_SIZE,
            "max-overall-download-limit" to overall,
            "continue" to "true",
            "file-allocation" to "none",
            // A dropped connection used to end the download: aria2's defaults are five tries
            // with no wait between them, which gives up before the phone is back online. The
            // numbers live in the settings now, with these same values as their defaults.
            "max-tries" to settings.maxTries.coerceIn(0, 100).toString(),
            "retry-wait" to settings.retryWaitSeconds.coerceIn(0, 120).toString(),
            "timeout" to settings.connectTimeoutSeconds.coerceIn(5, 120).toString(),
            "connect-timeout" to settings.connectTimeoutSeconds.coerceIn(5, 120).toString(),
            // Peers per torrent, kept apart from the HTTP parts: a torrent with more peers is
            // not the same thing as a file split into more pieces.
            "bt-max-peers" to settings.torrentMaxPeers.coerceIn(1, SpeedSettings.MAX_TORRENT_PEERS).toString(),
        )
    }

    fun perDownloadOptions(
        settings: SpeedSettings,
        unlimited: Boolean,
        host: String,
        userAgent: String? = null,
        dir: String? = null,
        out: String? = null,
    ): Map<String, String> {
        val perFile = if (unlimited) SpeedSettings.MAX_CONNECTIONS_PER_FILE else settings.effectiveConnectionsPerFile(host)
        val perServer = if (unlimited) SpeedSettings.MAX_CONNECTIONS_PER_SERVER else settings.effectiveConnectionsPerServer(host)
        val perDownload = if (!unlimited && settings.perDownloadCapEnabled && settings.perDownloadCapKbps > 0) {
            kbps(settings.perDownloadCapKbps)
        } else {
            "0"
        }
        val base = mutableMapOf(
            "split" to perFile.coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_FILE).toString(),
            "max-connection-per-server" to perServer.coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_SERVER).toString(),
            "min-split-size" to MIN_SPLIT_SIZE,
            "max-download-limit" to perDownload,
            "continue" to "true",
            "auto-file-renaming" to "true",
            "file-allocation" to "none",
        )
        // aria2 otherwise introduces itself as "aria2/1.35.0" and some servers refuse that.
        if (!userAgent.isNullOrBlank()) base["user-agent"] = userAgent
        // A retry has to land on the file that is already half on disk. Without these two,
        // aria2 derives a name from the link, finds nothing to continue and starts over (or
        // quietly makes a second file), which is why «أعد التحميل» looked dead.
        if (!dir.isNullOrBlank()) base["dir"] = dir
        if (!out.isNullOrBlank()) {
            base["out"] = out
            base["auto-file-renaming"] = "false"
        }
        return base
    }

    /** aria2 speed values take a suffix: K, M, G. */
    fun kbps(value: Int): String = "${value.coerceAtLeast(0)}K"

    /**
     * True when the slider promises more than a single-server download can use, so the
     * UI can say so once instead of quietly doing nothing.
     */
    fun exceedsSingleServerCeiling(settings: SpeedSettings, unlimited: Boolean, host: String): Boolean {
        val perFile = if (unlimited) SpeedSettings.MAX_CONNECTIONS_PER_FILE else settings.effectiveConnectionsPerFile(host)
        return perFile > SpeedSettings.USEFUL_CONNECTIONS_PER_FILE
    }
}
