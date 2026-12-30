package com.mohamedsaad.eldeeb.hls

import com.mohamedsaad.eldeeb.ArabicStringsTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/**
 * A server small enough to live in a test: it answers a path with a status and a body, and
 * nothing else. The real thing is not reachable from a build machine, and the question here is
 * what our downloader does with a playlist, not what a CDN does.
 */
private class TinyServer : Closeable {

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val routes = LinkedHashMap<String, (String) -> Pair<Int, ByteArray>>()

    val port: Int get() = socket.localPort

    init {
        Thread {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (closed: Exception) {
                    return@Thread
                }
                Thread {
                    client.use { connection ->
                        val reader = connection.getInputStream().bufferedReader()
                        val requestLine = reader.readLine() ?: return@use
                        val path = requestLine.split(' ').getOrNull(1) ?: return@use
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val handler = routes.entries
                            .filter { path.startsWith(it.key) }
                            .maxByOrNull { it.key.length }
                            ?.value
                        val (code, body) = handler?.invoke(path) ?: (404 to ByteArray(0))
                        val out = connection.getOutputStream()
                        out.write(
                            ("HTTP/1.1 " + code + " " + (if (code == 200) "OK" else "ERR") + "\r\n" +
                                "Content-Length: " + body.size + "\r\n" +
                                "Content-Type: application/octet-stream\r\n" +
                                "Connection: close\r\n\r\n").toByteArray(),
                        )
                        out.write(body)
                        out.flush()
                    }
                }.apply { isDaemon = true }.start()
            }
        }.apply { isDaemon = true }.start()
    }

    fun route(prefix: String, handler: (String) -> Pair<Int, ByteArray>) {
        routes[prefix] = handler
    }

    override fun close() {
        runCatching { socket.close() }
    }
}

/**
 * What a playlist that never ends is allowed to become.
 *
 * His phone got 17.5 seconds out of a feature film. The shape of that file says the playlist he
 * picked held 17.5 seconds and no end marker, and the downloader wrote what it saw and called
 * it complete. These tests hold that door shut: a short unterminated list fails loudly, a long
 * one is still a film, and a list that grows is followed until it ends.
 */
class HlsEndlessTest : ArabicStringsTest() {

    private lateinit var server: TinyServer
    private val base: String get() = "http://127.0.0.1:" + server.port

    private val segmentBytes = 1024
    private val reads = AtomicInteger(0)

    @Before
    fun start() {
        server = TinyServer()
    }

    @After
    fun stop() {
        server.close()
    }

    private fun serve(path: String, body: () -> String) {
        server.route(path) { 200 to body().toByteArray() }
    }

    private fun serveSegment(prefix: String) {
        server.route(prefix) { 200 to ByteArray(segmentBytes) }
    }

    private fun playlist(segments: Int, ended: Boolean, type: String? = null): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-VERSION:3")
        appendLine("#EXT-X-TARGETDURATION:3")
        type?.let { appendLine("#EXT-X-PLAYLIST-TYPE:$it") }
        repeat(segments) {
            appendLine("#EXTINF:2.5,")
            appendLine("/seg$it.ts")
        }
        if (ended) appendLine("#EXT-X-ENDLIST")
    }

    private fun fetcher(): HlsFetcher {
        val dir = File(Files.createTempDirectory("hls-endless").toFile(), "work").apply { mkdirs() }
        return HlsFetcher(workDir = dir)
    }

    @Test
    fun `a short playlist with no end marker fails instead of saving a fragment`() {
        serveSegment("/seg")
        serve("/short.m3u8") { playlist(7, ended = false) }
        try {
            fetcher().fetch("$base/short.m3u8", "film")
            fail("a 17 second playlist with no ENDLIST must not be reported as a finished film")
        } catch (live: HlsFetcher.LiveStreamException) {
            assertTrue("the reason must say what it is", live.reason.contains("ثانية"))
        }
    }

    @Test
    fun `a long playlist with no end marker is still a film`() {
        serveSegment("/seg")
        serve("/long.m3u8") { playlist(60, ended = false) }
        val out = fetcher().fetch("$base/long.m3u8", "film")
        assertEquals(60L * segmentBytes, out.length())
    }

    @Test
    fun `a playlist that grows is followed until it ends`() {
        serveSegment("/seg")
        serve("/grow.m3u8") {
            val n = reads.incrementAndGet()
            when (n) {
                1 -> playlist(10, ended = false)
                2 -> playlist(20, ended = false)
                else -> playlist(30, ended = true)
            }
        }
        val out = fetcher().fetch("$base/grow.m3u8", "film")
        assertEquals(30L * segmentBytes, out.length())
    }

    @Test
    fun `a segment the server refuses fails the row instead of shortening the file`() {
        serve("/broken.m3u8") { playlist(5, ended = true) }
        server.route("/seg") { path ->
            if (path.contains("seg2")) 404 to ByteArray(0) else 200 to ByteArray(segmentBytes)
        }
        try {
            fetcher().fetch("$base/broken.m3u8", "film")
            fail("a 404 segment must not produce a shorter file marked complete")
        } catch (e: Throwable) {
            assertTrue("fails loudly: ${e.message}", e.message!!.contains("404"))
        }
    }

    @Test
    fun `a master playlist is resolved to the biggest picture, not the highest bitrate`() {
        serveSegment("/seg")
        serve("/master.m3u8") {
            """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=576x1280
            /preview.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1920x1080
            /film.m3u8
            """.trimIndent()
        }
        serve("/preview.m3u8") { playlist(7, ended = true) }
        serve("/film.m3u8") { playlist(40, ended = true) }
        val out = fetcher().fetch("$base/master.m3u8", "film")
        assertEquals(40L * segmentBytes, out.length())
    }
}
