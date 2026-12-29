package com.mohamedsaad.eldeeb.settings

/** A remembered per-site rule: this host gets its own connection budget. */
data class SiteRule(
    val host: String,
    val connectionsPerFile: Int,
    val connectionsPerServer: Int,
)

/**
 * Everything the speed panel controls. Each field here is turned into a real aria2
 * option by [com.mohamedsaad.eldeeb.engine.Aria2Options]; nothing is stored for display only.
 */
data class SpeedSettings(
    val connectionsPerFile: Int = 16,
    val connectionsPerServer: Int = 16,
    val maxConcurrent: Int = 3,
    val globalCapEnabled: Boolean = false,
    val globalCapKbps: Int = 0,
    val perDownloadCapEnabled: Boolean = false,
    val perDownloadCapKbps: Int = 0,
    /** Lifts every cap and uses the full line, while on Wi-Fi. */
    val maxWifiMode: Boolean = true,
    val wifiOnly: Boolean = false,
    val saveToDownloadsFolder: Boolean = true,
    val siteRules: List<SiteRule> = emptyList(),
    /** "dark", "light" or "system". */
    val themeMode: String = "dark",
    /** BitTorrent: find peers through DHT, look for peers on the local network, seed after. */
    val torrentDht: Boolean = true,
    val torrentLpd: Boolean = false,
    val torrentSeed: Boolean = false,
    val torrentSeedRatio: Float = 1.0f,
    /** Browser ad blocking, with per-site exceptions kept as plain hosts. */
    val adBlockEnabled: Boolean = true,
    /**
     * Whether the in-app browser fetches pictures.
     *
     * Mo: «تقيل في فتح المواقع». Images are most of a page's weight and none of what he opened
     * the page for - the downloader reads links. Off by default, and the page still lays out;
     * he turns it on when he wants to see the page as the site drew it.
     */
    val browserImages: Boolean = false,
    val adBlockAllowedHosts: List<String> = emptyList(),
    /** Which search engine the address field uses when what he typed is not a URL. */
    val searchEngine: String = "google",
    /**
     * How many times aria2 tries a download before it gives up, and how long it waits between
     * tries. These were fixed at 30 / 10 in the options with no way to see or change them.
     */
    val maxTries: Int = 30,
    val retryWaitSeconds: Int = 10,
    /** Seconds to wait for a connection before the attempt counts as failed. */
    val connectTimeoutSeconds: Int = 30,
    /** BitTorrent peers per torrent: aria2's own default, kept as it was. */
    val torrentMaxPeers: Int = 55,
    /**
     * How many redirects the app's own HTTP engine follows before it refuses the link.
     *
     * aria2 has no such option - it follows redirects on its own - so this applies to the
     * rows the app fetches itself (the fallback engine and the browser's own downloads).
     */
    val maxRedirects: Int = 10,
) {
    fun ruleFor(host: String): SiteRule? = siteRules.firstOrNull {
        it.host.isNotBlank() && host.contains(it.host, ignoreCase = true)
    }

    fun effectiveConnectionsPerFile(host: String): Int =
        ruleFor(host)?.connectionsPerFile ?: connectionsPerFile

    fun effectiveConnectionsPerServer(host: String): Int =
        ruleFor(host)?.connectionsPerServer ?: connectionsPerServer

    companion object {
        /** What the slider allows. */
        const val MAX_CONNECTIONS_PER_FILE = 64

        /**
         * aria2's own hard ceiling for max-connection-per-server: 1.35.0 defines it as
         * NumberOptionHandler(PREF_MAX_CONNECTION_PER_SERVER, "1", 1, 16). An out-of-range
         * value is rejected by aria2 itself, so this number is not a preference.
         */
        const val MAX_CONNECTIONS_PER_SERVER = 16

        /** aria2 leaves --max-concurrent-downloads open (1 to no upper bound); the app stops here. */
        const val MAX_CONCURRENT_DOWNLOADS = 16

        /** --bt-max-peers has no upper bound either; 100 is where the app stops. */
        const val MAX_TORRENT_PEERS = 100

        /**
         * Above this, extra "connections" only split the file into more pieces on a
         * single-server download; aria2 will not open more than 16 sockets to one server.
         */
        const val USEFUL_CONNECTIONS_PER_FILE = 16
    }
}
