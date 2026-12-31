package com.mohamedsaad.eldeeb.engine

import androidx.test.core.app.ApplicationProvider
import com.mohamedsaad.eldeeb.ui.Strings
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import com.mohamedsaad.eldeeb.hls.HlsFetcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/**
 * The second way in: a plain file fetched with the phone's own HTTP stack.
 *
 * This is the path a download takes when aria2 refuses a TLS handshake, so it has to be right
 * on its own: whole file, resume from what is already on disk, a clear refusal, and a cancel
 * that stops.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rEG")
class HttpFileDownloadTest {

    @Before
    fun initStrings() {
        Strings.init(ApplicationProvider.getApplicationContext())
    }


    /** A server small enough for a test: a body, a Range, or a refusal. */
    private class TinyServer : Closeable {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val handler = AtomicInteger(0)
        var mode: String = "full"
        var body: ByteArray = ByteArray(0)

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
                            var rangeStart = -1L
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                if (line.lowercase().startsWith("range:")) {
                                    val spec = line.substringAfter('=').substringBefore('-').trim()
                                    rangeStart = spec.toLongOrNull() ?: -1L
                                }
                            }
                            handler.incrementAndGet()
                            val out = connection.getOutputStream()
                            when (mode) {
                                "html" -> {
                                    val page = "<html><body>gofile</body></html>".toByteArray()
                                    val head = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                        "Content-Length: ${page.size}\r\nConnection: close\r\n\r\n"
                                    out.write(head.toByteArray())
                                    out.write(page)
                                }
                                "missing" -> {
                                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                                }
                                "range" -> {
                                    val start = if (rangeStart > 0L) rangeStart else 0L
                                    val slice = body.copyOfRange(start.toInt(), body.size)
                                    val head = "HTTP/1.1 206 Partial Content\r\n" +
                                        "Content-Length: ${slice.size}\r\n" +
                                        "Content-Range: bytes $start-${body.size - 1}/${body.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                    out.write(head.toByteArray())
                                    out.write(slice)
                                }
                                else -> {
                                    val head = "HTTP/1.1 200 OK\r\n" +
                                        "Content-Length: ${body.size}\r\n" +
                                        "Connection: close\r\n\r\n"
                                    out.write(head.toByteArray())
                                    out.write(body)
                                }
                            }
                            out.flush()
                        }
                    }.apply { isDaemon = true }.start()
                }
            }.apply { isDaemon = true }.start()
        }

        override fun close() {
            runCatching { socket.close() }
        }
    }

    private lateinit var server: TinyServer
    private lateinit var dir: File

    @Before
    fun start() {
        server = TinyServer()
        dir = Files.createTempDirectory("httpdl").toFile()
    }

    @After
    fun stop() {
        server.close()
    }

    private fun url() = "http://127.0.0.1:${server.port}/file.apk"

    @Test
    fun `a whole file arrives byte for byte`() {
        server.body = ByteArray(300_000) { (it % 251).toByte() }
        val target = File(dir, "file.apk")
        HttpFileDownload(url(), target).run()
        assertEquals(server.body.size.toLong(), target.length())
        assertTrue(server.body.contentEquals(target.readBytes()))
    }

    @Test
    fun `a half file on disk is continued, not restarted`() {
        server.body = ByteArray(200_000) { (it % 199).toByte() }
        server.mode = "range"
        val target = File(dir, "file.apk")
        target.writeBytes(server.body.copyOfRange(0, 80_000))
        var lastDone = 0L
        HttpFileDownload(url(), target, onProgress = { done, _ -> lastDone = done }).run()
        assertEquals(server.body.size.toLong(), target.length())
        assertTrue(server.body.contentEquals(target.readBytes()))
        assertTrue("progress counts from the resumed point", lastDone >= 200_000L)
    }

    @Test
    fun `a refusal names the code and does not leave a file behind`() {
        server.mode = "missing"
        val target = File(dir, "file.apk")
        try {
            HttpFileDownload(url(), target).run()
            fail("404 must not be reported as a finished file")
        } catch (refused: HttpFileDownload.Refused) {
            assertTrue(refused.reason.contains("404"))
        }
        assertEquals(0L, if (target.exists()) target.length() else 0L)
    }

    @Test
    fun `a web page is refused, not saved as a file`() {
        server.mode = "html"
        val target = File(dir, "file.apk")
        try {
            HttpFileDownload(url(), target).run()
            fail("an HTML page must not be saved as the file")
        } catch (refused: HttpFileDownload.Refused) {
            assertTrue("the reason says it is a page: " + refused.reason, refused.reason.contains("صفحة"))
        }
        assertEquals(0L, if (target.exists()) target.length() else 0L)
    }

    @Test
    fun `a cancel stops the transfer`() {
        server.body = ByteArray(4_000_000) { 1 }
        val target = File(dir, "file.apk")
        var seen = 0L
        try {
            HttpFileDownload(
                url = url(),
                target = target,
                onProgress = { done, _ -> seen = done },
                isCancelled = { seen > 0L },
            ).run()
            fail("a cancelled transfer must not report success")
        } catch (cancelled: HlsFetcher.Cancelled) {
            assertTrue(true)
        }
    }
}
