package com.mohamedsaad.eldeeb.net

/**
 * Hosts the shipped list does not carry, blocked by name.
 *
 * Mo's film pages play a gambling advert over the player, served by an "overroll" script on a
 * rotating subdomain. The list is a snapshot; these rules are the ones that keep coming back,
 * and they are checked on the request path so the script never loads at all - hiding the box
 * after a video advert has started playing is not a block.
 */
object AdHosts {

    /** Whole domains; a subdomain of any of them is blocked with it. */
    private val SUFFIXES = listOf(
        "agl006.host",
        "agl005.host",
        "agl007.host",
        "adoverroll.com",
        "overroll.net",
        "overrolls.com",
        "1xbet.com",
        "1xbet.partners",
        "xbet.partners",
        "melbet.com",
        "mostbet.com",
        "1win.com",
        "vavada.com",
        "vavadacasino.com",
        "bet365.com",
        "betway.com",
        "parimatch.com",
        "22bet.com",
        "spinbetter.com",
        "joycasino.com",
    )

    /** Fragments that only ever appear on an ad or gambling host. */
    private val MARKERS = listOf(
        "overroll",
        "cvt-s1",
        "agl0",
        "1xbet",
        "melbet",
        "mostbet",
        "vavada",
        "casino",
        "bookmaker",
        "freespins",
    )

    /** True when this host, or a parent of it, is one of the named ad or gambling hosts. */
    fun isBlocked(host: String): Boolean {
        if (host.isEmpty()) return false
        val clean = host.lowercase().substringBefore(':').removePrefix("www.")
        if (clean.isEmpty()) return false
        if (MARKERS.any { clean.contains(it) }) return true
        if (SUFFIXES.any { clean == it || clean.endsWith("." + it) }) return true
        return false
    }
}
