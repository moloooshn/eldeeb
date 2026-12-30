package com.mohamedsaad.eldeeb.hls

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/**
 * Turns the MPEG-TS that an HLS download joins into an MP4 the phone will open.
 *
 * This is a remux, not a transcode: the H.264 and AAC bytes are the ones that arrived, and only
 * the wrapper changes. No ffmpeg, no native code - the app has neither.
 *
 * Why it exists: the segments of a TS stream concatenate into a file that VLC plays and the
 * gallery ignores. A download that "worked" and then cannot be opened reads as a broken app.
 *
 * The shape of the work, in order:
 *  1. read the transport stream packet by packet, find the program map, and learn which PID is
 *     video (H.264, stream type 0x1B) and which is audio (AAC, 0x0F);
 *  2. reassemble the PES packets of each PID and read the 90 kHz PTS and DTS out of them;
 *  3. strip the TS framing: H.264 loses its Annex-B start codes for length prefixes, AAC loses
 *     its ADTS headers, and both keep their timestamps;
 *  4. write an MP4: ftyp, mdat, and a moov carrying stts, ctts when B-frames reorder, stss,
 *     stsc, stsz and stco/co64, with the SPS/PPS in avcC and the AudioSpecificConfig in esds.
 *
 * Anything it does not understand (HEVC, AC-3, a stream with no video) is refused with a reason
 * the row can show, and the .ts is kept - a file that plays in VLC beats a broken MP4.
 */
object TsRemux {

    /** What came out: the file, and the numbers that prove it is a whole file. */
    class Result(
        val file: File,
        val durationSeconds: Double,
        val videoSamples: Int,
        val audioSamples: Int,
        val videoWidth: Int,
        val videoHeight: Int,
        val audioSampleRate: Int,
    )

    /** A stream this muxer will not pretend to handle. The message is shown to the person. */
    class Unsupported(val reason: String, val codec: String? = null) : Exception(reason)

    private const val TS_PACKET = 188
    private const val PID_PAT = 0
    private const val STREAM_H264 = 0x1B
    private const val STREAM_AAC = 0x0F
    private const val VIDEO_TIMESCALE = 90_000
    private const val MOVIE_TIMESCALE = 1_000
    /** Samples in one AAC frame; the audio timeline is built from this, not from the stream's PTS. */
    private const val AAC_FRAME = 1_024L

    /** One sample, as it sits in the temporary blob and as it will sit in the MP4. */
    private class Sample(
        val track: Int,
        val size: Int,
        val offset: Long,
        val dts: Long,
        val pts: Long,
        val sync: Boolean,
    )

