package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Instagram, against the shape its public pages actually serve.
 *
 * The fixtures below are cut from real responses: a public post page and a public reel, both
 * fetched with the link-preview user agent and no session. What they carry is one `og:image`
 * and an `og:title` - and that is all the app offers, which is why the sheet says so.
 */
class InstagramTest {

    // A public post page, as the crawler user agent receives it. The caption and the image URL
    // both carry HTML entities, and the URL's query is joined with `&amp;` - the exact thing that
    // made a hand-built URL answer 403 until it was decoded.
    private val postPage = """
        <!DOCTYPE html><html><head>
        <meta content="text/html; charset=utf-8" http-equiv="Content-Type" />
        <meta property="og:title" content="Ciara on Instagram: &quot;A NighTT For Lovers &#x1f5a4;&quot;" />
        <meta property="og:description" content="1,234 likes - ciara" />
        <meta property="og:image" content="https://scontent-sea5-1.cdninstagram.com/v/t51.82787-15/734943962_18616575163010638_8026700938755944536_n.jpg?stp=cmp1_dst-jpg_e35_s640x640_tt6&amp;_nc_cat=110&amp;_nc_ht=scontent-sea5-1.cdninstagram.com&amp;oe=6B393610" />
        <meta property="og:type" content="instapp:photo" />
        </head><body><div id="react-root"></div></body></html>
    """.trimIndent()

    @Test
    fun `a public post gives its cover and its caption`() {
        val post = Instagram.parse(postPage)
        assertNotNull("a public post has a cover", post)
        assertTrue(post!!.imageUrl.startsWith("https://scontent-sea5-1.cdninstagram.com/"))
        // The query has to arrive with real ampersands: `&amp;` is what a request gets a 403 for.
        assertFalse("the URL is decoded", post.imageUrl.contains("&amp;"))
        assertTrue(post.imageUrl.contains("_nc_cat=110&"))
        assertTrue("the caption is decoded", post.title!!.contains("\"A NighTT For Lovers"))
    }

    @Test
    fun `the attributes are found in either order`() {
        val swapped = """<meta content="https://cdn.example/a.jpg?x=1&amp;y=2" property="og:image" />"""
        assertEquals("https://cdn.example/a.jpg?x=1&y=2", Instagram.parse(swapped)!!.imageUrl)
    }

    @Test
    fun `a shell page with no meta is not a post`() {
        // What Instagram answers a desktop browser with: the app shell, no meta tags at all.
        assertNull(Instagram.parse("<!DOCTYPE html><html><body><div id=\"react-root\"></div></body></html>"))
    }

    @Test
    fun `only post and reel addresses are Instagram posts`() {
        assertTrue(Instagram.isInstagram("https://www.instagram.com/p/DabhebYjRO2/"))
        assertTrue(Instagram.isInstagram("https://www.instagram.com/reel/DNLfsd1tMLG/"))
        assertTrue(Instagram.isInstagram("https://instagram.com/tv/abc123/"))
        assertFalse(Instagram.isInstagram("https://www.instagram.com/ciara/"))
        assertFalse(Instagram.isInstagram("https://www.tiktok.com/@x/video/1"))
        assertFalse(Instagram.isInstagram("https://instagram.com.example/p/x/"))
    }

    @Test
    fun `the entities instagram writes are the ones decoded`() {
        assertEquals("a & b \"c\" 'd'", Instagram.decodeEntities("a &amp; b &quot;c&quot; &#39;d&#39;"))
    }
}
