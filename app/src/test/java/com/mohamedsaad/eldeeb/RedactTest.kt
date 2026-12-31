package com.mohamedsaad.eldeeb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mo, before a single log leaves the phone: «بلاش اسم الملف والرابط عشان الخصوصية».
 */
class RedactTest {

    @Test
    fun `an Arabic file name and a tiktokcdn link come out as a file and a link`() {
        val line = "NOTICE - Download complete: /storage/emulated/0/eldeeb/downloads/" +
            "صوت - صوت (3).m4a from https://v16-webapp.tiktokcdn.com/abc/def.aac?x=1&y=2"
        val clean = Redact.text(line)
        assertFalse(clean.contains("صوت"))
        assertFalse(clean.contains("tiktokcdn"))
        assertFalse(clean.contains(".m4a"))
        assertTrue(clean.contains(Redact.FILE))
        assertTrue(clean.contains(Redact.LINK))
        // The directory stays: it says where on the phone, not what he downloaded.
        assertTrue(clean.contains("/storage/emulated/0/eldeeb/downloads/"))
    }

    @Test
    fun `a latin file name loses its name and its extension`() {
        val clean = Redact.text("Download complete: videoplayback.mp4")
        assertEquals("Download complete: " + Redact.FILE, clean)
    }

    @Test
    fun `the app's own source positions survive a stack trace`() {
        val trace = "java.lang.IllegalStateException: boom\n" +
            "\tat com.mohamedsaad.eldeeb.engine.DownloadEngine.judgeRows(DownloadEngine.kt:472)\n" +
            "\tat com.mohamedsaad.eldeeb.ui.HomeScreenKt\$card\$1.invoke(HomeScreen.kt:641)\n" +
            "\tat android.os.Handler.dispatchMessage(Handler.java:106)"
        val clean = Redact.text(trace)
        assertTrue(clean.contains("DownloadEngine.kt:472"))
        assertTrue(clean.contains("HomeScreen.kt:641"))
        assertTrue(clean.contains("Handler.java:106"))
        assertTrue(clean.contains("com.mohamedsaad.eldeeb.engine.DownloadEngine"))
        assertEquals(trace, clean)
    }

    @Test
    fun `a version number is not a file name`() {
        val line = "eldeeb 0.18.13 (77) starting, CA bundle: 113 certificates, 189475 bytes"
        assertEquals(line, Redact.text(line))
    }

    @Test
    fun `every scheme is taken out, not only https`() {
        val clean = Redact.text("magnet:?xt=urn:btih:abc and ftp://host.example/a/b and http://x.y/z")
        assertFalse(clean.contains("btih"))
        assertFalse(clean.contains("host.example"))
        assertFalse(clean.contains("x.y/z"))
    }

    @Test
    fun `a name with brackets and dashes is one file, not three`() {
        val clean = Redact.text("فشل: صوت (2).m4a")
        assertEquals("فشل: " + Redact.FILE, clean)
    }

    @Test
    fun `a sentence that ends in a full stop is left alone`() {
        val line = "التحميل وقف من غير ما ينزل ولا بايت لمدة دقيقتين، فاتقفل. جرّب تحاول تاني."
        assertEquals(line, Redact.text(line))
    }

    @Test
    fun `the app's own session file keeps its name, his downloads do not`() {
        val line = "Serialized session to '/data/user/0/com.mohamedsaad.eldeeb.app/files/aria2-session.txt' successfully."
        assertEquals(line, Redact.text(line))
        val download = "/data/user/0/com.mohamedsaad.eldeeb.app/files/downloads/صوت.m4a"
        assertEquals(
            "/data/user/0/com.mohamedsaad.eldeeb.app/files/downloads/" + Redact.FILE,
            Redact.text(download),
        )
    }
}
