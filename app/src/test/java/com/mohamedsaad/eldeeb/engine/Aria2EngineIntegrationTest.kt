package com.mohamedsaad.eldeeb.engine

import com.mohamedsaad.eldeeb.settings.SpeedSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest

/**
 * Runs a real aria2c, drives it through the app's own client, option mapping and
 * launcher, and downloads from a local range-capable HTTP server. This is the proof
 * that the settings actually reach aria2 and that a file is fetched in segments.
 */
class Aria2EngineIntegrationTest {

    @Test
    fun aria2DownloadsInSegmentsWithTheSettingsWeSend() {
        val bin = locateAria2()
        assumeTrue("aria2c is not installed here", bin != null)
        val binary = bin ?: return

        val payload = ByteArray(16 * 1024 * 1024) { index -> (index * 31 + 7).toByte() }
        val expectedSha = sha256(payload)
        val server = RangeServer(payload)
        val dir = Files.createTempDirectory("eldeeb-aria2").toFile()
        val port = freePort()
        val secret = "test-secret-${System.nanoTime()}"
        val settings = SpeedSettings(
            connectionsPerFile = 8,
            connectionsPerServer = 8,
            maxConcurrent = 2,
            globalCapEnabled = true,
            globalCapKbps = 4096,
        )
        var process: Process? = null

        try {
            val config = Aria2LaunchConfig(
                binary = File(binary),
                port = port,
                secret = secret,
                downloadDir = dir,
                sessionFile = java.io.File("/tmp/aria2-session-test.txt"), logFile = File(dir, "aria2.log"),
                split = 8,
                connectionsPerServer = 8,
            )
            process = ProcessBuilder(Aria2Launcher.command(config))
                .redirectErrorStream(true)
                .start()

            val client = Aria2Client(port, secret)
            var version: String? = null
            repeat(80) {
                if (version == null) {
                    version = runCatching { client.version() }.getOrNull()
                    if (version == null) Thread.sleep(250)
                }
            }
            assertNotNull("aria2 RPC never answered on port $port", version)

            client.changeGlobalOption(Aria2Options.globalOptions(settings, unlimited = false))
            // aria2 normalises speed values, so 4096K can come back as "4M": compare bytes.
            assertEquals(
                4096L * 1024L,
                aria2Size(client.globalOption().optString("max-overall-download-limit")),
            )
            client.changeGlobalOption(mapOf("max-overall-download-limit" to "0"))

            val gid = client.addUri(
                listOf("http://127.0.0.1:${server.port}/file.bin"),
                Aria2Options.perDownloadOptions(settings, unlimited = false, host = "127.0.0.1"),
            )
            val applied = client.getOption(gid)
            assertEquals("8", applied.optString("split"))
            assertEquals("8", applied.optString("max-connection-per-server"))
            assertEquals("0", applied.optString("max-download-limit"))
            assertEquals(1024L * 1024L, aria2Size(applied.optString("min-split-size")))

            var status = "active"
            var maxConnections = 0
            val deadline = System.currentTimeMillis() + 90_000
            while (System.currentTimeMillis() < deadline) {
                val snapshot = client.tellStatus(gid)
                status = snapshot.optString("status")
                maxConnections = maxOf(maxConnections, snapshot.optString("connections").toIntOrNull() ?: 0)
                if (status == "complete" || status == "error") break
                Thread.sleep(200)
            }
            assertEquals("complete", status)

            val file = File(dir, "file.bin")
            assertTrue("downloaded file is missing", file.exists())
            assertEquals(payload.size.toLong(), file.length())
            assertEquals(expectedSha, sha256(file.readBytes()))
            // Segmentation is proven from the server's side: aria2 asked for more than one
            // byte range. Parallelism is proven from either side, since polling can miss the
            // exact moment two connections were open.
            assertTrue(
                "aria2 did not split the download: the server saw ${server.totalRangeRequests} range requests",
                server.totalRangeRequests >= 2,
            )
            assertTrue(
                "the download never ran in parallel (aria2 connections=$maxConnections, " +
                    "server concurrent ranges=${server.maxConcurrentRanges})",
                maxConnections > 1 || server.maxConcurrentRanges > 1,
            )
        } finally {
            runCatching { process?.destroy() }
            server.stop()
            dir.deleteRecursively()
        }
    }

