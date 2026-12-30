package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.ArabicStringsTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/**
 * Facebook's share links, tested against a real socket.
 *
 * The bug this holds down: one unguarded `getHeaderField("Location")` in the redirect loop
 * could throw out of the resolve and close the app, from nothing worse than a link whose
 * redirect was broken. A wrong answer is acceptable here; a crash is not.
 */
class FacebookShareTest : ArabicStringsTest() {

    /** A local server that answers with the given raw responses, in order, then closes. */
    private class StubServer(private val responses: List<String>) {
        private val socket = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        private val served = AtomicInteger(0)

        val port: Int get() = socket.localPort

        init {
            val worker = Thread {
                while (true) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    client.use { s -> answer(s, served.getAndIncrement()) }
                }
            }
            worker.isDaemon = true
            worker.start()
        }

        private fun answer(s: Socket, index: Int) {
            runCatching {
                s.soTimeout = 3000
                val reader = s.getInputStream().bufferedReader()
                reader.readLine()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }
                val raw = responses.getOrNull(index) ?: "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n"
                if (raw.isEmpty()) return@runCatching
                s.getOutputStream().apply {
                    write(raw.toByteArray())
                    flush()
                }
            }
        }

        fun close() = runCatching { socket.close() }
    }

    private fun withServer(responses: List<String>, block: (port: Int) -> Unit) {
        val server = StubServer(responses)
        try {
            block(server.port)
        } finally {
            server.close()
        }
    }

    @Test
    fun aBrokenLocationHeaderDoesNotThrow() {
        withServer(
            listOf("HTTP/1.1 302 Found\r\nLocation: http://[::bad\r\nContent-Length: 0\r\n\r\n"),
        ) { port ->
            val outcome = runCatching { Facebook.follow("http://127.0.0.1:$port/share/v/abc") }
            assertTrue("a broken redirect must not throw: ${outcome.exceptionOrNull()}", outcome.isSuccess)
            // The first hop landed nowhere usable, so there is no address to hand on.
            assertNull(outcome.getOrNull())
        }
    }

    @Test
    fun aServerThatDropsTheConnectionDoesNotThrow() {
        withServer(listOf("")) { port ->
            val outcome = runCatching { Facebook.follow("http://127.0.0.1:$port/share/v/abc") }
            assertTrue("a dropped connection must not throw: ${outcome.exceptionOrNull()}", outcome.isSuccess)
            assertNull(outcome.getOrNull())
        }
    }

    @Test
    fun aRealRedirectIsStillFollowed() {
        withServer(
            listOf(
                "HTTP/1.1 302 Found\r\nLocation: /video/123\r\nContent-Length: 0\r\n\r\n",
                "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n",
            ),
        ) { port ->
            val landed = Facebook.follow("http://127.0.0.1:$port/share/v/abc")
            assertEquals("http://127.0.0.1:$port/video/123", landed)
        }
    }

    @Test
    fun theShareLinksAreTheOnesWithNoPageOfTheirOwn() {
        assertTrue(Facebook.isShareLink("https://fb.watch/abc123/"))
        assertTrue(Facebook.isShareLink("https://www.facebook.com/share/v/abc123/"))
        assertTrue(Facebook.isShareLink("https://www.facebook.com/share/r/abc123/"))
        // A normal video page is not a redirect and must not be treated as one.
        assertTrue(!Facebook.isShareLink("https://www.facebook.com/watch/?v=123"))
    }

    @Test
    fun theLoginWallSentenceSurvivesToTheScreen() {
        // The resolver hands this exception up; every screen runs it through ResolveError.
        val shown = ResolveError.message(IllegalStateException(Facebook.LOGIN_WALL))
        assertEquals(Facebook.LOGIN_WALL, shown)
    }

    @Test
    fun facebookIsSentToTheExtractorNotTheQueue() {
        // Sharing a Facebook link used to queue the page itself: the host was not on the list
        // of video sites, so the queue fetched an HTML file named "watch".
        assertTrue(VideoSites.isVideoPage("https://www.facebook.com/watch/?v=123"))
        assertTrue(VideoSites.isVideoPage("https://fb.watch/abc123/"))
        assertTrue(VideoSites.isVideoPage("https://www.facebook.com/reel/987654"))
        // It is not a site that is fixed by a newer extractor, so it gets no update button.
        assertTrue(!VideoSites.needsExtractorUpdate("https://www.facebook.com/watch/?v=123"))
    }
}