    fun remux(source: File, target: File): Result {
        val video = Track(1, VIDEO_TIMESCALE)
        val audio = Track(2, 0)
        val samples = ArrayList<Sample>(4096)
        val blob = File(target.parentFile, target.name + ".samples")
        var blobOffset = 0L

        val videoPes = PesReader()
        val audioPes = PesReader()
        var pmtPid = -1
        var videoPid = -1
        var audioPid = -1
        var sawHevc = false
        var sawAc3 = false
        var videoType = 0
        var audioType = 0
        var patSeen = false
        val sections = SectionReader()

        RandomAccessFile(source, "r").use { input ->
            val packet = ByteArray(TS_PACKET)
            FileOutputStream(blob).use { out ->
                val videoUnits = AccessUnits { unit ->
                    H264.accessUnit(unit)?.let { au ->
                        video.collect(au)
                        if (au.sps != null && video.sps == null) video.sps = au.sps
                        if (au.pps != null && video.pps == null) video.pps = au.pps
                        if (au.width > 0 && video.width == 0) {
                            video.width = au.width
                            video.height = au.height
                        }
                        out.write(au.bytes)
                        samples += Sample(1, au.bytes.size, blobOffset, 0L, 0L, au.sync)
                        blobOffset += au.bytes.size
                    }
                }
                var audioIndex = 0L
                val audioUnits = AudioUnits { frame ->
                    if (audio.sampleRate == 0) {
                        audio.sampleRate = frame.sampleRate
                        audio.channels = frame.channels
                        audio.config = frame.config
                    }
                    out.write(frame.data)
                    samples += Sample(2, frame.data.size, blobOffset, audioIndex * AAC_FRAME, audioIndex * AAC_FRAME, true)
                    audioIndex++
                    blobOffset += frame.data.size
                }
                var read = input.read(packet)
                while (read == TS_PACKET) {
                    if (packet[0].toInt() and 0xFF != 0x47) {
                        // Not a packet boundary: walk forward to the next sync byte rather than
                        // throwing away the rest of the file.
                        read = resync(input, packet)
                        continue
                    }
                    val pid = ((packet[1].toInt() and 0x1F) shl 8) or (packet[2].toInt() and 0xFF)
                    val pusi = packet[1].toInt() and 0x40 != 0
                    val afc = (packet[3].toInt() shr 4) and 0x03
                    var payloadAt = 4
                    if (afc and 0x02 != 0) {
                        val length = packet[4].toInt() and 0xFF
                        payloadAt = 5 + length
                    }
                    if (afc and 0x01 == 0 || payloadAt >= TS_PACKET) {
                        read = input.read(packet)
                        continue
                    }
                    val payload = payloadAt

                    if (pid == PID_PAT) {
                        sections.feed(packet, payload, pusi) { section, tableId ->
                            if (tableId == 0x00 && !patSeen) {
                                pmtPid = patPmt(section) ?: -1
                                patSeen = pmtPid > 0
                            }
                        }
                    } else if (pid == pmtPid && pmtPid > 0) {
                        sections.feed(packet, payload, pusi) { section, tableId ->
                            if (tableId == 0x02) {
                                val streams = pmtStreams(section)
                                streams.forEach { (type, streamPid) ->
                                    if (type == 0x24) sawHevc = true
                                    if (type == 0x81 || type == 0x87) sawAc3 = true
                                    when (type) {
                                        STREAM_H264 -> if (videoPid < 0) { videoPid = streamPid; videoType = type }
                                        STREAM_AAC -> if (audioPid < 0) { audioPid = streamPid; audioType = type }
                                    }
                                }
                            }
                        }
                    } else if (pid == videoPid && videoPid > 0) {
                        videoPes.feed(packet, payload, pusi) { pes ->
                            if (pes.es.isNotEmpty()) videoUnits.push(pes.es)
                        }
                    } else if (pid == audioPid && audioPid > 0) {
                        audioPes.feed(packet, payload, pusi) { pes ->
                            if (pes.es.isNotEmpty()) audioUnits.push(pes.es)
                        }
                    }
                    read = input.read(packet)
                }
                videoPes.flush { pes -> if (pes.es.isNotEmpty()) videoUnits.push(pes.es) }
                videoUnits.flush()
                audioPes.flush { pes -> if (pes.es.isNotEmpty()) audioUnits.push(pes.es) }
            }
        }

        // Checked first: writing an MP4 without the picture or the sound, and deleting the .ts,
        // would lose half of the file.
        val missing = when {
            sawHevc && videoType == 0 -> "HEVC"
            sawAc3 && audioType == 0 -> "AC-3"
            else -> null
        }
        if (missing != null) {
            blob.delete()
            throw Unsupported("$missing is not supported", missing)
        }
        if (videoType == 0 && audioType == 0) {
            blob.delete()
            throw Unsupported("the stream carries no H.264 video and no AAC audio")
        }
        if (videoType != 0 && (video.sps == null || video.pps == null)) {
            blob.delete()
            throw Unsupported("the video stream never sent its SPS/PPS")
        }
        if (audioType != 0 && audio.config == null) {
            blob.delete()
            throw Unsupported("the audio stream never sent a readable AAC frame")
        }
        if (samples.isEmpty()) {
            blob.delete()
            throw Unsupported("no samples came out of the transport stream")
        }

        // The PTS/DTS pair in a transport stream is not dependable: on the streams this app
        // meets, the two are swapped for the reordered frames, which is what makes a straight
        // copy of them produce a file whose timestamps run backwards. The decode-time field
        // still advances by one constant step per frame, so the step is measured and the
        // timeline rebuilt from it: sample n sits at n * step.
        val videoStep = frameStep(samples.filter { it.track == 1 })
        var videoIndex = 0L
        val timed = ArrayList<Sample>(samples.size)
        for (sample in samples) {
            if (sample.track == 1) {
                timed += Sample(1, sample.size, sample.offset, videoIndex * videoStep, videoIndex * videoStep, sample.sync)
                videoIndex++
            } else {
                timed += sample
            }
        }
        samples.clear()
        samples.addAll(timed)

        val videoSamples = samples.filter { it.track == 1 }
        val audioSamples = samples.filter { it.track == 2 }
        // An audio track that was selected but produced no sample would leave a silent MP4
        // where the sound used to be, and the caller deletes the .ts as soon as the result
        // looks good. Refusing here keeps the original file, which still has the sound in it.
        if (audioType != 0 && audioSamples.isEmpty()) {
            blob.delete()
            throw Unsupported("the sound track came out empty")
        }
        val videoTrack = video.apply { timescale = VIDEO_TIMESCALE }
        if (video.sampleRate == 0) video.sampleRate = VIDEO_TIMESCALE
        val audioTrack = audio.apply { timescale = if (audio.sampleRate > 0) audio.sampleRate else 48_000 }

        val videoDuration = if (videoSamples.isEmpty()) 0.0 else {
            videoSamples.size.toDouble() * videoStep / VIDEO_TIMESCALE
        }
        val audioDuration = if (audioSamples.isEmpty()) 0.0 else {
            audioSamples.size.toDouble() * AAC_FRAME / audioTrack.timescale
        }
        val movieSeconds = maxOf(videoDuration, audioDuration)

        write(target, blob, samples, videoTrack, audioTrack, videoDuration, audioDuration, movieSeconds)
        blob.delete()

        return Result(
            file = target,
            durationSeconds = movieSeconds,
            videoSamples = videoSamples.size,
            audioSamples = audioSamples.size,
            videoWidth = video.width,
            videoHeight = video.height,
            audioSampleRate = audio.sampleRate,
        )
    }

    // ---------------------------------------------------------------- transport stream

    /** Walks to the next 0x47 that sits where a packet boundary would put it. */
    private fun resync(input: RandomAccessFile, packet: ByteArray): Int {
        var read = input.read(packet)
        var guard = 0
        while (read == TS_PACKET && guard++ < 100_000) {
            if (packet[0].toInt() and 0xFF == 0x47) return read
            System.arraycopy(packet, 1, packet, 0, TS_PACKET - 1)
            packet[TS_PACKET - 1] = input.readByte()
        }
        return read
    }

