package com.mohamedsaad.eldeeb.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The gambling overroll that plays over the player is blocked by name, and the film's own
 * hosts are not.
 */
class AdHostsTest {

    @Test
    fun `the overroll script host is blocked, including its rotating subdomains`() {
        assertTrue(AdHosts.isBlocked("cvt-s1.agl006.host"))
        assertTrue(AdHosts.isBlocked("cvt-s2.agl006.host"))
        assertTrue(AdHosts.isBlocked("agl006.host"))
        assertTrue(AdHosts.isBlocked("ads.overroll.net"))
    }

    @Test
    fun `the gambling relatives are blocked`() {
        assertTrue(AdHosts.isBlocked("1xbet.com"))
        assertTrue(AdHosts.isBlocked("ref.1xbet.com"))
        assertTrue(AdHosts.isBlocked("melbet.com"))
        assertTrue(AdHosts.isBlocked("mostbet.com"))
        assertTrue(AdHosts.isBlocked("promo.vavada.com"))
    }

    @Test
    fun `the film and the page that serves it are not blocked`() {
        assertFalse(AdHosts.isBlocked("www.mycima.cc"))
        assertFalse(AdHosts.isBlocked("mycima.cc"))
        assertFalse(
            AdHosts.isBlocked(
                "proxydwxro49ggf6gfvbnssxdffdvwerwe432vxcvxcvbcx321scvfsd.visitmycityfor365days.cc",
            ),
        )
        assertFalse(AdHosts.isBlocked("liiivideo.com"))
        assertFalse(AdHosts.isBlocked(""))
    }
}
