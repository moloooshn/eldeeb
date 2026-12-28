package com.mohamedsaad.eldeeb.media

import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.BRHist
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.LameGlobalFlags
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Parse
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.VbrMode
import de.sciss.jump3r.mp3.Version
import java.io.OutputStream

/**
 * MP3 encoding through jump3r, the Java port of LAME.
 *
 * jump3r's own convenience class is written against javax.sound, which Android does not ship,
 * so the engine is assembled here instead - the same components in the same order that class
 * builds them, minus the desktop audio types. Everything below is plain Java objects: no
 * native library, no extra megabytes, no platform shim.
 */
class Mp3Encoder(
    private val sampleRate: Int,
    private val channels: Int,
    private val bitrateKbps: Int = 128,
) {

    private val lame = Lame()
    private val flags: LameGlobalFlags

    init {
        val gain = GainAnalysis()
        val bitStream = BitStream()
        val presets = Presets()
        val quantizePvt = QuantizePVT()
        val quantize = Quantize()
        val vbrTag = VBRTag()
        val version = Version()
        val id3 = ID3Tag()
        val reservoir = Reservoir()
        val takehiro = Takehiro()
        val parse = Parse()
        val brHist = BRHist()
        val mpg = MPGLib()
        val inter = Interface()
        val common = Common()
        val getAudio = de.sciss.jump3r.mp3.GetAudio()

        lame.setModules(gain, bitStream, presets, quantizePvt, quantize, vbrTag, version, id3, mpg)
        bitStream.setModules(gain, mpg, version, vbrTag)
        id3.setModules(bitStream, version)
        presets.setModules(lame)
        quantize.setModules(bitStream, reservoir, quantizePvt, takehiro)
        quantizePvt.setModules(takehiro, reservoir, lame.enc.psy)
        reservoir.setModules(bitStream)
        takehiro.setModules(quantizePvt)
        vbrTag.setModules(lame, bitStream, version)
        getAudio.setModules(parse, mpg)
        parse.setModules(version, id3, presets)
        mpg.setModules(inter, common)
        inter.setModules(vbrTag, common)

        flags = lame.lame_init()
        flags.num_channels = channels
        flags.in_samplerate = sampleRate
        flags.out_samplerate = sampleRate
        flags.mode = if (channels == 1) MPEGMode.MONO else MPEGMode.JOINT_STEREO
        flags.VBR = VbrMode.vbr_off
        flags.VBR_q = 4
        flags.brate = bitrateKbps
        flags.quality = 3
        id3.id3tag_init(flags)
        // The frames are the file: an ID3 tag would only be a claim about them.
        flags.write_id3tag_automatic = false
        flags.findReplayGain = false
        check(lame.lame_init_params(flags) >= 0) { "MP3 init failed" }
    }

    private val buffer = ByteArray(32768)

    /**
     * Encodes interleaved 16-bit PCM. Returns the number of bytes written for this block; the
     * encoder buffers a frame's worth of samples, so the count is not proportional to the input.
     */
    fun encode(pcm: ShortArray, frames: Int, out: OutputStream): Int {
        var written = 0
        val left = IntArray(frames)
        val right = IntArray(if (channels == 1) frames else frames)
        // lame_encode_buffer_int divides by 65536 on its way into the float domain, so the
        // samples have to arrive left-justified in 32 bits - the same shift jump3r's own
        // LameEncoder does. Passing raw 16-bit values encodes silence.
        for (i in 0 until frames) {
            if (channels == 1) {
                left[i] = pcm[i].toInt() shl 16
                right[i] = left[i]
            } else {
                left[i] = pcm[i * 2].toInt() shl 16
                right[i] = pcm[i * 2 + 1].toInt() shl 16
            }
        }
        val got = lame.lame_encode_buffer_int(flags, left, right, frames, buffer, 0, buffer.size)
        check(got >= 0) { "MP3 encode failed: $got" }
        if (got > 0) {
            out.write(buffer, 0, got)
            written += got
        }
        return written
    }

    fun flush(out: OutputStream): Int {
        val got = lame.lame_encode_flush(flags, buffer, 0, buffer.size)
        if (got > 0) {
            out.write(buffer, 0, got)
            return got
        }
        return 0
    }

    companion object {
        /** True when the bytes are an MPEG audio frame: an ID3 tag or a frame sync. */
        fun looksLikeMp3(head: ByteArray, length: Int = head.size): Boolean {
            if (length >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() &&
                head[2] == '3'.code.toByte()
            ) {
                return true
            }
            return length >= 2 && (head[0].toInt() and 0xFF) == 0xFF &&
                (head[1].toInt() and 0xE0) == 0xE0
        }
    }
}