    /**
     * The same file name, twice, into one folder - against a real aria2.
     *
     * This is Mo's case: he already had app-play-release.apk, downloaded it again, and the row
     * jumped to 100% with nothing new behind it. With a free name chosen before the add, the
     * second download is a real second file.
     */
    @Test
    fun twoDownloadsOfTheSameNameAreTwoFiles() {
        val bin = locateAria2()
        assumeTrue("aria2c is not installed here", bin != null)
        val binary = bin ?: return

        val payload = ByteArray(512 * 1024) { index -> (index * 17 + 3).toByte() }
        val server = RangeServer(payload)
        val dir = Files.createTempDirectory("eldeeb-twice").toFile()
        val port = freePort()
        val secret = "test-secret-${System.nanoTime()}"
        val settings = SpeedSettings(connectionsPerFile = 4, connectionsPerServer = 4, maxConcurrent = 2)
        var process: Process? = null

        try {
            val config = Aria2LaunchConfig(
                binary = File(binary),
                port = port,
                secret = secret,
                downloadDir = dir,
                sessionFile = java.io.File("/tmp/aria2-session-test.txt"), logFile = File(dir, "aria2.log"),
                split = 4,
                connectionsPerServer = 4,
            )
            process = ProcessBuilder(Aria2Launcher.command(config))
                .redirectErrorStream(true)
                .start()

            val client = Aria2Client(port, secret)
            var version: String? = null
            repeat(80) {
                if (version == null) {
                    version = runCatching { client.version() }.getOrNull()
                    if (version == null) Thread.sleep(250)
                }
            }
            assertNotNull("aria2 RPC never answered on port $port", version)

            val chosen = ArrayList<String>()
            repeat(2) {
                val out = UniqueName.free(dir, "app-play-release.apk")
                chosen += out
                val gid = client.addUri(
                    listOf("http://127.0.0.1:${server.port}/file.bin"),
                    Aria2Options.perDownloadOptions(
                        settings, unlimited = false, host = "127.0.0.1",
                        dir = dir.absolutePath, out = out,
                    ),
                )
                var status = "active"
                val deadline = System.currentTimeMillis() + 60_000
                while (System.currentTimeMillis() < deadline) {
                    status = client.tellStatus(gid).optString("status")
                    if (status == "complete" || status == "error") break
                    Thread.sleep(150)
                }
                assertEquals("download ${it + 1} finished as $status", "complete", status)
            }

            assertEquals(
                listOf("app-play-release.apk", "app-play-release (1).apk"),
                chosen,
            )
            val files = dir.listFiles().orEmpty().filter { it.name.endsWith(".apk") }.sortedBy { it.name }
            assertEquals("two files on disk, not one", 2, files.size)
            files.forEach { file ->
                assertEquals("${file.name} has the whole payload", payload.size.toLong(), file.length())
                assertEquals("${file.name} is not the other file's bytes", sha256(payload), sha256(file.readBytes()))
            }
        } finally {
            runCatching { process?.destroy() }
            server.stop()
            dir.deleteRecursively()
        }
    }

    private fun locateAria2(): String? {
        val fromEnv = System.getenv("ARIA2C_BIN")
        if (!fromEnv.isNullOrBlank() && File(fromEnv).canExecute()) return fromEnv
        for (candidate in listOf("/usr/bin/aria2c", "/usr/local/bin/aria2c", "/opt/homebrew/bin/aria2c")) {
            if (File(candidate).canExecute()) return candidate
        }
        val path = System.getenv("PATH").orEmpty()
        return path.split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .map { File(it, "aria2c") }
            .firstOrNull { it.canExecute() }
            ?.absolutePath
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    /** Parses an aria2 size such as "4096K", "4M" or "1048576" into bytes. */
    private fun aria2Size(value: String): Long {
        if (value.isBlank()) return -1L
        val multiplier = when (value.last().uppercaseChar()) {
            'K' -> 1024L
            'M' -> 1024L * 1024L
            'G' -> 1024L * 1024L * 1024L
            else -> 1L
        }
        val number = if (multiplier == 1L) value else value.dropLast(1)
        val parsed = number.toDoubleOrNull() ?: return -1L
        return (parsed * multiplier).toLong()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
