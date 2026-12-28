package com.mohamedsaad.eldeeb.ui

import android.app.Notification
import androidx.test.core.app.ApplicationProvider
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.engine.DownloadItem
import com.mohamedsaad.eldeeb.engine.EngineState
import com.mohamedsaad.eldeeb.service.DownloadNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The notification is a claim about what happened.
 *
 * Mo cleared his list, started a download that never moved a byte, and one second later the
 * shade said «التحميلات خلصت». Nothing had completed. These tests hold the wording to the
 * facts: an empty list says nothing is running, a failed row shows its own reason, and only a
 * row that actually finished may be called finished.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class NotificationHonestyTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun item(status: DownloadItem.Status, error: String? = null) = DownloadItem(
        gid = "g1",
        name = "Avengement.2019.1080p.BluRay.afllaam.com.mkv",
        totalBytes = 1_021_500_000,
        doneBytes = 0,
        speedBps = 0,
        status = status,
        connections = 0,
        sources = 0,
        dir = "/tmp",
        error = error,
        isTorrent = false,
        isSingleServer = true,
        seeders = 0,
    )

    /** The card is drawn RTL, so the text carries bidi isolates; the words are what matter. */
    private fun plain(value: CharSequence?): String =
        value.toString().replace("\u2066", "").replace("\u2068", "").replace("\u2069", "")

    private fun title(state: EngineState): String =
        plain(DownloadNotifier.build(context, state).extras.getCharSequence(Notification.EXTRA_TITLE))

    private fun text(state: EngineState): String =
        plain(DownloadNotifier.build(context, state).extras.getCharSequence(Notification.EXTRA_TEXT))

    @Test
    fun `an empty list does not claim the downloads finished`() {
        val state = EngineState(running = true, aria2Version = "1.36.0", items = emptyList())
        assertNotEquals(context.getString(R.string.notif_finished), title(state))
        assertEquals(context.getString(R.string.notif_idle), title(state))
    }

    @Test
    fun `a failed row shows its own reason and is never called finished`() {
        val reason = context.getString(R.string.err_bad_cert)
        val state = EngineState(
            running = true,
            aria2Version = "1.36.0",
            items = listOf(item(DownloadItem.Status.ERROR, reason)),
        )
        assertEquals("Avengement.2019.1080p.BluRay.afllaam.com.mkv", title(state))
        assertEquals(reason, text(state))
    }

    @Test
    fun `a finished row is the one case that may say finished`() {
        val done = item(DownloadItem.Status.COMPLETE).copy(doneBytes = 1_021_500_000, totalBytes = 1_021_500_000)
        val state = EngineState(running = true, aria2Version = "1.36.0", items = listOf(done))
        assertEquals(context.getString(R.string.notif_finished), title(state))
    }
}
