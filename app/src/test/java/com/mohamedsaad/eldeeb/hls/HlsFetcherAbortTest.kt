package com.mohamedsaad.eldeeb.hls

import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * Mo's 0.18.15 log, three times over:
 *
 * `java.net.SocketException: Software caused connection abort` at HlsFetcher.fetchBytes:375,
 * thrown on a pool thread and never caught, so the process died.
 *
 * The connection dropping is his network, and it has to cost him one piece, not the app.
 */
class HlsFetcherAbortTest {

    private fun tempDir(): File {
        val dir = File.createTempFile("hls-abort", "-dir")
        dir.delete()
        dir.mkdirs()
        return dir
    }

    @Test
    fun aConnectionThatDiesMidPieceIsAPieceFailureNotACrash() {
        val server = ServerSocket(0)
        val port = server.localPort
        val worker = thread(isDaemon = true) {
            runCatching {
                val socket = server.accept()
                socket.getInputStream().read(ByteArray(2048))
                val out = socket.getOutputStream()
                out.write("HTTP/1.1 200 OK\r\nContent-Length: 500000\r\n\r\n".toByteArray())
                out.write(ByteArray(100))
                out.flush()
                // The socket dies with 499,900 bytes still promised: exactly the abort in his log.
                socket.close()
            }
        }
        val fetcher = HlsFetcher(workDir = tempDir())
        try {
            fetcher.fetchBytes("http://127.0.0.1:$port/piece.bin", null)
            fail("a socket that died mid-piece must not come back as a piece of video")
        } catch (expected: HlsFetcher.SegmentFailed) {
            // The right answer: a piece to fetch again, and the row can say the line dropped.
        } catch (other: Throwable) {
            fail(
                "it has to be a SegmentFailed, not " + other.javaClass.name + ": " + other.message,
            )
        } finally {
            runCatching { server.close() }
            worker.join(1_000)
        }
    }
}
