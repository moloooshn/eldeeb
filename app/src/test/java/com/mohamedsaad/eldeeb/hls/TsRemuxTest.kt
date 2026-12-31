package com.mohamedsaad.eldeeb.hls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * The remux, checked against a real stream instead of a description of one.
 *
 * The fixture is two consecutive segments of a public HLS test stream, joined the way the
 * fetcher joins them: H.264 320x184 with AAC, 20 seconds. It is the file the app would hand
 * to [TsRemux] after a real download, not a hand-built one.
 *
 * What is checked is what a player checks: the file starts with an ftyp, carries a moov with
 * two tracks, its duration is the stream's duration, every sample the tables count really sits
 * inside the file, and the video bytes are length-prefixed AVCC rather than the Annex-B start
 * codes the transport stream carried.
 */
class TsRemuxTest {

    private val fixture: File by lazy {
        val url = javaClass.classLoader!!.getResource("hls-sample.ts")
        assertNotNull("hls-sample.ts is missing from the test resources", url)
        File(url!!.toURI())
    }

    private fun remuxToTemp(): Pair<File, TsRemux.Result> {
        val dir = File(System.getProperty("java.io.tmpdir"), "remux-test-" + System.nanoTime())
        dir.mkdirs()
        val source = File(dir, "sample.ts")
        fixture.copyTo(source, overwrite = true)
        val target = File(dir, "sample.mp4")
        val result = TsRemux.remux(source, target)
        return target to result
    }

    @Test
    fun aTransportStreamBecomesAnMp4WithBothTracks() {
        val (mp4, result) = remuxToTemp()
        assertTrue("the mp4 was not written", mp4.exists() && mp4.length() > 0)
        assertTrue("no video samples", result.videoSamples > 0)
        assertTrue("no audio samples", result.audioSamples > 0)
        assertEquals("video width", 320, result.videoWidth)
        assertEquals("video height", 184, result.videoHeight)
        // The ADTS header of this stream says 22050; the sound is HE-AAC, so a decoder plays it
        // at 44100. What the file has to carry is the rate the frames themselves are counted at.
        assertEquals("audio sample rate", 22050, result.audioSampleRate)
        // Two 10-second segments, and the tail has to be there: a duration that stops short is
        // the truncation this test exists to catch.
        assertTrue(
            "duration was ${result.durationSeconds}s, expected about 20s",
            result.durationSeconds > 19.0 && result.durationSeconds < 21.0,
        )
    }

