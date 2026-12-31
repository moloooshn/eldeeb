package com.mohamedsaad.eldeeb.hls

import com.mohamedsaad.eldeeb.ArabicStringsTest

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The HLS path, checked against playlists shaped like the ones real servers send: a master
 * with two renditions, a media list with an AES-128 key that changes mid-stream, byte ranges,
 * an fMP4 initialisation segment, and a DRM playlist that must be refused instead of saved
 * as a broken file.
 */
class HlsTest : ArabicStringsTest() {

    // ---------- the grammar ----------

    @Test
    fun aMasterPlaylistIsReadWithItsRenditions() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2"
            high/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=300000,RESOLUTION=640x360
            low/index.m3u8
        """.trimIndent()
        val parsed = HlsParser.parse(master, "https://cdn.example/film/master.m3u8") as HlsPlaylist.Master
        assertEquals(2, parsed.variants.size)
        assertEquals("https://cdn.example/film/high/index.m3u8", parsed.variants[0].uri)
        assertEquals(800000L, parsed.variants[0].bandwidth)
        assertEquals("1280x720", parsed.variants[0].resolution)
        // A quoted attribute keeps its comma; a naive split on "," would break CODECS.
        assertEquals("avc1.4d401f,mp4a.40.2", parsed.variants[0].codecs)
    }

    @Test
    fun segmentsCarryTheirKeyAndByteRange() {
        val media = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:7
            #EXTINF:6.0,
            a.ts
            #EXT-X-KEY:METHOD=AES-128,URI="/keys/k1.bin",IV=0x000102030405060708090A0B0C0D0E0F
            #EXTINF:6.0,
            b.ts
            #EXT-X-BYTERANGE:1000@0
            #EXTINF:6.0,
            c.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsed = HlsParser.parse(media, "https://cdn.example/film/index.m3u8") as HlsPlaylist.Media
        assertEquals(3, parsed.segments.size)
        assertTrue(parsed.ended)
        assertEquals(null, parsed.segments[0].key)
        assertEquals("https://cdn.example/keys/k1.bin", parsed.segments[1].key?.uri)
        assertEquals(7L, parsed.segments[0].sequence)
        assertEquals(9L, parsed.segments[2].sequence)
        assertEquals(1000L, parsed.segments[2].range?.length)
    }

    @Test
    fun drmIsRefusedInsteadOfSavedBroken() {
        val media = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://key",KEYFORMAT="com.apple.streamingkeydelivery"
            #EXTINF:6.0,
            a.ts
        """.trimIndent()
        try {
            HlsParser.parse(media, "https://cdn.example/index.m3u8")
            throw AssertionError("expected HlsDrmException")
        } catch (expected: HlsDrmException) {
            // The sentence he reads is Arabic and does not spell "DRM"; what the test is for is
            // that the stream is refused with something to say, not saved as a broken file.
            assertTrue("no reason given for the refusal", expected.reason.isNotBlank())
        }
    }

    @Test
    fun theIvFallsBackToTheSequenceNumber() {
        val iv = HlsParser.ivFor(null, 258L)
        assertEquals(16, iv.size)
        assertEquals(0x01.toByte(), iv[14])
        assertEquals(0x02.toByte(), iv[15])
    }

    // ---------- the download ----------

    @Test
    fun aPlainStreamIsFetchedAndJoinedInOrder() {
        val one = ByteArray(4096) { (it % 251).toByte() }
        val two = ByteArray(3000) { (it % 97).toByte() }
        val three = ByteArray(5000) { (it % 31).toByte() }
        val server = HlsServer(
            mapOf(
                "/master.m3u8" to master("/high/index.m3u8", "/low/index.m3u8"),
                "/high/index.m3u8" to media(listOf("/high/1.ts", "/high/2.ts", "/high/3.ts")),
                "/low/index.m3u8" to media(listOf("/low/1.ts")),
                "/high/1.ts" to one, "/high/2.ts" to two, "/high/3.ts" to three,
                "/low/1.ts" to ByteArray(10),
            ),
        )
        try {
            val out = File(Files.createTempDirectory("hls").toFile(), "film.ts")
            val file = fetcher(out.parentFile).fetch(server.url("/master.m3u8"), "film.ts")
            assertEquals("ts", file.extension)
            assertArrayEquals(one + two + three, file.readBytes())
            // The master says the high rendition is better: that is the one to take.
            assertEquals(0, server.hits["/low/1.ts"] ?: 0)
        } finally {
            server.stop()
        }
    }

    @Test
    fun encryptedSegmentsAreDecryptedAndByteRangesAreHonoured() {
        val key = ByteArray(16) { (it + 1).toByte() }
        val iv = ByteArray(16) { (0xF0 + it).toByte() }
        val clear1 = ByteArray(2048) { (it % 199).toByte() }
        val clear2 = ByteArray(1500) { (it % 173).toByte() }
        val encrypted1 = encrypt(clear1, key, iv)
        val encrypted2 = encrypt(clear2, key, iv)
        // One resource holding both encrypted segments, addressed by byte range.
        val blob = encrypted1 + encrypted2
        val mediaText = """
            #EXTM3U
            #EXT-X-TARGETDURATION:4
            #EXT-X-MEDIA-SEQUENCE:0
            #EXT-X-KEY:METHOD=AES-128,URI="/k.bin",IV=0x${iv.joinToString("") { "%02x".format(it) }}
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:${encrypted1.size}@0
            all.bin
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:${encrypted2.size}@${encrypted1.size}
            all.bin
            #EXT-X-ENDLIST
        """.trimIndent()
        val server = HlsServer(
            mapOf(
                "/index.m3u8" to mediaText.toByteArray(),
                "/k.bin" to key,
                "/all.bin" to blob,
            ),
        )
        try {
            val dir = Files.createTempDirectory("hls").toFile()
            val file = fetcher(dir).fetch(server.url("/index.m3u8"), "film")
            assertArrayEquals(clear1 + clear2, file.readBytes())
        } finally {
            server.stop()
        }
    }

    @Test
    fun anFmp4StreamKeepsItsInitialisationSegment() {
        val init = ByteArray(700) { 0x11 }
        val a = ByteArray(900) { 0x22 }
        val b = ByteArray(1200) { 0x33 }
        val text = """
            #EXTM3U
            #EXT-X-MAP:URI="/init.mp4"
            #EXTINF:4.0,
            a.m4s
            #EXTINF:4.0,
            b.m4s
            #EXT-X-ENDLIST
        """.trimIndent()
        val server = HlsServer(
            mapOf("/v.m3u8" to text.toByteArray(), "/init.mp4" to init, "/a.m4s" to a, "/b.m4s" to b),
        )
        try {
            val dir = Files.createTempDirectory("hls").toFile()
            val file = fetcher(dir).fetch(server.url("/v.m3u8"), "film")
            assertEquals("mp4", file.extension)
            assertArrayEquals(init + a + b, file.readBytes())
        } finally {
            server.stop()
        }
    }

    @Test
    fun aSecondRunReusesThePiecesAlreadyOnDisk() {
        val seg = ByteArray(1000) { 1 }
        val server = HlsServer(
            mapOf(
                "/index.m3u8" to media(listOf("/1.ts", "/2.ts")),
                "/1.ts" to seg,
                "/2.ts" to seg,
            ),
        )
        try {
            val dir = Files.createTempDirectory("hls").toFile()
            fetcher(dir).fetch(server.url("/index.m3u8"), "film")
            val before = server.hits["/1.ts"] ?: 0
            // A resume is the same call: the pieces are there, so nothing is fetched again.
            fetcher(dir).fetch(server.url("/index.m3u8"), "film")
            assertEquals(before, server.hits["/1.ts"] ?: 0)
        } finally {
            server.stop()
        }
    }

    /**
     * The row has to move while the film is still coming down.
     *
     * Mo's report: an m3u8 row sat at 0 bytes and 0 speed and never moved. The pieces were being
     * fetched, but the counter only advanced during the join at the end, so a film looked like a
     * download that never started. This asserts a progress report that carries bytes while the
     * joined file is still empty - that is, before the join has written anything.
     */
    @Test
    fun progressArrivesWhileThePiecesAreStillComingDown() {
        val piece = ByteArray(64 * 1024) { (it % 211).toByte() }
        val paths = (1..20).map { "/p$it.ts" }
        val bodies = HashMap<String, ByteArray>()
        bodies["/index.m3u8"] = media(paths)
        paths.forEach { bodies[it] = piece }
        val server = HlsServer(bodies)
        try {
            val dir = Files.createTempDirectory("hls-progress").toFile()
            val joined = File(dir, "film.ts")
            val movedEarly = java.util.concurrent.CountDownLatch(1)
            val lastSeen = java.util.concurrent.atomic.AtomicLong(0L)
            val fetcher = HlsFetcher(
                workDir = dir,
                onProgress = { bytes, _, _ ->
                    lastSeen.set(bytes)
                    // Bytes counted while the joined file is still empty: this is the fetch
                    // phase, not the join.
                    if (bytes > 0L && (!joined.exists() || joined.length() == 0L)) {
                        movedEarly.countDown()
                    }
                },
            )
            val file = fetcher.fetch(server.url("/index.m3u8"), "film.ts")
            assertEquals(piece.size.toLong() * paths.size, file.length())
            assertTrue(
                "no progress was reported before the join: the row would sit at 0",
                movedEarly.await(1, java.util.concurrent.TimeUnit.SECONDS),
            )
            assertTrue("the last progress report was still zero", lastSeen.get() > 0L)
        } finally {
            server.stop()
        }
    }

    private fun fetcher(dir: File) = HlsFetcher(workDir = dir)

    private fun master(high: String, low: String) = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=1280x720
        $high
        #EXT-X-STREAM-INF:BANDWIDTH=200000,RESOLUTION=426x240
        $low
    """.trimIndent().toByteArray()

    private fun media(paths: List<String>) = buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-TARGETDURATION:4")
        paths.forEach { appendLine("#EXTINF:4.0,"); appendLine(it) }
        appendLine("#EXT-X-ENDLIST")
    }.toByteArray()

    private fun encrypt(clear: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(clear)
    }
}

/**
 * A tiny HTTP server on a plain socket: no com.sun.net.httpserver on the Android unit-test
 * classpath, and this one has to answer Range requests the way a CDN does.
 */
private class HlsServer(routes: Map<String, ByteArray>) {

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newFixedThreadPool(8)
    private val bodies = routes
    val hits = ConcurrentHashMap<String, Int>()

    init {
        val acceptor = Thread {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (t: Throwable) {
                    break
                }
                pool.execute { serve(client) }
            }
        }
        acceptor.isDaemon = true
        acceptor.start()
    }

    fun url(path: String) = "http://127.0.0.1:${socket.localPort}$path"

    private fun serve(client: Socket) {
        client.use { s ->
            val reader = s.getInputStream().bufferedReader()
            val request = reader.readLine() ?: return@use
            var range: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.lowercase().startsWith("range:")) range = line.substringAfter(':').trim()
            }
            val path = request.split(" ").getOrNull(1)?.substringBefore('?') ?: "/"
            hits.merge(path, 1, Int::plus)
            val body = bodies[path]
            val out = s.getOutputStream()
            if (body == null) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                return@use
            }
            val slice = when {
                range == null -> body
                else -> {
                    val spec = range.removePrefix("bytes=")
                    val start = spec.substringBefore('-').toIntOrNull() ?: 0
                    val end = spec.substringAfter('-').toIntOrNull() ?: (body.size - 1)
                    body.copyOfRange(start.coerceIn(0, body.size), (end + 1).coerceIn(0, body.size))
                }
            }
            out.write(
                ("HTTP/1.1 200 OK\r\nContent-Length: ${slice.size}\r\n" +
                    "Content-Type: application/octet-stream\r\nConnection: close\r\n\r\n").toByteArray(),
            )
            out.write(slice)
            out.flush()
        }
    }

    fun stop() {
        socket.close()
        pool.shutdownNow()
    }
}
