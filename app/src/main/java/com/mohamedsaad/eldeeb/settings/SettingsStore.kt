package com.mohamedsaad.eldeeb.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("eldeeb_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<SpeedSettings> = _settings.asStateFlow()

    fun save(next: SpeedSettings) {
        persist(next)
        _settings.value = next
    }

    fun update(block: (SpeedSettings) -> SpeedSettings) = save(block(_settings.value))

    private fun load(): SpeedSettings {
        val d = SpeedSettings()
        return SpeedSettings(
            connectionsPerFile = prefs.getInt("connectionsPerFile", d.connectionsPerFile)
                .coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_FILE),
            connectionsPerServer = prefs.getInt("connectionsPerServer", d.connectionsPerServer)
                .coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_SERVER),
            maxConcurrent = prefs.getInt("maxConcurrent", d.maxConcurrent)
                .coerceIn(1, SpeedSettings.MAX_CONCURRENT_DOWNLOADS),
            globalCapEnabled = prefs.getBoolean("globalCapEnabled", d.globalCapEnabled),
            globalCapKbps = prefs.getInt("globalCapKbps", d.globalCapKbps),
            perDownloadCapEnabled = prefs.getBoolean("perDownloadCapEnabled", d.perDownloadCapEnabled),
            perDownloadCapKbps = prefs.getInt("perDownloadCapKbps", d.perDownloadCapKbps),
            maxWifiMode = prefs.getBoolean("maxWifiMode", d.maxWifiMode),
            wifiOnly = prefs.getBoolean("wifiOnly", d.wifiOnly),
            saveToDownloadsFolder = prefs.getBoolean("saveToDownloadsFolder", d.saveToDownloadsFolder),
            siteRules = readSiteRules(),
            themeMode = prefs.getString("themeMode", d.themeMode) ?: d.themeMode,
            torrentDht = prefs.getBoolean("torrentDht", d.torrentDht),
            torrentLpd = prefs.getBoolean("torrentLpd", d.torrentLpd),
            torrentSeed = prefs.getBoolean("torrentSeed", d.torrentSeed),
            torrentSeedRatio = prefs.getFloat("torrentSeedRatio", d.torrentSeedRatio),
            adBlockEnabled = prefs.getBoolean("adBlockEnabled", d.adBlockEnabled),
            browserImages = prefs.getBoolean("browserImages", d.browserImages),
            adBlockAllowedHosts = (prefs.getString("adBlockAllowedHosts", "") ?: "")
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() },
            searchEngine = prefs.getString("searchEngine", d.searchEngine) ?: d.searchEngine,
            maxTries = prefs.getInt("maxTries", d.maxTries).coerceIn(0, 100),
            retryWaitSeconds = prefs.getInt("retryWaitSeconds", d.retryWaitSeconds).coerceIn(0, 120),
            connectTimeoutSeconds = prefs.getInt("connectTimeoutSeconds", d.connectTimeoutSeconds)
                .coerceIn(5, 120),
            torrentMaxPeers = prefs.getInt("torrentMaxPeers", d.torrentMaxPeers)
                .coerceIn(1, SpeedSettings.MAX_TORRENT_PEERS),
            maxRedirects = prefs.getInt("maxRedirects", d.maxRedirects).coerceIn(0, 30),
        )
    }

    private fun persist(s: SpeedSettings) {
        prefs.edit()
            .putInt("connectionsPerFile", s.connectionsPerFile)
            .putInt("connectionsPerServer", s.connectionsPerServer)
            .putInt("maxConcurrent", s.maxConcurrent)
            .putBoolean("globalCapEnabled", s.globalCapEnabled)
            .putInt("globalCapKbps", s.globalCapKbps)
            .putBoolean("perDownloadCapEnabled", s.perDownloadCapEnabled)
            .putInt("perDownloadCapKbps", s.perDownloadCapKbps)
            .putBoolean("maxWifiMode", s.maxWifiMode)
            .putBoolean("wifiOnly", s.wifiOnly)
            .putBoolean("saveToDownloadsFolder", s.saveToDownloadsFolder)
            .putString("siteRules", writeSiteRules(s.siteRules))
            .putString("themeMode", s.themeMode)
            .putBoolean("torrentDht", s.torrentDht)
            .putBoolean("torrentLpd", s.torrentLpd)
            .putBoolean("torrentSeed", s.torrentSeed)
            .putFloat("torrentSeedRatio", s.torrentSeedRatio)
            .putBoolean("adBlockEnabled", s.adBlockEnabled)
            .putBoolean("browserImages", s.browserImages)
            .putString("adBlockAllowedHosts", s.adBlockAllowedHosts.joinToString(","))
            .putString("searchEngine", s.searchEngine)
            .putInt("maxTries", s.maxTries)
            .putInt("retryWaitSeconds", s.retryWaitSeconds)
            .putInt("connectTimeoutSeconds", s.connectTimeoutSeconds)
            .putInt("torrentMaxPeers", s.torrentMaxPeers)
            .putInt("maxRedirects", s.maxRedirects)
            .apply()
    }

    private fun readSiteRules(): List<SiteRule> {
        val raw = prefs.getString("siteRules", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                SiteRule(
                    host = o.optString("host"),
                    connectionsPerFile = o.optInt("connectionsPerFile", 16)
                        .coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_FILE),
                    connectionsPerServer = o.optInt("connectionsPerServer", 8)
                        .coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_SERVER),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeSiteRules(rules: List<SiteRule>): String {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(
                JSONObject()
                    .put("host", r.host)
                    .put("connectionsPerFile", r.connectionsPerFile)
                    .put("connectionsPerServer", r.connectionsPerServer)
            )
        }
        return arr.toString()
    }
}