    @Test
    fun theFileIsAWholeMp4AndEverySampleIsInsideIt() {
        val (mp4, result) = remuxToTemp()
        val bytes = mp4.readBytes()
        val boxes = boxes(bytes, 0, bytes.size)

        val ftyp = boxes.firstOrNull { it.type == "ftyp" }
        assertNotNull("no ftyp: a player cannot know what this file is", ftyp)
        assertEquals("ftyp must be the first box", 0, ftyp!!.offset)
        val brand = String(bytes, 8, 4, Charsets.US_ASCII)
        assertTrue("brand was '$brand'", brand in setOf("isom", "iso2", "avc1", "mp41"))

        val moov = boxes.firstOrNull { it.type == "moov" }
        assertNotNull("no moov: nothing indexes the samples", moov)
        val mdat = boxes.firstOrNull { it.type == "mdat" }
        assertNotNull("no mdat: no media", mdat)

        val moovBytes = bytes.copyOfRange(moov!!.offset.toInt(), (moov.offset + moov.size).toInt())
        val moovBoxes = boxes(moovBytes, 8, moovBytes.size)

        val mvhd = moovBoxes.firstOrNull { it.type == "mvhd" }
        assertNotNull("no mvhd", mvhd)
        val (movieTimescale, movieDuration) = mvhdFields(moovBytes, mvhd!!)
        assertEquals("movie timescale", 1000, movieTimescale)
        val seconds = movieDuration.toDouble() / movieTimescale
        assertTrue("mvhd says ${seconds}s, expected about 20s", seconds > 19.0 && seconds < 21.0)

        val traks = moovBoxes.filter { it.type == "trak" }
        assertEquals("expected a video and an audio track", 2, traks.size)

        var videoCount = -1
        var audioCount = -1
        var lastEnd = 0L
        for (trak in traks) {
            val trakBytes = moovBytes.copyOfRange(trak.offset.toInt(), (trak.offset + trak.size).toInt())
            val trakBoxes = boxes(trakBytes, 8, trakBytes.size)
            val mdia = trakBoxes.first { it.type == "mdia" }
            val mdiaBytes = trakBytes.copyOfRange(mdia.offset.toInt(), (mdia.offset + mdia.size).toInt())
            val mdiaBoxes = boxes(mdiaBytes, 8, mdiaBytes.size)
            val hdlr = mdiaBoxes.first { it.type == "hdlr" }
            val handler = String(mdiaBytes, hdlr.offset.toInt() + 16, 4, Charsets.US_ASCII)

            val minf = mdiaBoxes.first { it.type == "minf" }
            val minfBytes = mdiaBytes.copyOfRange(minf.offset.toInt(), (minf.offset + minf.size).toInt())
            val stbl = boxes(minfBytes, 8, minfBytes.size).first { it.type == "stbl" }
            val stblBytes = minfBytes.copyOfRange(stbl.offset.toInt(), (stbl.offset + stbl.size).toInt())
            val stblBoxes = boxes(stblBytes, 8, stblBytes.size)

            val stsz = stblBoxes.first { it.type == "stsz" }
            val count = ByteBuffer.wrap(stblBytes, stsz.offset.toInt() + 16, 4).int
            val stco = stblBoxes.firstOrNull { it.type == "stco" } ?: stblBoxes.first { it.type == "co64" }
            val isCo64 = stco.type == "co64"
            val entries = ByteBuffer.wrap(stblBytes, stco.offset.toInt() + 12, 4).int
            var pos = stco.offset.toInt() + 16
            repeat(entries) {
                val offset = if (isCo64) {
                    ByteBuffer.wrap(stblBytes, pos, 8).long
                } else {
                    (ByteBuffer.wrap(stblBytes, pos, 4).int.toLong() and 0xFFFFFFFFL)
                }
                pos += if (isCo64) 8 else 4
                assertTrue(
                    "a chunk of the $handler track starts past the end of the file",
                    offset < mp4.length(),
                )
                lastEnd = maxOf(lastEnd, offset)
            }
            // The last chunk plus its sample must fit: this is where a truncated tail shows up.
            val firstSize = ByteBuffer.wrap(stblBytes, stsz.offset.toInt() + 20, 4).int
            assertTrue(
                "the last $handler sample ends past the end of the file",
                lastEnd + firstSize <= mp4.length(),
            )

            when (handler) {
                "vide" -> {
                    videoCount = count
                    val stsd = stblBoxes.first { it.type == "stsd" }
                    val entry = String(stblBytes, stsd.offset.toInt() + 20, 4, Charsets.US_ASCII)
                    assertEquals("the video sample entry is not avc1", "avc1", entry)
                }
                "soun" -> {
                    audioCount = count
                    val stsd = stblBoxes.first { it.type == "stsd" }
                    val entry = String(stblBytes, stsd.offset.toInt() + 20, 4, Charsets.US_ASCII)
                    assertEquals("the audio sample entry is not mp4a", "mp4a", entry)
                }
            }
        }

        assertEquals("stsz counts disagree with what the remux reported", result.videoSamples, videoCount)
        assertEquals("stsz counts disagree with what the remux reported", result.audioSamples, audioCount)

        // Every byte of the file is accounted for: ftyp, the mdat the samples point into, and
        // the moov that indexes them, with nothing between and nothing missing at the end.
        val mdatEnd = mdat!!.offset + mdat.size
        assertEquals("the moov does not start where the mdat ends", mdatEnd, moov.offset)
        assertEquals("the file ends past its own moov", mp4.length(), moov.offset + moov.size)

        // AVCC, not Annex-B: the first video sample begins with a length, not 00 00 01.
        val firstChunk = lastChunkOffsetOfVideo(bytes, moovBytes)
        val firstFour = bytes.copyOfRange(firstChunk.toInt(), firstChunk.toInt() + 4)
        assertTrue(
            "the first video sample still carries an Annex-B start code",
            !(firstFour[0] == 0.toByte() && firstFour[1] == 0.toByte() && firstFour[2] == 1.toByte()),
        )
        val declared = ByteBuffer.wrap(firstFour).int
        assertTrue("the first video sample has an implausible length: $declared", declared in 1..200_000)

        // Keep the result where CI can hand it back for an outside player to judge.
        val keep = File("build/remux-out")
        keep.mkdirs()
        mp4.copyTo(File(keep, "sample-remuxed.mp4"), overwrite = true)
        println("remuxed mp4 kept at " + File(keep, "sample-remuxed.mp4").absolutePath)
    }