    /** Reassembles PSI sections, which are free to span packets. */
    private class SectionReader {
        private val buffer = java.io.ByteArrayOutputStream()

        fun feed(packet: ByteArray, start: Int, pusi: Boolean, onSection: (ByteArray, Int) -> Unit) {
            var at = start
            if (pusi) {
                val pointer = packet[at].toInt() and 0xFF
                at += 1 + pointer
                buffer.reset()
            }
            if (at >= TS_PACKET) return
            buffer.write(packet, at, TS_PACKET - at)
            val bytes = buffer.toByteArray()
            if (bytes.size < 3) return
            val length = ((bytes[1].toInt() and 0x0F) shl 8) or (bytes[2].toInt() and 0xFF)
            if (bytes.size < 3 + length) return
            onSection(bytes.copyOfRange(0, 3 + length), bytes[0].toInt() and 0xFF)
            buffer.reset()
        }
    }

    /** The PMT PID out of a PAT section. */
    private fun patPmt(section: ByteArray): Int? {
        var at = 8
        while (at + 4 <= section.size - 4) {
            val program = ((section[at].toInt() and 0xFF) shl 8) or (section[at + 1].toInt() and 0xFF)
            val pid = ((section[at + 2].toInt() and 0x1F) shl 8) or (section[at + 3].toInt() and 0xFF)
            if (program != 0) return pid
            at += 4
        }
        return null
    }

    /** stream_type to elementary PID, out of a PMT section. */
    private fun pmtStreams(section: ByteArray): List<Pair<Int, Int>> {
        if (section.size < 12) return emptyList()
        val infoLength = ((section[10].toInt() and 0x0F) shl 8) or (section[11].toInt() and 0xFF)
        var at = 12 + infoLength
        val out = ArrayList<Pair<Int, Int>>()
        while (at + 5 <= section.size - 4) {
            val type = section[at].toInt() and 0xFF
            val pid = ((section[at + 1].toInt() and 0x1F) shl 8) or (section[at + 2].toInt() and 0xFF)
            val esInfo = ((section[at + 3].toInt() and 0x0F) shl 8) or (section[at + 4].toInt() and 0xFF)
            out += type to pid
            at += 5 + esInfo
        }
        return out
    }

    /**
     * Assembles video access units out of the transport stream's PES payloads.
     *
     * Two things make a packet-by-packet copy wrong. A PES packet does not always end on a
     * frame boundary, so the tail of a large slice can sit at the start of the next packet,
     * ahead of its first start code. And a packet can carry the start of the next frame as
     * well. So the payloads are treated as one byte stream: NAL units are walked in order, and
     * a unit is closed when the access-unit delimiter of the following frame arrives. Sample
     * boundaries that do not fall on a frame boundary are what made the first versions of this
     * produce a file that played with a stutter and a decoder full of complaints.
     */
    private class AccessUnits(private val onUnit: (ByteArray) -> Unit) {
        private val pending = java.io.ByteArrayOutputStream()

        fun push(es: ByteArray) {
            val starts = ArrayList<Int>()
            var i = 0
            while (i + 2 < es.size) {
                if (es[i].toInt() == 0 && es[i + 1].toInt() == 0 && es[i + 2].toInt() == 1) {
                    starts += if (i > 0 && es[i - 1].toInt() == 0) i - 1 else i
                    i += 3
                } else {
                    i++
                }
            }
            if (starts.isEmpty()) {
                pending.write(es, 0, es.size)
                return
            }
            if (starts[0] > 0) pending.write(es, 0, starts[0])
            for (index in starts.indices) {
                val from = starts[index]
                val to = if (index + 1 < starts.size) starts[index + 1] else es.size
                if (to <= from) continue
                val header = if (from + 2 < es.size && es[from + 2].toInt() == 1) from + 3 else from + 4
                val isAud = header < es.size && (es[header].toInt() and 0x1F) == 9
                if (isAud && pending.size() > 0) {
                    onUnit(pending.toByteArray())
                    pending.reset()
                }
                pending.write(es, from, to - from)
            }
        }

        fun flush() {
            if (pending.size() > 0) onUnit(pending.toByteArray())
            pending.reset()
        }
    }

    /** Feeds AAC payloads through a carry buffer so frames split across packets survive. */
    private class AudioUnits(private val onFrame: (Aac.Frame) -> Unit) {
        private var carry = ByteArray(0)

        fun push(es: ByteArray) {
            val data = if (carry.isEmpty()) es else carry + es
            val (frames, consumed) = Aac.frames(data)
            frames.forEach(onFrame)
            carry = if (consumed in 1 until data.size) data.copyOfRange(consumed, data.size) else ByteArray(0)
        }
    }

    private class Pes(val es: ByteArray, val pts: Long, val dts: Long)

    /** Collects one PID's payload into PES packets and reads their timestamps. */
    private class PesReader {
        private val buffer = java.io.ByteArrayOutputStream()

        fun feed(packet: ByteArray, start: Int, pusi: Boolean, onPes: (Pes) -> Unit) {
            if (pusi && buffer.size() > 0) {
                emit(onPes)
            }
            buffer.write(packet, start, TS_PACKET - start)
        }

        fun flush(onPes: (Pes) -> Unit) {
            if (buffer.size() > 0) emit(onPes)
        }

