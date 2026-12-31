package com.mohamedsaad.eldeeb.net

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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

    // ---- conditional rules ------------------------------------------------------------------
    //
    // A rule that carries `$script` or `$third-party` used to be shipped with the condition
    // thrown away, which blocked the whole host. These hold the new behaviour: the rule fires
    // for the request the list named, and for nothing else.

    private fun mask(vararg combos: Pair<AdBlock.RequestType, Boolean>): Int {
        var value = 0
        for ((type, third) in combos) {
            value = value or (1 shl (type.index * 2 + if (third) 1 else 0))
        }
        return value
    }

    private val conditional = AdBlock.of(
        emptySequence(),
        sequenceOf(
            "scriptonly.example" to mask(
                AdBlock.RequestType.SCRIPT to false,
                AdBlock.RequestType.SCRIPT to true,
            ),
            "thirdparty.example" to mask(
                AdBlock.RequestType.SCRIPT to true,
                AdBlock.RequestType.IMAGE to true,
                AdBlock.RequestType.XHR to true,
            ),
        ),
    )

    @Test
    fun aScriptRuleFiresForAScriptAndNotForAnImage() {
        val page = "https://mysite.test/watch"
        assertTrue(
            conditional.shouldBlockUrl(
                "https://scriptonly.example/a.js", page, AdBlock.RequestType.SCRIPT,
            ),
        )
        assertFalse(
            conditional.shouldBlockUrl(
                "https://scriptonly.example/a.png", page, AdBlock.RequestType.IMAGE,
            ),
        )
        // A request we could not identify is not a script, so the script rule stays quiet.
        assertFalse(
            conditional.shouldBlockUrl(
                "https://scriptonly.example/a.bin", page, AdBlock.RequestType.OTHER,
            ),
        )
    }

    @Test
    fun aThirdPartyRuleDoesNotTouchTheSitesOwnRequests() {
        assertTrue(
            conditional.shouldBlockUrl(
                "https://thirdparty.example/t.js", "https://mysite.test/", AdBlock.RequestType.SCRIPT,
            ),
        )
        // The site's own subdomain is the same site: the rule must not fire there.
        assertFalse(
            conditional.shouldBlockUrl(
                "https://thirdparty.example/t.js", "https://www.thirdparty.example/",
                AdBlock.RequestType.SCRIPT,
            ),
        )
        assertFalse(
            conditional.shouldBlockUrl(
                "https://thirdparty.example/t.js", "https://thirdparty.example/",
                AdBlock.RequestType.SCRIPT,
            ),
        )
    }

    @Test
    fun withoutAPageUrlAConditionalRuleStaysQuiet() {
        assertFalse(
            conditional.shouldBlockUrl(
                "https://thirdparty.example/t.js", null, AdBlock.RequestType.SCRIPT,
            ),
        )
    }

    @Test
    fun aConditionalRuleForAParentHostCoversItsSubdomains() {
        val parent = AdBlock.of(
            emptySequence(),
            sequenceOf(
                "tracker.example" to mask(AdBlock.RequestType.XHR to true),
            ),
        )
        assertTrue(
            parent.shouldBlockUrl(
                "https://cdn.deep.tracker.example/collect", "https://mysite.test/",
                AdBlock.RequestType.XHR,
            ),
        )
        assertFalse(
            parent.shouldBlockUrl(
                "https://cdn.deep.tracker.example/collect", "https://mysite.test/",
                AdBlock.RequestType.IMAGE,
            ),
        )
    }

    @Test
    fun typeOfReadsWhatTheWebViewAlreadyKnows() {
        assertEquals(
            AdBlock.RequestType.DOCUMENT,
            AdBlock.typeOf(true, null, null, "https://mysite.test/"),
        )
        assertEquals(
            AdBlock.RequestType.SCRIPT,
            AdBlock.typeOf(false, "script", null, "https://cdn.test/x"),
        )
        assertEquals(
            AdBlock.RequestType.IMAGE,
            AdBlock.typeOf(false, null, "image/avif", "https://cdn.test/x"),
        )
        assertEquals(
            AdBlock.RequestType.STYLESHEET,
            AdBlock.typeOf(false, null, null, "https://cdn.test/a.css?v=2"),
        )
        assertEquals(
            AdBlock.RequestType.MEDIA,
            AdBlock.typeOf(false, null, null, "https://cdn.test/film.mp4"),
        )
        assertEquals(
            AdBlock.RequestType.OTHER,
            AdBlock.typeOf(false, null, null, "https://cdn.test/a.bin"),
        )
    }

    @Test
    fun isThirdPartyComparesTheSiteNotTheHost() {
        assertFalse(AdBlock.isThirdParty("cdn.mysite.test", "https://mysite.test/page"))
        assertFalse(AdBlock.isThirdParty("mysite.test", "https://www.mysite.test/page"))
        assertTrue(AdBlock.isThirdParty("ads.other.test", "https://mysite.test/page"))
        // A two-level public suffix is still one site.
        assertFalse(AdBlock.isThirdParty("cdn.bbc.co.uk", "https://www.bbc.co.uk/news"))
        assertTrue(AdBlock.isThirdParty("cdn.itv.co.uk", "https://www.bbc.co.uk/news"))
        assertFalse(AdBlock.isThirdParty("cdn.example.com.eg", "https://example.com.eg/"))
        // No page to compare against: never third-party, so no rule can fire on a guess.
        assertFalse(AdBlock.isThirdParty("ads.other.test", null))
    }

    @Test
    fun theShippedConditionalTableIsOrderedAndNotEmpty() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val bytes = context.assets.open(AdBlock.COND_ASSET).readBytes()
        val (hashes, masks) = AdBlock.decodeConditional(bytes)
        assertTrue("conditional rules shipped: " + hashes.size, hashes.size > 3_000)
        assertEquals(hashes.size, masks.size)
        for (index in 1 until hashes.size) {
            assertTrue(
                "the conditional table is out of order at " + index,
                Integer.compareUnsigned(hashes[index - 1], hashes[index]) <= 0,
            )
        }
        // A mask of zero would be a rule that can never fire: the generator writes those as
        // unconditional rules instead.
        for (index in masks.indices) {
            assertTrue("entry " + index + " has an empty mask", masks[index] != 0)
        }
    }
}
