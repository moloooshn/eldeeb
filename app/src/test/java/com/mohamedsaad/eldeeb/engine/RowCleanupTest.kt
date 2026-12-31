package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rows he cancels, and the rows aria2 has forgotten. Both used to stay on screen with buttons
 * that did nothing: «الإلغاء» put the row back on the next poll, and «متابعة» had nothing to
 * continue.
 */
class RowCleanupTest {

    private fun row(gid: String, status: DownloadItem.Status = DownloadItem.Status.PAUSED) = DownloadItem(
        gid = gid,
        name = "app-release (1).apk",
        totalBytes = 43_700_000L,
        doneBytes = 0L,
        speedBps = 0L,
        status = status,
        connections = 1,
        sources = 1,
        dir = "/storage/emulated/0/Download/ElDeeb",
        error = null,
        isTorrent = false,
        isSingleServer = true,
        seeders = 0,
    )

    @Test
    fun aCancelledRowDoesNotComeBack() {
        val rows = listOf(row("a"), row("b"), row("c"))
        val shown = RowCleanup.withoutForgotten(rows, setOf("b"))
        assertEquals(listOf("a", "c"), shown.map { it.gid })
    }

    @Test
    fun withNothingCancelledEveryRowStays() {
        val rows = listOf(row("a"), row("b"))
        assertEquals(rows, RowCleanup.withoutForgotten(rows, emptySet()))
    }

    @Test
    fun aRowTheEngineNoLongerHasIsDropped() {
        val rows = listOf(row("aria"), row("stream").copy(isHls = true), row("blob").copy(isBlob = true))
        val shown = RowCleanup.withoutGone(rows, known = setOf("aria")) { it.isHls || it.isBlob }
        assertEquals(listOf("aria", "stream", "blob"), shown.map { it.gid })
        val gone = RowCleanup.withoutGone(listOf(row("stale")), known = emptySet()) { false }
        assertTrue("a row aria2 does not know and the app is not fetching is gone", gone.isEmpty())
    }

    @Test
    fun aPausedRowWithNoLinkCannotBeResumed() {
        assertTrue(RowCleanup.cannotResume(row("a"), null))
        assertTrue(RowCleanup.cannotResume(row("a", DownloadItem.Status.ERROR), "  "))
    }

    @Test
    fun aRowWithItsLinkCanAlwaysBeTriedAgain() {
        assertFalse(RowCleanup.cannotResume(row("a"), "https://example.com/app-release.apk"))
        assertFalse(RowCleanup.cannotResume(row("a", DownloadItem.Status.ACTIVE), null))
        assertFalse(RowCleanup.cannotResume(null, null))
    }
}
