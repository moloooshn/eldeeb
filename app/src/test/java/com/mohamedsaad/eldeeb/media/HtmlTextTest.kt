package com.mohamedsaad.eldeeb.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The title Instagram hands back, as the sheet and the file name should show it.
 *
 * The strings here are the ones off his screen: the caption arrived as numeric entities, the
 * direction marks arrived escaped twice, and the sheet printed all of it raw.
 */
class HtmlTextTest {

    @Test
    fun aCaptionWrittenAsNumericEntitiesBecomesTheWords() {
        assertEquals("گاه", HtmlText.decode("&#x6af;&#x627;&#x647;"))
        assertEquals("گاه", HtmlText.decode("&#1711;&#1575;&#1607;"))
    }

    @Test
    fun aMarkEscapedTwiceIsNotShownAtAll() {
        // "&amp;#x200e;" is the left-to-right mark, written as an escaped escape.
        assertEquals("Hamed Alidoost", HtmlText.decode("Hamed Alidoost&amp;#x200e;"))
        assertEquals("Hamed Alidoost", HtmlText.decode("Hamed Alidoost&#x200e;"))
        assertEquals("", HtmlText.decode("&amp;#x200e;"))
    }

    @Test
    fun theNamedEntitiesATitleActuallyCarries() {
        assertEquals("a & b \"c\" 'd'", HtmlText.decode("a &amp; b &quot;c&quot; &#39;d&#39;"))
        assertEquals("a & b", HtmlText.decode("a &amp;amp; b"))
        assertEquals("<tag>", HtmlText.decode("&lt;tag&gt;"))
    }

    @Test
    fun somethingThatIsNotAnEntityIsLeftAlone() {
        assertEquals("R&D and AT&T", HtmlText.decode("R&D and AT&T"))
        assertEquals("&notanentity;", HtmlText.decode("&notanentity;"))
        assertEquals("100%", HtmlText.decode("100%"))
    }

    @Test
    fun aBrokenNumberDisappearsInsteadOfShowingTheCode() {
        assertEquals("", HtmlText.decode("&#xD800;"))
        assertEquals("", HtmlText.decode("&#0;"))
    }

    @Test
    fun theWholeInstagramTitleComesOutReadable() {
        val raw = "Hamed Alidoost I Alidoost Space on Instagram&amp;#x200e;: \"&amp;#x6af;" +
            "&amp;#x627;&amp;#x647; &amp;#x628;&amp;#x647;\""
        val clean = HtmlText.decode(raw)
        assertFalse("an entity survived: $clean", clean.contains("&"))
        assertFalse("a code survived: $clean", clean.contains("#x"))
        assertTrue(clean, clean.startsWith("Hamed Alidoost I Alidoost Space on Instagram"))
        assertTrue(clean, clean.contains("گاه به"))
    }

    @Test
    fun aFileNameNeverCarriesAnEntity() {
        val name = DownloadName.forChoice(
            "Hamed Alidoost on Instagram&amp;#x200e;: \"&amp;#x6af;&amp;#x627;&amp;#x647;\"",
            "jpg",
            audioOnly = false,
        )
        assertFalse("the file name kept an entity: $name", name.contains("&"))
        assertFalse("the file name kept a mark: $name", name.contains("\u200e"))
        assertTrue(name, name.endsWith(".jpg"))
        assertTrue(name, name.contains("گاه"))
    }
}