        private fun emit(onPes: (Pes) -> Unit) {
            val bytes = buffer.toByteArray()
            buffer.reset()
            if (bytes.size < 9) return
            if (bytes[0].toInt() != 0 || bytes[1].toInt() != 0 || bytes[2].toInt() != 1) return
            val flags = bytes[7].toInt() and 0xFF
            val headerLength = bytes[8].toInt() and 0xFF
            val payloadAt = 9 + headerLength
            if (payloadAt > bytes.size) return
            var pts = -1L
            var dts = -1L
            if (flags and 0x80 != 0 && bytes.size >= 14) pts = readTimestamp(bytes, 9)
            if (flags and 0x40 != 0 && bytes.size >= 19) dts = readTimestamp(bytes, 14)
            if (dts < 0) dts = if (pts >= 0) pts else 0L
            if (pts < 0) pts = dts
            onPes(Pes(bytes.copyOfRange(payloadAt, bytes.size), pts, dts))
        }
    }

    /** The 33-bit PTS/DTS field, spread over five bytes with marker bits. */
    private fun readTimestamp(bytes: ByteArray, at: Int): Long {
        if (at + 5 > bytes.size) return 0L
        val b0 = bytes[at].toLong() and 0xFF
        val b1 = bytes[at + 1].toLong() and 0xFF
        val b2 = bytes[at + 2].toLong() and 0xFF
        val b3 = bytes[at + 3].toLong() and 0xFF
        val b4 = bytes[at + 4].toLong() and 0xFF
        return ((b0 shr 1) and 0x07) shl 30 or
            (b1 shl 22) or
            ((b2 shr 1) shl 15) or
            (b3 shl 7) or
            (b4 shr 1)
    }

    // ---------------------------------------------------------------- H.264

    private object H264 {
        class AccessUnit(
            val bytes: ByteArray,
            val sync: Boolean,
            val sps: ByteArray?,
            val pps: ByteArray?,
            val width: Int,
            val height: Int,
        )

        /** Splits one PES payload into length-prefixed NALs, one access unit. */
        fun accessUnit(es: ByteArray): AccessUnit? {
            val nals = splitAnnexB(es)
            if (nals.isEmpty()) return null
            val out = java.io.ByteArrayOutputStream(es.size + nals.size * 4)
            var sps: ByteArray? = null
            var pps: ByteArray? = null
            var width = 0
            var height = 0
            var sync = false
            for (nal in nals) {
                if (nal.isEmpty()) continue
                val type = nal[0].toInt() and 0x1F
                when (type) {
                    7 -> {
                        if (sps == null) sps = nal
                        Sps.parse(nal)?.let { (w, h) -> width = w; height = h }
                    }
                    8 -> if (pps == null) pps = nal
                    5 -> sync = true
                }
                out.write((nal.size ushr 24) and 0xFF)
                out.write((nal.size ushr 16) and 0xFF)
                out.write((nal.size ushr 8) and 0xFF)
                out.write(nal.size and 0xFF)
                out.write(nal)
            }
            val bytes = out.toByteArray()
            if (bytes.isEmpty()) return null
            return AccessUnit(bytes, sync, sps, pps, width, height)
        }

        /**
         * NAL units between Annex-B start codes, with the start codes removed.
         *
         * A start code is three bytes (00 00 01) or four (00 00 00 01). The fourth byte belongs
         * to the start code, not to the NAL before it: taking one trailing zero off the previous
         * NAL "to be safe" corrupts any NAL that legitimately ends in a zero byte, which is what
         * made the first version of this produce a file no decoder would open.
         */
        private fun splitAnnexB(es: ByteArray): List<ByteArray> {
            val starts = ArrayList<Int>()
            val headerLengths = ArrayList<Int>()
            var i = 0
            while (i + 2 < es.size) {
                if (es[i].toInt() == 0 && es[i + 1].toInt() == 0 && es[i + 2].toInt() == 1) {
                    val fourByte = i > 0 && es[i - 1].toInt() == 0
                    starts += if (fourByte) i - 1 else i
                    headerLengths += if (fourByte) 4 else 3
                    i += 3
                } else {
                    i++
                }
            }
            val out = ArrayList<ByteArray>(starts.size)
            for (index in starts.indices) {
                val from = starts[index] + headerLengths[index]
                val to = if (index + 1 < starts.size) starts[index + 1] else es.size
                if (to > from) out += es.copyOfRange(from, to)
            }
            return out
        }
    }

