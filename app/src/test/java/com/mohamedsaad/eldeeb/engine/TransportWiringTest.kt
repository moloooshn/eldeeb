package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every aria2 transport path has to record the URL it was given.
 *
 * The handshake fallback needs that URL to retry a download on the phone's own stack. The first
 * version recorded it in `addDirect` only, so a download started from the UI - which goes through
 * `add` - had nothing to retry and the fallback silently never ran. That is a wiring defect a
 * unit test of either function would miss, so this test reads the source and holds the rule:
 * wherever a gid is created, the URL is remembered beside it.
 */
class TransportWiringTest {

    @Test
    fun `every addUriWithHeaders call is followed by recording the url`() {
        val source = File("src/main/java/com/mohamedsaad/eldeeb/engine/DownloadEngine.kt")
        assertTrue("engine source not found at ${source.absolutePath}", source.exists())
        val lines = source.readLines()
        val callSites = lines.withIndex().filter { it.value.contains("addUriWithHeaders(") }
        assertTrue("expected at least two transport paths", callSites.size >= 2)

        val unrecorded = callSites.filter { (index, _) ->
            val window = lines.drop(index).take(16).joinToString("\n")
            // Both maps matter: the fallback retries from urlByAriaGid, and «حاول تاني» re-adds
            // from urlByGid. A path that records one and not the other leaves a dead button.
            !window.contains("urlByAriaGid[gid] =") || !window.contains("urlByGid[gid] =")
        }
        assertTrue(
            "these aria2 add sites do not record the URL for both the handshake fallback and " +
                "retry: " + unrecorded.joinToString { "line " + (it.index + 1) },
            unrecorded.isEmpty(),
        )
    }
}
