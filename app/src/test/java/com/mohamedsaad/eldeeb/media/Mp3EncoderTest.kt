package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Proves the jump3r wiring on the JVM: real frames out, parseable end to end, right length.
 * The Android side (MediaCodec decode feeding this) cannot run here and is covered by the
 * device run instead.
 */
class Mp3EncoderTest {

    private val sampleRate = 44100
    private val seconds = 2.0

    private fun tone(channels: Int, hz: Double = 440.0): Pair<ShortArray, Int> {
        val frames = (sampleRate * seconds).toInt()
        val pcm = ShortArray(frames * channels)
        for (i in 0 until frames) {
            val v = (sin(2 * PI * hz * i / sampleRate) * 20000).toInt().toShort()
            for (c in 0 until channels) pcm[i * channels + c] = v
        }
        return pcm to frames
    }

    private class Frame(val length: Int, val samples: Int, val sampleRate: Int)

    private fun parse(buf: ByteArray, from: Int): Frame? {
        if (from + 4 > buf.size) return null
        val b0 = buf[from].toInt() and 0xFF
        val b1 = buf[from + 1].toInt() and 0xFF
        val b2 = buf[from + 2].toInt() and 0xFF
        if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return null
        val version = (b1 shr 3) and 0x3      // 3 = MPEG1, 2 = MPEG2, 0 = MPEG2.5
        val layer = (b1 shr 1) and 0x3        // 1 = Layer III
        val bitrateIdx = (b2 shr 4) and 0xF
        val rateIdx = (b2 shr 2) and 0x3
        val padding = (b2 shr 1) and 0x1
        if (layer != 1 || bitrateIdx == 0 || bitrateIdx == 0xF || rateIdx == 3) return null
        val rates = when (version) {
            3 -> intArrayOf(44100, 48000, 32000)
            2 -> intArrayOf(22050, 24000, 16000)
            else -> intArrayOf(11025, 12000, 8000)
        }
        val kbps = if (version == 3) {
            intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        } else {
            intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        }
        val rate = rates[rateIdx]
        val samples = if (version == 3) 1152 else 576
        val length = if (version == 3) {
            144 * kbps[bitrateIdx] * 1000 / rate + padding
        } else {
            72 * kbps[bitrateIdx] * 1000 / rate + padding
        }
        return Frame(length, samples, rate)
    }

    private fun encodePcm(pcm: ShortArray, frames: Int, channels: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val enc = Mp3Encoder(sampleRate, channels)
        var pos = 0
        val block = 1152
        while (pos < frames) {
            val n = minOf(block, frames - pos)
            val slice = ShortArray(n * channels)
            System.arraycopy(pcm, pos * channels, slice, 0, n * channels)
            enc.encode(slice, n, out)
            pos += n
        }
        enc.flush(out)
        return out.toByteArray()
    }

    private fun encodeTone(channels: Int): ByteArray {
        val (pcm, frames) = tone(channels)
        return encodePcm(pcm, frames, channels)
    }

    /**
     * The trap this caught once: int samples must be left-justified in 32 bits, or every frame
     * is a valid, correctly sized, completely silent frame. Silence and a 440 Hz tone must not
     * come out the same.
     */
    @Test
    fun aToneIsNotEncodedAsSilence() {
        val (pcm, frames) = tone(2)
        val tone = encodePcm(pcm, frames, 2)
        val silence = encodePcm(ShortArray(frames * 2), frames, 2)
        val n = minOf(tone.size, silence.size)
        assertTrue("both encoded", n > 1000)
        var diff = 0
        for (i in 0 until n) if (tone[i] != silence[i]) diff++
        assertTrue("bytes differing from silence: $diff of $n", diff > n / 20)
    }

    @Test
    fun encodesAParseableMp3OfTheRightLength_stereo() {
        val bytes = encodeTone(2)
        assertTrue("no bytes", bytes.size > 1000)
        // Frames, not a tag: the file starts with a frame sync.
        assertEquals(0xFF, bytes[0].toInt() and 0xFF)
        assertEquals(0xE0, bytes[1].toInt() and 0xE0)

        var pos = 0
        var frameCount = 0
        var duration = 0.0
        var rate = 0
        while (pos < bytes.size) {
            val f = parse(bytes, pos) ?: break
            frameCount++
            duration += f.samples.toDouble() / f.sampleRate
            rate = f.sampleRate
            pos += f.length
        }
        assertTrue("frames parsed: $frameCount", frameCount > 50)
        assertEquals("all bytes are frames", bytes.size, pos)
        assertEquals(44100, rate)
        assertTrue("duration $duration", abs(duration - seconds) <= 1.0)
        // ~128 kbit/s stereo for two seconds, with a little encoder padding.
        val expected = 128 * 1000 / 8 * seconds
        assertTrue("size ${bytes.size} vs $expected", bytes.size > expected * 0.75)
        assertTrue("size ${bytes.size} vs $expected", bytes.size < expected * 1.25)
        // Not a stream of silence: plenty of non-zero bytes.
        assertTrue(bytes.count { it.toInt() != 0 } > bytes.size / 4)
    }

    @Test
    fun encodesAParseableMp3_mono() {
        val bytes = encodeTone(1)
        assertTrue(bytes.size > 1000)
        var pos = 0
        var duration = 0.0
        while (pos < bytes.size) {
            val f = parse(bytes, pos) ?: break
            duration += f.samples.toDouble() / f.sampleRate
            pos += f.length
        }
        assertEquals(bytes.size, pos)
        assertTrue("duration $duration", abs(duration - seconds) <= 1.0)
    }

    @Test
    fun looksLikeMp3_acceptsFramesAndTags_rejectsM4a() {
        val mp3 = encodeTone(2)
        assertTrue(Mp3Encoder.looksLikeMp3(mp3.copyOfRange(0, 8)))
        assertTrue(Mp3Encoder.looksLikeMp3(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0)))
        // An m4a head, as TikTok serves it: size then 'ftyp'.
        val m4a = byteArrayOf(0, 0, 0, 0x20, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte())
        assertFalse(Mp3Encoder.looksLikeMp3(m4a))
        assertFalse(Mp3Encoder.looksLikeMp3(ByteArray(0)))
    }
}