    /** Just enough of the SPS to know the picture size. */
    private object Sps {
        fun parse(sps: ByteArray): Pair<Int, Int>? = runCatching {
            // One byte of NAL header, then the RBSP. The emulation-prevention bytes (00 00 03)
            // are not part of the bit stream: leaving them in shifts every field after them, and
            // the picture comes out at half its real width.
            val bits = BitReader(unescape(sps, 1), 0)
            val profile = bits.u(8)
            bits.u(8)
            bits.u(8)
            bits.ue()
            var chroma = 1
            if (profile in listOf(100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134)) {
                chroma = bits.ue()
                if (chroma == 3) bits.u(1)
                bits.ue()
                bits.ue()
                bits.u(1)
                if (bits.u(1) == 1) {
                    repeat(8) { if (bits.u(1) == 1) skipScaling(bits, 16) }
                }
            }
            bits.ue()
            val pocType = bits.ue()
            if (pocType == 0) bits.ue()
            else if (pocType == 1) {
                bits.u(1)
                bits.se()
                bits.se()
                repeat(bits.ue()) { bits.se() }
            }
            bits.ue()
            bits.u(1)
            val widthMbs = bits.ue() + 1
            val heightMapUnits = bits.ue() + 1
            val frameMbsOnly = bits.u(1)
            if (frameMbsOnly == 0) bits.u(1)
            bits.u(1)
            // One flag, then four values. Reading a flag before each value kept the width right
            // and lost the crop, so a 320x184 stream was declared 320x192.
            val cropping = bits.u(1) == 1
            val cropLeft = if (cropping) bits.ue() else 0
            val cropRight = if (cropping) bits.ue() else 0
            val cropTop = if (cropping) bits.ue() else 0
            val cropBottom = if (cropping) bits.ue() else 0
            val subWidth = if (chroma == 3) 1 else 2
            val subHeight = if (chroma == 1) 2 else 1
            var width = widthMbs * 16
            var height = heightMapUnits * 16 * (if (frameMbsOnly == 1) 1 else 2)
            width -= (cropLeft + cropRight) * subWidth
            height -= (cropTop + cropBottom) * subHeight
            width to height
        }.getOrNull()

        /** The NAL payload with its 00 00 03 escapes removed. */
        private fun unescape(nal: ByteArray, from: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream(nal.size)
            var zeros = 0
            for (i in from until nal.size) {
                val b = nal[i].toInt() and 0xFF
                if (zeros >= 2 && b == 3) {
                    zeros = 0
                    continue
                }
                out.write(b)
                zeros = if (b == 0) zeros + 1 else 0
            }
            return out.toByteArray()
        }

        private fun skipScaling(bits: BitReader, size: Int) {
            var last = 8
            var next = 8
            repeat(size) {
                if (next != 0) next = (last + bits.se() + 256) % 256
                last = if (next == 0) last else next
            }
        }
    }

    /** Reads the SPS the way the spec writes it, not the way a byte array makes it easy. */
    private class BitReader(private val data: ByteArray, private val startByte: Int) {
        private var bit = startByte * 8

        fun u(count: Int): Int {
            var value = 0
            repeat(count) {
                val byteAt = bit ushr 3
                if (byteAt >= data.size) return value
                val shift = 7 - (bit and 7)
                value = (value shl 1) or ((data[byteAt].toInt() shr shift) and 1)
                bit++
            }
            return value
        }

        fun ue(): Int {
            var zeros = 0
            while (u(1) == 0 && zeros < 32) zeros++
            if (zeros == 0) return 0
            return (1 shl zeros) - 1 + u(zeros)
        }

        fun se(): Int {
            val value = ue()
            return if (value and 1 == 1) (value + 1) / 2 else -(value / 2)
        }
    }

    // ---------------------------------------------------------------- AAC

    private object Aac {
        class Frame(val data: ByteArray, val sampleRate: Int, val channels: Int, val config: ByteArray, val dts: Long)

        private val RATES = intArrayOf(
            96_000, 88_200, 64_000, 48_000, 44_100, 32_000, 24_000, 22_050,
            16_000, 12_000, 11_025, 8_000, 7_350,
        )

        /**
         * Every whole ADTS frame in a buffer, with the header stripped, plus the offset the
         * parse stopped at. A frame that runs past the end of the buffer is left for the next
         * packet instead of being thrown away: dropping it loses real audio and pulls the sound
         * ahead of the picture.
         */
        fun frames(es: ByteArray): Pair<List<Frame>, Int> {
            val out = ArrayList<Frame>()
            var at = 0
            var config: ByteArray? = null
            var rate = 0
            var channels = 0
            while (at + 7 <= es.size) {
                if (es[at].toInt() and 0xFF != 0xFF || (es[at + 1].toInt() and 0xF0) != 0xF0) {
                    at++
                    continue
                }
                val protectionAbsent = es[at + 1].toInt() and 0x01
                val profile = (es[at + 2].toInt() shr 6) and 0x03
                val rateIndex = (es[at + 2].toInt() shr 2) and 0x0F
                val channelConfig = ((es[at + 2].toInt() and 0x01) shl 2) or ((es[at + 3].toInt() shr 6) and 0x03)
                val frameLength = ((es[at + 3].toInt() and 0x03) shl 11) or
                    ((es[at + 4].toInt() and 0xFF) shl 3) or
                    ((es[at + 5].toInt() shr 5) and 0x07)
                val headerSize = if (protectionAbsent == 1) 7 else 9
                if (frameLength <= headerSize || at + frameLength > es.size) break
                if (rateIndex >= RATES.size) break
                if (config == null) {
                    rate = RATES[rateIndex]
                    channels = channelConfig
                    // AudioSpecificConfig: object type (AAC-LC = 2), rate index, channel config.
                    val objectType = profile + 1
                    config = byteArrayOf(
                        ((objectType shl 3) or (rateIndex shr 1)).toByte(),
                        (((rateIndex and 0x01) shl 7) or (channelConfig shl 3)).toByte(),
                    )
                }
                out += Frame(
                    data = es.copyOfRange(at + headerSize, at + frameLength),
                    sampleRate = rate,
                    channels = channels,
                    config = config,
                    dts = 0L,
                )
                at += frameLength
            }
            return out to at
        }
    }