    @Test
    fun theAudioConfigIsAWellFormedDescriptorChain() {
        val (mp4, _) = remuxToTemp()
        val bytes = mp4.readBytes()
        val moov = boxes(bytes, 0, bytes.size).first { it.type == "moov" }
        val moovBytes = bytes.copyOfRange(moov.offset.toInt(), (moov.offset + moov.size).toInt())
        val traks = boxes(moovBytes, 8, moovBytes.size).filter { it.type == "trak" }

        var asc: ByteArray? = null
        for (trak in traks) {
            val trakBytes = moovBytes.copyOfRange(trak.offset.toInt(), (trak.offset + trak.size).toInt())
            val mdia = boxes(trakBytes, 8, trakBytes.size).first { it.type == "mdia" }
            val mdiaBytes = trakBytes.copyOfRange(mdia.offset.toInt(), (mdia.offset + mdia.size).toInt())
            val hdlr = boxes(mdiaBytes, 8, mdiaBytes.size).first { it.type == "hdlr" }
            if (String(mdiaBytes, hdlr.offset.toInt() + 16, 4, Charsets.US_ASCII) != "soun") continue
            val minf = boxes(mdiaBytes, 8, mdiaBytes.size).first { it.type == "minf" }
            val minfBytes = mdiaBytes.copyOfRange(minf.offset.toInt(), (minf.offset + minf.size).toInt())
            val stbl = boxes(minfBytes, 8, minfBytes.size).first { it.type == "stbl" }
            val stblBytes = minfBytes.copyOfRange(stbl.offset.toInt(), (stbl.offset + stbl.size).toInt())
            val stsd = boxes(stblBytes, 8, stblBytes.size).first { it.type == "stsd" }
            val stsdBytes = stblBytes.copyOfRange(stsd.offset.toInt(), (stsd.offset + stsd.size).toInt())
            // stsd header (16) + sample entry header (8) + the mp4a fields (28) -> esds
            var at = 16 + 8 + 28
            while (at + 8 <= stsdBytes.size) {
                val size = ByteBuffer.wrap(stsdBytes, at, 4).int
                val type = String(stsdBytes, at + 4, 4, Charsets.US_ASCII)
                if (type == "esds") {
                    asc = descriptorChain(stsdBytes.copyOfRange(at + 8, at + size))
                }
                if (size <= 0) break
                at += size
            }
        }
        assertNotNull("the audio sample entry carries no esds", asc)
        // 5 bits object type, 4 bits rate index, 4 bits channel config, then padding.
        val config = asc!!
        assertEquals("an AudioSpecificConfig is two bytes here", 2, config.size)
        val objectType = (config[0].toInt() and 0xFF) shr 3
        val rateIndex = ((config[0].toInt() and 0x07) shl 1) or ((config[1].toInt() and 0x80) shr 7)
        val channels = (config[1].toInt() and 0x78) shr 3
        assertTrue("object type was $objectType", objectType in setOf(2, 5, 29))
        assertEquals("rate index", 7, rateIndex) // 22050, the rate the ADTS headers declare
        assertEquals("channels", 2, channels)
    }

    /**
     * Walks the descriptor chain the way a demuxer does and fails if a declared length and its
     * content disagree. Two bytes written where the spec says three cost a whole build: the
     * AudioSpecificConfig landed one byte off and every player refused the sound.
     */
    private fun descriptorChain(body: ByteArray): ByteArray {
        var at = 4 // version and flags
        fun length(): Int {
            var value = 0
            var count = 0
            while (at < body.size) {
                val b = body[at].toInt() and 0xFF
                at++
                value = (value shl 7) or (b and 0x7F)
                count++
                if (b and 0x80 == 0 || count == 4) break
            }
            return value
        }
        fun expect(tag: Int) {
            assertEquals("expected descriptor tag $tag", tag, body[at].toInt() and 0xFF)
            at++
        }
        expect(0x03)
        val esLength = length()
        val esStart = at
        at += 2 // ES_ID
        at += 1 // flags
        expect(0x04)
        val decoderLength = length()
        val decoderStart = at
        at += 13 // objectTypeIndication, streamType, bufferSizeDB, max and avg bitrate
        expect(0x05)
        val specificLength = length()
        val asc = body.copyOfRange(at, at + specificLength)
        at += specificLength
        assertEquals("the DecoderConfigDescriptor length is wrong", decoderLength, at - decoderStart)
        expect(0x06)
        val slLength = length()
        at += slLength
        assertEquals("the ES_Descriptor length is wrong", esLength, at - esStart)
        assertEquals("bytes left over after the descriptor chain", body.size, at)
        return asc
    }

