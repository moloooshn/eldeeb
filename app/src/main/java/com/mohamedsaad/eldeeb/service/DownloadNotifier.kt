package com.mohamedsaad.eldeeb.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import com.mohamedsaad.eldeeb.MainActivity
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.engine.DownloadItem
import com.mohamedsaad.eldeeb.engine.EngineState
import com.mohamedsaad.eldeeb.ui.Bidi
import com.mohamedsaad.eldeeb.ui.Strings
import com.mohamedsaad.eldeeb.ui.formatBytes
import com.mohamedsaad.eldeeb.ui.formatEta
import com.mohamedsaad.eldeeb.ui.formatSpeed

/**
 * Builds the one live download notification.
 *
 * Two shapes, both inside the shade's own card - the layout paints no background, because the
 * card painted inside the card is what made the previous version a dark rectangle sitting in
 * the middle of the notification list:
 *
 *  - collapsed: one compact line, the file name and its percentage, with a thin bar under it;
 *  - expanded: the tall block - name, size done / size total, percentage, speed, time left, a
 *    clear bar, and the app's own teal button for pause plus a cancel beside it.
 *
 * Colours are chosen per shade and painted on, because a RemoteViews layout cannot read the
 * card's theme: the text has to contrast with the card the shade draws, not with one of ours.
 */
object DownloadNotifier {

    // A new channel id: the first one was created at low importance, and a channel's
    // importance is fixed once created - a phone that had minimised it never shows the icon
    // in the status bar again. The old one is deleted on the next start.
    const val CHANNEL_ID = "eldeeb_downloads_v2"
    const val LEGACY_CHANNEL_ID = "eldeeb_downloads"
    const val NOTIFICATION_ID = 4110

    // The card the shade draws behind the content. Only used to prove the text is readable on
    // it; nothing is painted with these.
    private const val CARD_LIGHT = 0xFFFFFFFF.toInt()
    private const val CARD_DARK = 0xFF1C1C1E.toInt()

    private const val TITLE_LIGHT = 0xFF0B1220.toInt()
    private const val TITLE_DARK = 0xFFEAF2FB.toInt()
    private const val SUB_LIGHT = 0xFF5B6B80.toInt()
    private const val SUB_DARK = 0xFF93A8C2.toInt()
    // The notification's colour comes from the palette, not from a copy of it: when the accent
    // changed, this file kept the old cyan and the notification was the one place still wrong.
    private val ACCENT_LIGHT get() = com.mohamedsaad.eldeeb.ui.DeebPalette.EMBER_LIGHT.accent.toArgb()
    private val ACCENT_DARK get() = com.mohamedsaad.eldeeb.ui.DeebPalette.EMBER.accent.toArgb()
    private val ON_ACCENT_LIGHT get() = com.mohamedsaad.eldeeb.ui.DeebPalette.EMBER_LIGHT.onAccent.toArgb()
    private val ON_ACCENT_DARK get() = com.mohamedsaad.eldeeb.ui.DeebPalette.EMBER.onAccent.toArgb()
    private const val CANCEL_LIGHT = 0xFFDC2626.toInt()
    private const val CANCEL_DARK = 0xFFFF8A8A.toInt()

    /** What the last build produced, so a test can draw exactly what the phone gets. */
    @Volatile
    var lastCollapsed: RemoteViews? = null
        private set

    @Volatile
    var lastExpanded: RemoteViews? = null
        private set