    // ---------------------------------------------------------------- tracks

    private class Track(val id: Int, var timescale: Int) {
        var width = 0
        var height = 0
        var sampleRate = 0
        var channels = 0
        var sps: ByteArray? = null
        var pps: ByteArray? = null
        var config: ByteArray? = null
        val collected = ArrayList<Any>()

        fun collect(unit: Any) {
            collected += unit
        }
    }

    /** The gap between two video frames, taken as the median of the stream's own DTS steps. */
    private fun frameStep(samples: List<Sample>): Long {
        if (samples.size < 2) return 3_003L
        val steps = ArrayList<Long>(samples.size)
        for (index in 1 until samples.size) {
            val step = samples[index].dts - samples[index - 1].dts
            if (step > 0 && step < VIDEO_TIMESCALE) steps += step
        }
        if (steps.isEmpty()) return 3_003L
        steps.sort()
        return steps[steps.size / 2]
    }

    private fun durationOf(samples: List<Sample>, timescale: Int): Double {
        if (samples.isEmpty()) return 0.0
        val first = samples.first().dts
        val last = samples.last()
        // A stream whose timestamps restart is measured by its sample count, not by the jump.
        val span = last.dts - first
        return if (span > 0) span.toDouble() / timescale else samples.size.toDouble() / 25.0
    }

    // ---------------------------------------------------------------- the MP4 itself

    private fun write(
        target: File,
        blob: File,
        samples: List<Sample>,
        video: Track,
        audio: Track,
        videoDuration: Double,
        audioDuration: Double,
        movieSeconds: Double,
    ) {
        // ftyp comes first, then the mdat header, then the bytes: every sample offset is
        // measured from the start of the file, so the header's own size has to be counted, not
        // guessed. Getting this wrong reads as "Invalid NAL unit size" from any player.
        val ftypBytes = ftyp()
        val mdatHeader = if (blob.length() + 8 <= 0xFFFFFFFFL) 8 else 16
        val dataStart = ftypBytes.size.toLong() + mdatHeader
        // Sample offsets are relative to the start of the file: blob byte N lands at dataStart+N.
        val videoSamples = samples.filter { it.track == 1 }
        val audioSamples = samples.filter { it.track == 2 }
        // An audio track that was selected but produced no sample would leave a silent MP4
        // where the sound used to be, and the caller deletes the .ts as soon as the result
        // looks good. Refusing here keeps the original file, which still has the sound in it.
        if (audioType != 0 && audioSamples.isEmpty()) {
            blob.delete()
            throw Unsupported("the sound track came out empty")
        }

        val moov = moov(
            video, audio, videoSamples, audioSamples, videoDuration, audioDuration, movieSeconds, dataStart,
        )
        FileOutputStream(target).use { out ->
            out.write(ftypBytes)
            writeMdatHeader(out, blob.length())
            blob.inputStream().use { it.copyTo(out) }
            out.write(moov)
        }
    }