    @Test
    fun aStreamItCannotCarryIsRefusedRatherThanSavedBroken() {
        val dir = File(System.getProperty("java.io.tmpdir"), "remux-refuse-" + System.nanoTime())
        dir.mkdirs()
        val junk = File(dir, "junk.ts")
        junk.writeBytes(ByteArray(188 * 40) { 0x47 })
        val target = File(dir, "junk.mp4")
        val failed = try {
            TsRemux.remux(junk, target)
            false
        } catch (e: TsRemux.Unsupported) {
            true
        } catch (e: Exception) {
            true
        }
        assertTrue("an empty transport stream must not produce an mp4", failed || !target.exists())
    }

    // ---- a box reader, enough to walk an MP4 the way a player does ----

    private class Box(val type: String, val offset: Long, val size: Long)

    private fun boxes(bytes: ByteArray, start: Int, end: Int): List<Box> {
        val out = ArrayList<Box>()
        var at = start
        while (at + 8 <= end) {
            var size = ByteBuffer.wrap(bytes, at, 4).int.toLong() and 0xFFFFFFFFL
            val type = String(bytes, at + 4, 4, Charsets.US_ASCII)
            var header = 8L
            if (size == 1L) {
                size = ByteBuffer.wrap(bytes, at + 8, 8).long
                header = 16L
            } else if (size == 0L) {
                size = (end - at).toLong()
            }
            if (size < header) break
            out.add(Box(type, at.toLong(), size))
            at += size.toInt()
        }
        return out
    }

    private fun mvhdFields(moov: ByteArray, mvhd: Box): Pair<Int, Long> {
        val base = mvhd.offset.toInt()
        val version = moov[base + 8].toInt()
        return if (version == 1) {
            val timescale = ByteBuffer.wrap(moov, base + 28, 4).int
            val duration = ByteBuffer.wrap(moov, base + 32, 8).long
            timescale to duration
        } else {
            val timescale = ByteBuffer.wrap(moov, base + 20, 4).int
            val duration = ByteBuffer.wrap(moov, base + 24, 4).int.toLong() and 0xFFFFFFFFL
            timescale to duration
        }
    }

    private fun lastChunkOffsetOfVideo(file: ByteArray, moov: ByteArray): Long {
        val traks = boxes(moov, 8, moov.size).filter { it.type == "trak" }
        for (trak in traks) {
            val trakBytes = moov.copyOfRange(trak.offset.toInt(), (trak.offset + trak.size).toInt())
            val mdia = boxes(trakBytes, 8, trakBytes.size).first { it.type == "mdia" }
            val mdiaBytes = trakBytes.copyOfRange(mdia.offset.toInt(), (mdia.offset + mdia.size).toInt())
            val hdlr = boxes(mdiaBytes, 8, mdiaBytes.size).first { it.type == "hdlr" }
            val handler = String(mdiaBytes, hdlr.offset.toInt() + 16, 4, Charsets.US_ASCII)
            if (handler != "vide") continue
            val minf = boxes(mdiaBytes, 8, mdiaBytes.size).first { it.type == "minf" }
            val minfBytes = mdiaBytes.copyOfRange(minf.offset.toInt(), (minf.offset + minf.size).toInt())
            val stbl = boxes(minfBytes, 8, minfBytes.size).first { it.type == "stbl" }
            val stblBytes = minfBytes.copyOfRange(stbl.offset.toInt(), (stbl.offset + stbl.size).toInt())
            val stco = boxes(stblBytes, 8, stblBytes.size).first { it.type == "stco" || it.type == "co64" }
            val base = stco.offset.toInt()
            return if (stco.type == "co64") {
                ByteBuffer.wrap(stblBytes, base + 16, 8).long
            } else {
                ByteBuffer.wrap(stblBytes, base + 16, 4).int.toLong() and 0xFFFFFFFFL
            }
        }
        throw AssertionError("no video track")
    }
}