    fun build(context: Context, state: EngineState): Notification {
        val shown = state.items.firstOrNull { it.status == DownloadItem.Status.ACTIVE }
            ?: state.items.firstOrNull { it.status == DownloadItem.Status.PAUSED }
            ?: state.items.firstOrNull { it.status == DownloadItem.Status.WAITING }
            ?: state.items.firstOrNull { it.status == DownloadItem.Status.ERROR }
        val activeCount = state.items.count { it.isRunning }
        // "التحميلات خلصت" is a claim about a transfer that finished. With nothing shown and
        // nothing completed, the honest line is that there is nothing running - a failed or
        // empty list must never read as a finished download.
        val completedCount = state.items.count { it.status == DownloadItem.Status.COMPLETE }

        val title = when {
            shown != null && activeCount > 1 -> context.getString(R.string.notif_many, activeCount)
            shown != null -> shown.name
            state.starting -> context.getString(R.string.notif_starting)
            completedCount > 0 -> context.getString(R.string.notif_finished)
            else -> context.getString(R.string.notif_idle)
        }

        val percent = ((shown?.progress ?: 0f) * 100).toInt().coerceIn(0, 100)
        val percentText = Bidi.ltr(percent.toString() + "%")
        val sizeText = shown?.let { sizeLine(it.doneBytes, it.totalBytes) }.orEmpty()
        val isPaused = shown?.status == DownloadItem.Status.PAUSED
        val indeterminate = shown == null || shown.totalBytes <= 0

        // The line under the name: what is on disk out of what is coming, and how far along.
        val statusLine = when {
            shown == null -> if (state.starting) {
                context.getString(R.string.notif_starting)
            } else if (completedCount > 0) {
                context.getString(R.string.notif_finished)
            } else {
                context.getString(R.string.notif_idle)
            }
            state.waitingForWifi -> context.getString(R.string.notif_waiting_wifi)
            shown.status == DownloadItem.Status.PAUSED -> sizeText + " · " + context.getString(R.string.notif_paused)
            shown.status == DownloadItem.Status.ERROR -> shown.error ?: context.getString(R.string.notif_failed)
            else -> sizeText + " · " + percentText
        }

        // Speed and time left have their own line on the expanded card: the numbers are the
        // reason to open it.
        val speedText = when {
            shown == null -> ""
            shown.status == DownloadItem.Status.ACTIVE -> formatSpeed(shown.speedBps)
            shown.status == DownloadItem.Status.PAUSED -> context.getString(R.string.notif_paused)
            else -> ""
        }
        val etaText = when {
            shown == null -> ""
            shown.status == DownloadItem.Status.ACTIVE -> formatEta(shown.etaSeconds)
            else -> ""
        }

        val toggleLabel = if (isPaused) {
            context.getString(R.string.notif_resume)
        } else {
            context.getString(R.string.notif_pause)
        }

        val openIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dark = isDark(context)
        val titleColor = titleColor(dark)
        val subColor = subColor(dark)
        val accentColor = accentColor(dark)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            // One static icon: his own wolf, the same drawing as the launcher and the header.
            // The progress lives in the notification's text and bar, not in the icon.
            .setSmallIcon(R.drawable.ic_stat_fox_head)
            .setLargeIcon(BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher))
            .setContentTitle(Bidi.auto(title))
            .setContentText(statusLine)
            .setColor(accentColor)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(shown != null || state.starting)
            .setAutoCancel(shown == null && !state.starting)
            .setOnlyAlertOnce(true)
            // Quiet, but not a minimised notification: the status bar keeps its icon.
            .setSilent(true)
            .setContentIntent(openIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (shown != null) {
            builder.setProgress(1000, (shown.progress * 1000).toInt().coerceIn(0, 1000), indeterminate)

            val toggleAction = if (isPaused) {
                NotificationActionReceiver.intentFor(context, NotificationActionReceiver.ACTION_RESUME, shown.gid)
            } else {
                NotificationActionReceiver.intentFor(context, NotificationActionReceiver.ACTION_PAUSE, shown.gid)
            }
            val cancelAction = NotificationActionReceiver.intentFor(
                context, NotificationActionReceiver.ACTION_CANCEL, shown.gid,
            )
            // Kept on the builder too: if a phone refuses the custom layout it falls back to
            // the standard notification, which shows these as its own buttons.
            builder.addAction(
                if (isPaused) R.drawable.ic_notif_resume else R.drawable.ic_notif_pause,
                toggleLabel,
                toggleAction,
            )
            builder.addAction(R.drawable.ic_notif_cancel, context.getString(R.string.notif_cancel), cancelAction)

            val collapsed = RemoteViews(context.packageName, R.layout.notification_download).apply {
                // Nothing painted: the shade's card shows through, so this sits in the list
                // like any other app's notification instead of as a box inside it.
                setInt(R.id.notif_root, "setBackgroundColor", Color.TRANSPARENT)
                // A name that mixes Arabic and Latin ("tiktok-فرح-سلمى.mp4") is one run, so
                // the isolate keeps its parts in the order he named the file in.
                setTextViewText(R.id.notif_title, Bidi.auto(title))
                setInt(R.id.notif_title, "setTextColor", titleColor)
                setTextViewText(R.id.notif_percent, percentText)
                setInt(R.id.notif_percent, "setTextColor", accentColor)
                setProgressBar(R.id.notif_bar, 1000, (shown.progress * 1000).toInt().coerceIn(0, 1000), indeterminate)
                setOnClickPendingIntent(R.id.notif_root, openIntent)
            }

            val expanded = RemoteViews(context.packageName, R.layout.notification_download_expanded).apply {
                setInt(R.id.notif_root, "setBackgroundColor", Color.TRANSPARENT)
                setTextViewText(R.id.notif_title, Bidi.auto(title))
                setInt(R.id.notif_title, "setTextColor", titleColor)
                setTextViewText(R.id.notif_status, statusLine)
                setInt(R.id.notif_status, "setTextColor", subColor)
                setProgressBar(R.id.notif_progress, 1000, (shown.progress * 1000).toInt().coerceIn(0, 1000), indeterminate)
                setTextViewText(R.id.notif_speed, speedText)
                setInt(R.id.notif_speed, "setTextColor", accentColor)
                setTextViewText(R.id.notif_eta, etaText)
                setInt(R.id.notif_eta, "setTextColor", subColor)
                setTextViewText(R.id.notif_toggle_button, toggleLabel)
                setInt(
                    R.id.notif_toggle_button,
                    "setTextColor",
                    if (dark) ON_ACCENT_DARK else ON_ACCENT_LIGHT,
                )
                setTextViewText(R.id.notif_cancel_button, context.getString(R.string.notif_cancel))
                setInt(R.id.notif_cancel_button, "setTextColor", if (dark) CANCEL_DARK else CANCEL_LIGHT)
                setOnClickPendingIntent(R.id.notif_toggle_button, toggleAction)
                setOnClickPendingIntent(R.id.notif_cancel_button, cancelAction)
                setOnClickPendingIntent(R.id.notif_icon, openIntent)
            }

            lastCollapsed = collapsed
            lastExpanded = expanded
            builder.setCustomContentView(collapsed)
            builder.setCustomBigContentView(expanded)
            builder.setStyle(NotificationCompat.DecoratedCustomViewStyle())
        } else {
            lastCollapsed = null
            lastExpanded = null
        }

        return builder.build()
    }