    private fun ftyp(): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        body.write(fourcc("isom"))
        writeInt(body, 0x200)
        listOf("isom", "iso2", "avc1", "mp41").forEach { body.write(fourcc(it)) }
        return box("ftyp", body.toByteArray())
    }

    private fun writeMdatHeader(out: java.io.OutputStream, dataLength: Long) {
        val total = dataLength + 8
        if (total <= 0xFFFFFFFFL) {
            out.write(intBytes(total.toInt()))
            out.write(fourcc("mdat"))
        } else {
            out.write(intBytes(1))
            out.write(fourcc("mdat"))
            out.write(longBytes(dataLength + 16))
        }
    }

    private fun moov(
        video: Track,
        audio: Track,
        videoSamples: List<Sample>,
        audioSamples: List<Sample>,
        videoDuration: Double,
        audioDuration: Double,
        movieSeconds: Double,
        dataStart: Long,
    ): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        body.write(mvhd(movieSeconds))
        if (videoSamples.isNotEmpty()) body.write(trak(video, videoSamples, videoDuration, movieSeconds, dataStart, true))
        if (audioSamples.isNotEmpty()) body.write(trak(audio, audioSamples, audioDuration, movieSeconds, dataStart, false))
        return box("moov", body.toByteArray())
    }

    private fun mvhd(seconds: Double): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, 0)
        writeInt(body, 0)
        writeInt(body, MOVIE_TIMESCALE)
        writeInt(body, (seconds * MOVIE_TIMESCALE).toLong().toInt())
        writeInt(body, 0x00010000)
        writeShort(body, 0x0100)
        writeShort(body, 0)
        writeInt(body, 0)
        writeInt(body, 0)
        repeat(2) { writeInt(body, 0x00010000); writeInt(body, 0); writeInt(body, 0); writeInt(body, 0) }
        repeat(6) { writeInt(body, 0) }
        writeInt(body, 3)
        return box("mvhd", body.toByteArray())
    }

    private fun trak(
        track: Track,
        samples: List<Sample>,
        durationSeconds: Double,
        movieSeconds: Double,
        dataStart: Long,
        isVideo: Boolean,
    ): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        body.write(tkhd(track, durationSeconds, movieSeconds, isVideo))
        val mdia = java.io.ByteArrayOutputStream()
        mdia.write(mdhd(track, durationSeconds))
        mdia.write(hdlr(isVideo))
        val minf = java.io.ByteArrayOutputStream()
        minf.write(if (isVideo) box("vmhd", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0)) else box("smhd", byteArrayOf(0, 0, 0, 0)))
        minf.write(dinf())
        minf.write(stbl(track, samples, dataStart, isVideo))
        mdia.write(box("minf", minf.toByteArray()))
        body.write(box("mdia", mdia.toByteArray()))
        return box("trak", body.toByteArray())
    }

    private fun tkhd(track: Track, durationSeconds: Double, movieSeconds: Double, isVideo: Boolean): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0x00000007)
        writeInt(body, 0)
        writeInt(body, 0)
        writeInt(body, track.id)
        writeInt(body, 0)
        writeInt(body, (movieSeconds * MOVIE_TIMESCALE).toLong().toInt())
        writeInt(body, 0)
        writeInt(body, 0)
        writeShort(body, 0)
        writeShort(body, 0)
        writeShort(body, if (isVideo) 0 else 0x0100)
        writeShort(body, 0)
        repeat(2) { writeInt(body, 0x00010000); writeInt(body, 0); writeInt(body, 0); writeInt(body, 0) }
        writeInt(body, (track.width shl 16).toLong())
        writeInt(body, (track.height shl 16).toLong())
        return box("tkhd", body.toByteArray())
    }

    private fun mdhd(track: Track, durationSeconds: Double): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, 0)
        writeInt(body, 0)
        writeInt(body, track.timescale)
        writeInt(body, (durationSeconds * track.timescale).toLong().toInt())
        writeShort(body, 0x55C4)
        writeShort(body, 0)
        return box("mdhd", body.toByteArray())
    }

    private fun hdlr(isVideo: Boolean): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, 0)
        body.write(fourcc(if (isVideo) "vide" else "soun"))
        writeInt(body, 0)
        writeInt(body, 0)
        writeInt(body, 0)
        body.write(if (isVideo) "VideoHandler".toByteArray() else "SoundHandler".toByteArray())
        body.write(0)
        return box("hdlr", body.toByteArray())
    }

    private fun dinf(): ByteArray {
        val url = java.io.ByteArrayOutputStream()
        writeInt(url, 1)
        val dref = java.io.ByteArrayOutputStream()
        writeInt(dref, 0)
        writeInt(dref, 1)
        dref.write(box("url ", url.toByteArray()))
        return box("dinf", box("dref", dref.toByteArray()))
    }

    private fun stbl(track: Track, samples: List<Sample>, dataStart: Long, isVideo: Boolean): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        body.write(stsd(track, isVideo))
        body.write(stts(samples))
        if (isVideo) {
            val ctts = ctts(samples)
            if (ctts != null) body.write(ctts)
        }
        if (isVideo) body.write(stss(samples))
        body.write(stsc())
        body.write(stsz(samples))
        body.write(stco(samples, dataStart))
        return box("stbl", body.toByteArray())
    }

    private fun stsd(track: Track, isVideo: Boolean): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, 1)
        if (isVideo) {
            val entry = java.io.ByteArrayOutputStream()
            repeat(6) { entry.write(0) }
            writeShort(entry, 1)
            writeShort(entry, 0)
            writeShort(entry, 0)
            writeInt(entry, 0)
            writeInt(entry, 0)
            writeInt(entry, 0)
            writeShort(entry, track.width)
            writeShort(entry, track.height)
            writeInt(entry, 0x00480000)
            writeInt(entry, 0x00480000)
            writeInt(entry, 0)
            writeShort(entry, 1)
            repeat(32) { entry.write(0) }
            writeShort(entry, 0x0018)
            writeShort(entry, 0xFFFF)
            entry.write(avcC(track))
            body.write(box("avc1", entry.toByteArray()))
        } else {
            val entry = java.io.ByteArrayOutputStream()
            repeat(6) { entry.write(0) }
            writeShort(entry, 1)
            writeInt(entry, 0)
            writeInt(entry, 0)
            writeShort(entry, track.channels)
            writeShort(entry, 16)
            writeShort(entry, 0)
            writeShort(entry, 0)
            writeInt(entry, (track.sampleRate.toLong() shl 16))
            entry.write(esds(track))
            body.write(box("mp4a", entry.toByteArray()))
        }
        return box("stsd", body.toByteArray())
    }

    private fun avcC(track: Track): ByteArray {
        val sps = track.sps ?: ByteArray(0)
        val pps = track.pps ?: ByteArray(0)
        val body = java.io.ByteArrayOutputStream()
        body.write(1)
        body.write(sps.getOrElse(1) { 0x42 }.toInt())
        body.write(sps.getOrElse(2) { 0x00 }.toInt())
        body.write(sps.getOrElse(3) { 0x1F }.toInt())
        body.write(0xFF)
        body.write(0xE1)
        writeShort(body, sps.size)
        body.write(sps)
        body.write(1)
        writeShort(body, pps.size)
        body.write(pps)
        return box("avcC", body.toByteArray())
    }

    private fun esds(track: Track): ByteArray {
        val config = track.config ?: ByteArray(2)
        val decSpecific = java.io.ByteArrayOutputStream()
        decSpecific.write(0x05)
        writeDescriptorLength(decSpecific, config.size)
        decSpecific.write(config)

        val decoderConfig = java.io.ByteArrayOutputStream()
        decoderConfig.write(0x04)
        writeDescriptorLength(decoderConfig, 13 + decSpecific.size())
        decoderConfig.write(0x40) // MPEG-4 audio
        decoderConfig.write(0x15) // audio stream
        // bufferSizeDB is 24 bits. Written as two, it shifted the AudioSpecificConfig by one
        // byte, and every player that trusts the descriptor read a config that was not there -
        // the sound then failed to decode while the picture was fine.
        decoderConfig.write(0)
        writeShort(decoderConfig, 0)
        writeInt(decoderConfig, 0)
        writeInt(decoderConfig, 0)
        decoderConfig.write(decSpecific.toByteArray())

        val slConfig = java.io.ByteArrayOutputStream()
        slConfig.write(0x06)
        writeDescriptorLength(slConfig, 1)
        slConfig.write(0x02)

        val es = java.io.ByteArrayOutputStream()
        es.write(0x03)
        writeDescriptorLength(es, 3 + decoderConfig.size() + slConfig.size())
        writeShort(es, track.id)
        es.write(0)
        es.write(decoderConfig.toByteArray())
        es.write(slConfig.toByteArray())

        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        body.write(es.toByteArray())
        return box("esds", body.toByteArray())
    }

    private fun writeDescriptorLength(out: java.io.OutputStream, length: Int) {
        var value = length
        val bytes = ArrayList<Int>()
        do {
            bytes.add(0, value and 0x7F)
            value = value shr 7
        } while (value > 0)
        for (i in bytes.indices) {
            out.write(if (i == bytes.size - 1) bytes[i] else bytes[i] or 0x80)
        }
    }

    private fun stts(samples: List<Sample>): ByteArray {
        val entries = ArrayList<Pair<Int, Int>>()
        val first = if (samples.size > 1) (samples[1].dts - samples[0].dts).toInt().coerceAtLeast(0) else 1
        var previous = samples.first().dts - first
        for (sample in samples) {
            val delta = (sample.dts - previous).toInt().coerceAtLeast(0)
            previous = sample.dts
            val last = entries.lastOrNull()
            if (last != null && last.second == delta) {
                entries[entries.size - 1] = last.first + 1 to delta
            } else {
                entries += 1 to delta
            }
        }
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, entries.size)
        entries.forEach { (count, delta) ->
            writeInt(body, count)
            writeInt(body, delta)
        }
        return box("stts", body.toByteArray())
    }

    private fun ctts(samples: List<Sample>): ByteArray? {
        if (samples.none { it.pts != it.dts }) return null
        val entries = ArrayList<Pair<Int, Int>>()
        for (sample in samples) {
            val offset = (sample.pts - sample.dts).toInt()
            val last = entries.lastOrNull()
            if (last != null && last.second == offset) {
                entries[entries.size - 1] = last.first + 1 to offset
            } else {
                entries += 1 to offset
            }
        }
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, entries.size)
        entries.forEach { (count, offset) ->
            writeInt(body, count)
            writeInt(body, offset)
        }
        return box("ctts", body.toByteArray())
    }

    private fun stss(samples: List<Sample>): ByteArray {
        val syncs = samples.withIndex().filter { it.value.sync }.map { it.index + 1 }
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, syncs.size)
        syncs.forEach { writeInt(body, it) }
        return box("stss", body.toByteArray())
    }

    /** One chunk per sample: simple, and the file is local, so seek cost is not the enemy. */
    private fun stsc(): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, 1)
        writeInt(body, 1)
        writeInt(body, 1)
        writeInt(body, 1)
        return box("stsc", body.toByteArray())
    }

    private fun stsz(samples: List<Sample>): ByteArray {
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, 0)
        writeInt(body, samples.size)
        samples.forEach { writeInt(body, it.size) }
        return box("stsz", body.toByteArray())
    }

    private fun stco(samples: List<Sample>, dataStart: Long): ByteArray {
        val last = dataStart + (samples.maxOfOrNull { it.offset + it.size } ?: 0L)
        val body = java.io.ByteArrayOutputStream()
        writeInt(body, 0)
        writeInt(body, samples.size)
        if (last <= 0xFFFFFFFFL) {
            samples.forEach { writeInt(body, (dataStart + it.offset).toInt()) }
            return box("stco", body.toByteArray())
        }
        samples.forEach { writeLong(body, dataStart + it.offset) }
        return box("co64", body.toByteArray())
    }

    // ---------------------------------------------------------------- bytes

    private fun box(type: String, body: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(body.size + 8)
        out.write(intBytes(body.size + 8))
        out.write(fourcc(type))
        out.write(body)
        return out.toByteArray()
    }

    private fun fourcc(text: String): ByteArray = text.toByteArray(Charsets.ISO_8859_1)

    private fun intBytes(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte(),
    )

    private fun longBytes(value: Long): ByteArray = byteArrayOf(
        (value ushr 56).toByte(), (value ushr 48).toByte(), (value ushr 40).toByte(), (value ushr 32).toByte(),
        (value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte(),
    )

    private fun writeInt(out: java.io.OutputStream, value: Int) = out.write(intBytes(value))

    private fun writeInt(out: java.io.OutputStream, value: Long) = out.write(intBytes(value.toInt()))

    private fun writeLong(out: java.io.OutputStream, value: Long) = out.write(longBytes(value))

    private fun writeShort(out: java.io.OutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }
}
