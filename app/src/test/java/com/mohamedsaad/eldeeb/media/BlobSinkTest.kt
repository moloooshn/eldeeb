package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64
import kotlin.random.Random

/**
 * The page side cannot be run here, so this proves the half that can be: whatever order the
 * chunks arrive in, the bytes that land on disk are the bytes the page sent.
 */
class BlobSinkTest {

    private val chunk = 64 * 1024

    private fun source(size: Int): ByteArray = Random(7).nextBytes(size)

    private fun encode(bytes: ByteArray, from: Int, to: Int): String =
        Base64.getEncoder().encodeToString(bytes.copyOfRange(from, to))

    @Test
    fun chunksInOrderProduceTheSameBytes() {
        val src = source(1024 * 1024 + 123)
        val dir = createTempDir()
        val sink = BlobSink(File(dir, "a.bin"), src.size.toLong(), chunk)
        var index = 0
        var offset = 0
        while (offset < src.size) {
            val end = minOf(offset + chunk, src.size)
            assertTrue(sink.accept(index, encode(src, offset, end)))
            index++
            offset = end
        }
        assertEquals(src.size.toLong(), sink.receivedBytes)
        assertEquals(1f, sink.progress)
        val out = sink.finish()
        assertNotNull(out)
        assertTrue(out!!.readBytes().contentEquals(src))
        assertEquals(src.size, out.length().toInt())
        dir.deleteRecursively()
    }

    @Test
    fun outOfOrderAndAShortLastChunkStillProduceTheSameBytes() {
        val src = source(3 * 1024 * 1024 + 77)
        val dir = createTempDir()
        val sink = BlobSink(File(dir, "b.bin"), src.size.toLong(), chunk)
        val pieces = ArrayList<Pair<Int, String>>()
        var index = 0
        var offset = 0
        while (offset < src.size) {
            val end = minOf(offset + chunk, src.size)
            pieces += index to encode(src, offset, end)
            index++
            offset = end
        }
        // reverse order, then repeat one chunk
        pieces.reversed().forEach { (i, b64) -> assertTrue(sink.accept(i, b64)) }
        assertTrue(!sink.accept(0, pieces.first().second)) // duplicate is refused
        assertEquals(src.size.toLong(), sink.receivedBytes)
        val out = sink.finish()
        assertNotNull(out)
        assertTrue(out!!.readBytes().contentEquals(src))
        dir.deleteRecursively()
    }

    @Test
    fun cancelLeavesNoFileBehind() {
        val src = source(256 * 1024)
        val dir = createTempDir()
        val sink = BlobSink(File(dir, "c.bin"), src.size.toLong(), chunk)
        assertTrue(sink.accept(0, encode(src, 0, chunk)))
        sink.cancel()
        assertNull(sink.finish())
        assertTrue(dir.listFiles().orEmpty().isEmpty())
        dir.deleteRecursively()
    }

    @Test
    fun progressCountsEachOffsetOnce() {
        val src = source(2 * chunk)
        val dir = createTempDir()
        val sink = BlobSink(File(dir, "d.bin"), src.size.toLong(), chunk)
        assertTrue(sink.accept(0, encode(src, 0, chunk)))
        assertEquals(0.5f, sink.progress)
        assertTrue(!sink.accept(0, encode(src, 0, chunk)))
        assertEquals(0.5f, sink.progress)
        sink.cancel()
        dir.deleteRecursively()
    }
}
