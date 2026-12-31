package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mo: «ولية اعادة التحميل لم بتقف او تفشل بياخد وقت كبير اوي». A row that has stopped moving
 * has to be given an outcome, and a row that is still moving must never be touched.
 */
class StallWatchTest {

    private val t0 = 1_700_000_000_000L

    @Test
    fun `a running row that has not moved a byte for two minutes is stalled`() {
        val sample = StallWatch.observe(DownloadItem.Status.ACTIVE, 3_000_000L, null, t0)
        assertNotNull(sample)
        assertFalse(StallWatch.isStalled(DownloadItem.Status.ACTIVE, 3_000_000L, sample, t0 + 60_000L))
        assertTrue(StallWatch.isStalled(DownloadItem.Status.ACTIVE, 3_000_000L, sample, t0 + 120_000L))
    }

    @Test
    fun `a running row that is moving is never stalled, however long it runs`() {
        var sample = StallWatch.observe(DownloadItem.Status.ACTIVE, 1_000L, null, t0)
        var now = t0
        var bytes = 1_000L
        repeat(40) {
            now += 110_000L
            bytes += 250_000L
            assertFalse(StallWatch.isStalled(DownloadItem.Status.ACTIVE, bytes, sample, now))
            sample = StallWatch.observe(DownloadItem.Status.ACTIVE, bytes, sample, now)
        }
    }

    @Test
    fun `the clock restarts when a byte finally arrives`() {
        val first = StallWatch.observe(DownloadItem.Status.ACTIVE, 500L, null, t0)
        val later = StallWatch.observe(DownloadItem.Status.ACTIVE, 900L, first, t0 + 100_000L)
        assertNotNull(later)
        assertEquals(t0 + 100_000L, later!!.since)
        assertFalse(StallWatch.isStalled(DownloadItem.Status.ACTIVE, 900L, later, t0 + 150_000L))
    }

    @Test
    fun `waiting its turn is not a fault until the queue itself is stuck`() {
        val sample = StallWatch.observe(DownloadItem.Status.WAITING, 0L, null, t0)
        assertFalse(StallWatch.isStalled(DownloadItem.Status.WAITING, 0L, sample, t0 + 120_000L))
        assertTrue(StallWatch.isStalled(DownloadItem.Status.WAITING, 0L, sample, t0 + 900_000L))
    }

    @Test
    fun `a paused or finished row is not watched at all`() {
        for (status in listOf(
            DownloadItem.Status.PAUSED,
            DownloadItem.Status.COMPLETE,
            DownloadItem.Status.ERROR,
            DownloadItem.Status.VERIFYING,
            DownloadItem.Status.SEEDING,
        )) {
            assertNull(StallWatch.limit(status))
            assertNull(StallWatch.observe(status, 10L, null, t0))
            assertFalse(StallWatch.isStalled(status, 10L, StallWatch.Sample(10L, t0), t0 + 10_000_000L))
        }
    }

    @Test
    fun `a row seen for the first time is never stalled on that pass`() {
        assertFalse(StallWatch.isStalled(DownloadItem.Status.ACTIVE, 0L, null, t0 + 10_000_000L))
    }
}