    /**
     * "8.9 من 43.2 ميجا" - the unit once, at the end, and the word «من» between the two
     * numbers so the direction cannot be misread on an Arabic line. A download that has not
     * passed a whole unit yet keeps its own unit ("940 كيلو من 43.2 ميجا"), because dropping it
     * would misstate the size.
     */
    internal fun sizeLine(doneBytes: Long, totalBytes: Long): String {
        if (totalBytes <= 0) return formatBytes(doneBytes)
        val total = stripIsolates(formatBytes(totalBytes))
        val unit = total.substringAfter(' ', "")
        val totalNumber = total.substringBefore(' ')
        val done = stripIsolates(formatBytes(doneBytes))
        val short = if (unit.isNotEmpty() && done.endsWith(unit)) {
            done.removeSuffix(unit).trim()
        } else {
            done
        }
        // "8.9 من 43.2": the word carries the direction, so no reader has to work out which
        // number is the done one. Each number keeps its own isolate, and the sentence reads
        // right to left the way the rest of the line does.
        val doneRun = if (short == done) Bidi.auto(short) else Bidi.ltr(short)
        val sentence = Strings.get(R.string.size_of_two, doneRun, Bidi.ltr(totalNumber))
        return if (unit.isEmpty()) sentence else sentence + " " + unit
    }

    private fun stripIsolates(value: String): String =
        value.replace("\u2066", "").replace("\u2069", "")

    private fun isDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /** The plain notification a phone falls back to when a custom layout is refused. */
    fun buildPlain(context: Context, state: EngineState): Notification {
        val shown = state.items.firstOrNull { it.isRunning }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fox_head)
            .setContentTitle(shown?.name ?: context.getString(R.string.notif_starting))
            .setContentText(context.getString(R.string.notif_starting))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    /** For tests: the colour the shade's card uses on each mode, which the text must beat. */
    internal fun cardColor(dark: Boolean): Int = if (dark) CARD_DARK else CARD_LIGHT
    internal fun titleColor(dark: Boolean): Int = if (dark) TITLE_DARK else TITLE_LIGHT
    internal fun subColor(dark: Boolean): Int = if (dark) SUB_DARK else SUB_LIGHT
    internal fun accentColor(dark: Boolean): Int = if (dark) ACCENT_DARK else ACCENT_LIGHT
    internal fun buttonTextColor(dark: Boolean): Int = if (dark) ON_ACCENT_DARK else ON_ACCENT_LIGHT
    internal fun isOpaque(color: Int): Boolean = Color.alpha(color) == 255
}
