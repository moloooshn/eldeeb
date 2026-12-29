package com.mohamedsaad.eldeeb.net

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The blocker's two promises: a listed host is stopped with its subdomains, and an unrelated
 * site that merely looks similar is not. Plus the one that matters on a phone full of ads -
 * the shipped list is the real one, not a stub.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdBlockTest {

    private val blocker = AdBlock.of(
        sequenceOf(
            "# a comment",
            "doubleclick.net",
            "ads.example.com",
            "tracker.io",
            "",
        ),
    )

    @Test
    fun aListedHostAndItsSubdomainsAreBlocked() {
        assertTrue(blocker.isBlocked("doubleclick.net"))
        assertTrue(blocker.isBlocked("ads.g.doubleclick.net"))
        assertTrue(blocker.isBlocked("ADS.EXAMPLE.COM"))
        assertTrue(blocker.isBlocked("cdn.tracker.io"))
    }

    @Test
    fun aLookalikeIsNotBlocked() {
        assertFalse(blocker.isBlocked("notdoubleclick.net"))
        assertFalse(blocker.isBlocked("doubleclick.net.example.org"))
        assertFalse(blocker.isBlocked("example.com"))
        assertFalse(blocker.isBlocked(""))
    }

    @Test
    fun thePortAndWwwAreIgnored() {
        assertTrue(blocker.isBlocked("www.doubleclick.net:443"))
        assertTrue(blocker.isBlocked("doubleclick.net:8080"))
    }

    @Test
    fun anAdShapedPathIsBlockedOnAnyHost() {
        assertTrue(blocker.shouldBlockUrl("https://cdn.somefilm.site/pagead/js/adsbygoogle.js"))
        assertTrue(blocker.shouldBlockUrl("https://somefilm.site/prebid/auction.js"))
        // The page itself, and a video, are never touched by the path rules.
        assertFalse(blocker.shouldBlockUrl("https://somefilm.site/watch/the-lion-king"))
        assertFalse(blocker.shouldBlockUrl("https://cdn.somefilm.site/movie.mp4"))
        // Blobs and data URLs come from the page itself, not from an ad server.
        assertFalse(blocker.shouldBlockUrl("blob:https://somefilm.site/9d1f"))
        assertFalse(blocker.shouldBlockUrl("data:text/javascript,var x=1"))
    }

    @Test
    fun theShippedAssetDecodesIntoAnOrderedTableThatFindsWhatItShould() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val bytes = context.assets.open(AdBlock.ASSET).readBytes()
        val table = AdBlock.decodeGaps(bytes)
        assertTrue("decoded " + table.size + " entries", table.size > 150_000)
        // The table is stored as gaps and searched with an unsigned comparison, so it has to be
        // in unsigned order. When it was not, the list loaded, was the right length, and matched
        // almost nothing.
        for (index in 1 until table.size) {
            assertTrue(
                "the table is out of order at " + index,
                Integer.compareUnsigned(table[index - 1], table[index]) <= 0,
            )
        }
        val real = AdBlock(context)
        assertTrue(real.isBlocked("doubleclick.net"))
        assertTrue(real.isBlocked("ad.doubleclick.net"))
        assertTrue(real.isBlocked("pagead2.googlesyndication.com"))
        assertTrue(real.isBlocked("popads.net"))
    }

    @Test
    fun theGapEncodingSurvivesARoundTrip() {
        val lines = sequenceOf("a.example", "b.example", "c.example", "z.example")
        val table = AdBlock.parse(lines)
        val bytes = java.io.ByteArrayOutputStream()
        var previous = 0L
        for (value in table) {
            var gap = (value.toLong() and 0xFFFFFFFFL) - previous
            previous = value.toLong() and 0xFFFFFFFFL
            while (true) {
                val byte = (gap and 0x7F).toInt()
                gap = gap ushr 7
                if (gap != 0L) bytes.write(byte or 0x80) else { bytes.write(byte); break }
            }
        }
        val decoded = AdBlock.decodeGaps(bytes.toByteArray())
        assertTrue("round trip lost entries", decoded.contentEquals(table))
    }

    @Test
    fun theShippedListIsTheRealOne() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val real = AdBlock(context)
        assertTrue("the bundled list is too short: " + real.size, real.size > 50_000)
        assertTrue(real.isBlocked("doubleclick.net"))
        assertTrue(real.isBlocked("pagead2.googlesyndication.com"))
        assertTrue(real.isBlocked("popads.net"))
        // A normal site must stay reachable with the list in force.
        assertFalse(real.isBlocked("mycima.cc"))
        assertFalse(real.isBlocked("google.com"))
    }
}
