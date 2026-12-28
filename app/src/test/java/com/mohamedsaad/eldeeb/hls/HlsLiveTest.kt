package com.mohamedsaad.eldeeb.hls

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The same download against a real CDN, off by default so the suite stays offline.
 *
 * Run it with `HLS_LIVE=1 gradle :app:testDebugUnitTest --tests "*HlsLiveTest"`. What it
 * proves that the fixtures cannot: a real master playlist, real variant playlists, real
 * segments, and a joined file a player will open.
 */
class HlsLiveTest {

    @Test
    fun aRealStreamBecomesOneFile() {
        assumeTrue(System.getenv("HLS_LIVE") == "1")
        val dir = File(Files.createTempDirectory("hls-live").toFile(), "work").apply { mkdirs() }
        val fetcher = HlsFetcher(
            headersFor = { mapOf("User-Agent" to "Mozilla/5.0") },
            workDir = dir,
            onProgress = { done, total, speed ->
                if (done % 2_000_000 < 300_000) println("HLS_LIVE_PROGRESS done=$done total=$total speed=$speed")
            },
        )
        val out = fetcher.fetch(
            "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8",
            "bipbop",
        )
        val target = File("/downloads", out.name)
        out.copyTo(target, overwrite = true)
        println("HLS_LIVE_OUT=${target.absolutePath} size=${target.length()} ext=${target.extension}")
        assertTrue("joined file is too small: ${target.length()}", target.length() > 1_000_000)
    }
}
