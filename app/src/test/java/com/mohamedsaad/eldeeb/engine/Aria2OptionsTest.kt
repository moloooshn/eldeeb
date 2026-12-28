package com.mohamedsaad.eldeeb.engine

import com.mohamedsaad.eldeeb.settings.SiteRule
import com.mohamedsaad.eldeeb.settings.SpeedSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Aria2OptionsTest {

    @Test
    fun connectionsReachAria2AsSplitAndPerServer() {
        val settings = SpeedSettings(connectionsPerFile = 64, connectionsPerServer = 12)
        val global = Aria2Options.globalOptions(settings, unlimited = false)
        assertEquals("64", global["split"])
        assertEquals("12", global["max-connection-per-server"])

        val perDownload = Aria2Options.perDownloadOptions(settings, unlimited = false, host = "example.com")
        assertEquals("64", perDownload["split"])
        assertEquals("12", perDownload["max-connection-per-server"])
    }

    @Test
    fun thirtyTwoPartsAndTheSixteenCapAreIndependent() {
        // The two controls a person sees: pieces the file is cut into, and aria2's own
        // ceiling on sockets to one server. 32 pieces is fine; 16 sockets is the hard limit.
        val settings = SpeedSettings(connectionsPerFile = 32, connectionsPerServer = 16)
        val options = Aria2Options.perDownloadOptions(settings, unlimited = false, host = "example.com")
        assertEquals("32", options["split"])
        assertEquals("16", options["max-connection-per-server"])
    }

    @Test
    fun aria2CeilingIsNeverExceededForPerServer() {
        val settings = SpeedSettings(connectionsPerFile = 64, connectionsPerServer = 99)
        val options = Aria2Options.perDownloadOptions(settings, unlimited = false, host = "example.com")
        assertEquals(SpeedSettings.MAX_CONNECTIONS_PER_SERVER.toString(), options["max-connection-per-server"])
    }

    @Test
    fun globalCapBecomesARealAria2Limit() {
        val capped = SpeedSettings(globalCapEnabled = true, globalCapKbps = 512)
        assertEquals("512K", Aria2Options.globalOptions(capped, unlimited = false)["max-overall-download-limit"])

        val off = SpeedSettings(globalCapEnabled = false, globalCapKbps = 512)
        assertEquals("0", Aria2Options.globalOptions(off, unlimited = false)["max-overall-download-limit"])
    }

    @Test
    fun perDownloadCapBecomesARealAria2Limit() {
        val capped = SpeedSettings(perDownloadCapEnabled = true, perDownloadCapKbps = 256)
        val options = Aria2Options.perDownloadOptions(capped, unlimited = false, host = "example.com")
        assertEquals("256K", options["max-download-limit"])
    }

    @Test
    fun maxWifiModeLiftsEveryLimit() {
        val settings = SpeedSettings(
            connectionsPerFile = 4,
            connectionsPerServer = 2,
            globalCapEnabled = true,
            globalCapKbps = 100,
            perDownloadCapEnabled = true,
            perDownloadCapKbps = 100,
        )
        val unlimitedGlobal = Aria2Options.globalOptions(settings, unlimited = true)
        assertEquals("0", unlimitedGlobal["max-overall-download-limit"])
        assertEquals("64", unlimitedGlobal["split"])
        assertEquals("16", unlimitedGlobal["max-connection-per-server"])

        val unlimitedDownload = Aria2Options.perDownloadOptions(settings, unlimited = true, host = "example.com")
        assertEquals("0", unlimitedDownload["max-download-limit"])
        assertEquals("64", unlimitedDownload["split"])
    }

    @Test
    fun siteRuleOverridesTheGlobalConnectionBudget() {
        val settings = SpeedSettings(
            connectionsPerFile = 4,
            connectionsPerServer = 2,
            siteRules = listOf(SiteRule("mega.example", connectionsPerFile = 32, connectionsPerServer = 16)),
        )
        val ruled = Aria2Options.perDownloadOptions(settings, unlimited = false, host = "cdn.mega.example")
        assertEquals("32", ruled["split"])
        assertEquals("16", ruled["max-connection-per-server"])

        val plain = Aria2Options.perDownloadOptions(settings, unlimited = false, host = "other.example")
        assertEquals("4", plain["split"])
        assertEquals("2", plain["max-connection-per-server"])
    }

    @Test
    fun singleServerNoticeOnlyAboveTheUsefulRange() {
        val high = SpeedSettings(connectionsPerFile = 40, connectionsPerServer = 16)
        assertTrue(Aria2Options.exceedsSingleServerCeiling(high, unlimited = false, host = "example.com"))

        val low = SpeedSettings(connectionsPerFile = 8, connectionsPerServer = 8)
        assertFalse(Aria2Options.exceedsSingleServerCeiling(low, unlimited = false, host = "example.com"))
    }

    @Test
    fun kbpsUsesAria2Suffix() {
        assertEquals("0K", Aria2Options.kbps(0))
        assertEquals("1024K", Aria2Options.kbps(1024))
    }

    @Test
    fun aRetryLandsOnTheHalfDownloadedFile() {
        // «أعد التحميل» used to send the link alone: aria2 derived a name from it, found
        // nothing to continue and started over. The retry has to name the file it left.
        val dir = "/storage/emulated/0/Android/data/app/files/downloads"
        val options = Aria2Options.perDownloadOptions(
            SpeedSettings(), unlimited = false, host = "example.com",
            userAgent = "Mozilla/5.0", dir = dir, out = "tiktok-فرح.mp4",
        )
        assertEquals("true", options["continue"])
        assertEquals(dir, options["dir"])
        assertEquals("tiktok-فرح.mp4", options["out"])
        assertEquals("false", options["auto-file-renaming"])
    }

    @Test
    fun aDroppedConnectionKeepsTrying() {
        // aria2's own defaults are five tries with no wait, which gives up before the phone
        // is back on the network.
        val global = Aria2Options.globalOptions(SpeedSettings(), unlimited = false)
        assertEquals("30", global["max-tries"])
        assertEquals("10", global["retry-wait"])
        assertEquals("30", global["timeout"])
    }
}
