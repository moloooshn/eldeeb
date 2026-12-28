package com.mohamedsaad.eldeeb.engine

import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Minimal HTTP/1.1 server on a plain ServerSocket that honours Range requests and counts
 * how many range requests were in flight at once, so a test can prove aria2 really
 * segmented the file. Plain sockets because com.sun.net.httpserver is not on the Android
 * unit-test classpath.
 */
class RangeServer(private val payload: ByteArray) {

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newFixedThreadPool(16)
    private val running = AtomicBoolean(true)
    private val inFlight = AtomicInteger(0)
    private val maxInFlight = AtomicInteger(0)
    private val rangeRequests = AtomicInteger(0)

    val port: Int get() = socket.localPort
    val maxConcurrentRanges: Int get() = maxInFlight.get()
    val totalRangeRequests: Int get() = rangeRequests.get()

    init {
        val acceptor = Thread {
            while (running.get()) {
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

    private fun serve(client: Socket) {
        client.use { s ->
            s.soTimeout = 15000
            val reader = s.getInputStream().bufferedReader()
            val requestLine = reader.readLine() ?: return@use
            val headers = HashMap<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }
            val method = requestLine.split(" ").firstOrNull().orEmpty()
            val out = s.getOutputStream()

            if (method.equals("HEAD", ignoreCase = true)) {
                writeHeaders(out, 200, payload.size.toLong(), null)
                out.flush()
                return@use
            }

            val range = headers["range"]
            if (range != null && range.startsWith("bytes=")) {
                rangeRequests.incrementAndGet()
                val current = inFlight.incrementAndGet()
                maxInFlight.accumulateAndGet(current) { a, b -> maxOf(a, b) }
                try {
                    val spec = range.removePrefix("bytes=").split("-")
                    val start = spec[0].trim().toIntOrNull() ?: 0
                    val requestedEnd = spec.getOrNull(1)?.trim()?.toIntOrNull()
                    val last = minOf(requestedEnd ?: (payload.size - 1), payload.size - 1)
                    val slice = payload.copyOfRange(start, last + 1)
                    writeHeaders(out, 206, slice.size.toLong(), "bytes $start-$last/${payload.size}")
                    writeThrottled(out, slice)
                } finally {
                    inFlight.decrementAndGet()
                }
            } else {
                writeHeaders(out, 200, payload.size.toLong(), null)
                writeThrottled(out, payload)
            }
        }
    }

    /**
     * Caps each connection at roughly 4 MB/s. Without this a localhost download finishes on
     * one connection before aria2 has a reason to open the others, and the test would pass or
     * fail on timing rather than on behaviour.
     */
    private fun writeThrottled(out: OutputStream, bytes: ByteArray) {
        val chunk = 64 * 1024
        var offset = 0
        while (offset < bytes.size) {
            val length = minOf(chunk, bytes.size - offset)
            out.write(bytes, offset, length)
            out.flush()
            offset += length
            try {
                Thread.sleep(16)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
    }

    private fun writeHeaders(out: OutputStream, code: Int, length: Long, contentRange: String?) {
        val head = StringBuilder()
        head.append("HTTP/1.1 ").append(code).append(if (code == 206) " Partial Content" else " OK").append("\r\n")
        head.append("Content-Length: ").append(length).append("\r\n")
        head.append("Accept-Ranges: bytes\r\n")
        if (contentRange != null) head.append("Content-Range: ").append(contentRange).append("\r\n")
        head.append("Connection: close\r\n\r\n")
        out.write(head.toString().toByteArray(Charsets.ISO_8859_1))
    }

    fun stop() {
        running.set(false)
        runCatching { socket.close() }
        runCatching { pool.shutdownNow() }
    }
}
