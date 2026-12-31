package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

/**
 * Real music, not a tone: 42 s of the AAC track from the user's own second TikTok link,
 * decoded to PCM by ffmpeg and pushed through the same encoder the app uses. Skipped when the
 * fixture is absent so the suite still runs anywhere.
 */
class Mp3RealAudioTest {

    private val sampleRate = 44100
    private val channels = 2

    @Test
    fun encodesRealAacAudio() {
        val pcmFile = File("/tmp/mp3proof/pcm.raw")
        assumeTrue("no real-audio fixture", pcmFile.exists())
        val raw = pcmFile.readBytes()
        val frames = raw.size / (2 * channels)
        val sourceSeconds = frames.toDouble() / sampleRate

        val out = ByteArrayOutputStream()
        val enc = Mp3Encoder(sampleRate, channels)
        val block = 1152
        var pos = 0
        var peak = 0
        while (pos < frames) {
            val n = minOf(block, frames - pos)
            val slice = ShortArray(n * channels)
            var i = 0
            while (i < n * channels) {
                val lo = raw[(pos * channels + i) * 2].toInt() and 0xFF
                val hi = raw[(pos * channels + i) * 2 + 1].toInt()
                val v = ((hi shl 8) or lo).toShort()
                slice[i] = v
                val a = kotlin.math.abs(v.toInt())
                if (a > peak) peak = a
                i++
            }
            enc.encode(slice, n, out)
            pos += n
        }
        enc.flush(out)
        val mp3 = out.toByteArray()
        File("/tmp/mp3proof/out.mp3").writeBytes(mp3)

        assertTrue("peak $peak", peak > 1000)
        assertTrue("no bytes", mp3.size > 100_000)
        assertEquals(0xFF, mp3[0].toInt() and 0xFF)
        assertEquals(0xE0, mp3[1].toInt() and 0xE0)

        var p = 0
        var frameCount = 0
        var duration = 0.0
        while (p + 4 <= mp3.size) {
            val b1 = mp3[p + 1].toInt() and 0xFF
            val b2 = mp3[p + 2].toInt() and 0xFF
            if ((mp3[p].toInt() and 0xFF) != 0xFF || (b1 and 0xE0) != 0xE0) break
            val version = (b1 shr 3) and 0x3
            val bitrateIdx = (b2 shr 4) and 0xF
            val rateIdx = (b2 shr 2) and 0x3
            val padding = (b2 shr 1) and 0x1
            if (bitrateIdx == 0 || bitrateIdx == 0xF || rateIdx == 3) break
            val rate = intArrayOf(44100, 48000, 32000)[rateIdx]
            val kbps = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)[bitrateIdx]
            val samples = if (version == 3) 1152 else 576
            val length = if (version == 3) 144 * kbps * 1000 / rate + padding else 72 * kbps * 1000 / rate + padding
            frameCount++
            duration += samples.toDouble() / rate
            p += length
        }
        assertTrue("frames $frameCount", frameCount > 1000)
        assertEquals("every byte is a frame", mp3.size, p)
        assertTrue(
            "duration $duration vs source $sourceSeconds",
            abs(duration - sourceSeconds) <= 1.0,
        )
        println("real audio: source ${"%.2f".format(sourceSeconds)}s -> mp3 ${"%.2f".format(duration)}s, " +
            "${mp3.size} bytes, $frameCount frames, peak $peak")
    }
}
