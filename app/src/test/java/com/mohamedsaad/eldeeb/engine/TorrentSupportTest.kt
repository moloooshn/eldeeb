package com.mohamedsaad.eldeeb.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A torrent is still an aria2 download, so what the card shows has to be read the same way:
 * peers are the "connections" aria2 reports, the size only exists once the metadata is in,
 * and the engine has to be started with the DHT and seeding choices the user made.
 */
class TorrentSupportTest {

    @Test
    fun aTorrentStatusIsReadAsATorrentWithPeers() {
        val json = JSONObject(
            """
            {"gid":"g1","status":"active","totalLength":"1048576","completedLength":"524288",
             "downloadSpeed":"1024","connections":"7","dir":"/tmp",
             "bittorrent":{"numSeeders":"3"},
             "files":[{"path":"/tmp/ubuntu.iso","uris":[]}]}
            """.trimIndent(),
        )
        val item = DownloadItem.from(json)
        assertTrue("a bittorrent block means a torrent", item.isTorrent)
        assertEquals(7, item.connections)
        assertEquals(3, item.seeders)
        assertEquals(0.5f, item.progress, 0.001f)
        assertFalse("a torrent is never a single-server download", item.isSingleServer)
    }

    @Test
    fun aMagnetBeforeMetadataHasNoSizeYet() {
        val json = JSONObject(
            """{"gid":"g2","status":"active","totalLength":"0","completedLength":"0",
                "downloadSpeed":"0","connections":"12","dir":"/tmp",
                "bittorrent":{},"files":[]}""".trimIndent(),
        )
        val item = DownloadItem.from(json)
        assertTrue(item.isTorrent)
        assertEquals(0L, item.totalBytes)
        assertEquals(0f, item.progress, 0.001f)
        assertEquals(12, item.connections)
    }

    @Test
    fun theEngineStartsWithTheTorrentSettingsTheUserChose() {
        val dir = File("/tmp")
        val on = Aria2Launcher.command(
            Aria2LaunchConfig(
                binary = File("/bin/true"), port = 6800, secret = "s",
                downloadDir = dir, logFile = File(dir, "a.log"),
                dht = true, lpd = false, seed = true, seedRatio = 2.0f,
            ),
        )
        assertTrue(on.contains("--enable-dht=true"))
        assertTrue(on.contains("--bt-enable-lpd=false"))
        assertTrue(on.contains("--seed-ratio=2.0"))

        val off = Aria2Launcher.command(
            Aria2LaunchConfig(
                binary = File("/bin/true"), port = 6800, secret = "s",
                downloadDir = dir, logFile = File(dir, "a.log"),
                dht = false, lpd = false, seed = false, seedRatio = 1.0f,
            ),
        )
        assertTrue(off.contains("--enable-dht=false"))
        assertTrue("seeding off means seed-time 0", off.contains("--seed-time=0"))
    }
}
