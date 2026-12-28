package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.mohamedsaad.eldeeb.files.FileSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * An audio download that comes out as an mp3.
 *
 * The site hands out m4a as often as mp3 and there is no mp3 rendition to ask for, so this
 * fetches the audio, decodes it with the platform's own AAC decoder and re-encodes it with
 * LAME. It is a job of its own rather than a queue row because the work is two steps with one
 * name: fetch, then convert. Nothing is published until the mp3 is whole, and a failure leaves
 * the original audio downloadable from the same sheet.
 */
object Mp3Job {

    data class Progress(val percent: Int, val phase: Phase) {
        enum class Phase { DOWNLOADING, CONVERTING }
    }

    class Cancelled : Exception("cancelled")

    /**
     * Fetches [url] with the headers the site needs, converts it, and publishes the mp3.
     * Throws [Cancelled] if [isCancelled] turns true, leaving nothing behind in either folder.
     */
    suspend fun run(
        context: Context,
        url: String,
        headers: Map<String, String>,
        name: String,
        onProgress: (Progress) -> Unit,
        isCancelled: () -> Boolean,
    ): Unit = withContext(Dispatchers.IO) {
        val work = File(context.cacheDir, "mp3-" + System.nanoTime()).apply { mkdirs() }
        val source = File(work, "source.bin")
        val target = File(work, name)
        // Percent, not bytes: the sheet only shows whole percent, and every report is a write
        // to a state the UI reads.
        var lastPercent = -1
        val report: (Int, Progress.Phase) -> Unit = { percent, phase ->
            val p = percent.coerceIn(0, 100)
            if (p != lastPercent) {
                lastPercent = p
                onProgress(Progress(p, phase))
            }
        }
        try {
            download(url, headers, source, isCancelled) { fraction ->
                report((fraction * 55).toInt(), Progress.Phase.DOWNLOADING)
            }
            if (isCancelled()) throw Cancelled()
            convert(source, target, isCancelled) { fraction ->
                report(55 + (fraction * 45).toInt(), Progress.Phase.CONVERTING)
            }
            if (isCancelled()) throw Cancelled()
            FileSaver.publish(context, target) ?: throw IllegalStateException(Strings.get(R.string.err_mp3_save))
        } finally {
            work.deleteRecursively()
        }
    }

    private fun download(
        url: String,
        headers: Map<String, String>,
        target: File,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit,
    ) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            val code = conn.responseCode
            check(code in 200..299) { "HTTP $code" }
            val total = conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                FileOutputStream(target).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) throw Cancelled()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        done += read
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            check(target.length() > 0) { Strings.get(R.string.err_audio_empty) }
        } finally {
            conn.disconnect()
        }
    }

    /** Decodes whatever the site gave (AAC in m4a, mp3) to PCM and encodes it as mp3. */
    private fun convert(
        source: File,
        target: File,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit,
    ) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(source.absolutePath)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    track = i
                    format = f
                    break
                }
            }
            check(track >= 0 && format != null) { Strings.get(R.string.err_no_audio_inside) }
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            // Already an mp3: nothing to re-encode, and re-encoding would only lose quality.
            if (mime.contains("mpeg", ignoreCase = true) && !mime.contains("mp4")) {
                source.copyTo(target, overwrite = true)
                onProgress(1f)
                return
            }

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            FileOutputStream(target).use { out ->
                val encoder = Mp3Encoder(sampleRate = sampleRate, channels = channels)
                val info = MediaCodec.BufferInfo()
                var sawInputEnd = false
                var sawOutputEnd = false
                var pcm = ShortArray(0)
                while (!sawOutputEnd) {
                    if (!sawInputEnd) {
                        val inIndex = decoder.dequeueInputBuffer(10_000)
                        if (inIndex >= 0) {
                            val buffer = decoder.getInputBuffer(inIndex)!!
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEnd = true
                            } else {
                                decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIndex = decoder.dequeueOutputBuffer(info, 10_000)
                    if (outIndex >= 0) {
                        if (isCancelled()) throw Cancelled()
                        val buffer = decoder.getOutputBuffer(outIndex)
                        if (buffer != null && info.size > 0) {
                            // info.size is bytes of interleaved 16-bit PCM, so the frame count
                            // is half the short count divided by the channel count.
                            val shorts = info.size / 2
                            if (pcm.size < shorts) pcm = ShortArray(shorts)
                            buffer.position(info.offset)
                            buffer.asShortBuffer().get(pcm, 0, shorts)
                            val frames = shorts / channels
                            if (frames > 0) encoder.encode(pcm, frames, out)
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            sawOutputEnd = true
                        }
                        if (durationUs > 0) {
                            onProgress((info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f))
                        }
                    }
                }
                encoder.flush(out)
                out.flush()
            }
            check(target.length() > 0) { Strings.get(R.string.err_convert_empty) }
            val head = ByteArray(4)
            target.inputStream().use { it.read(head) }
            check(Mp3Encoder.looksLikeMp3(head)) { Strings.get(R.string.err_convert_not_mp3) }
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }
}
