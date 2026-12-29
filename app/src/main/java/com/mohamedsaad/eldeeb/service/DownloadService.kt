package com.mohamedsaad.eldeeb.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mohamedsaad.eldeeb.MainActivity
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings
import com.mohamedsaad.eldeeb.DeebApp
import com.mohamedsaad.eldeeb.engine.DownloadItem
import com.mohamedsaad.eldeeb.engine.EngineState
import com.mohamedsaad.eldeeb.ui.formatBytes
import com.mohamedsaad.eldeeb.ui.formatEta
import com.mohamedsaad.eldeeb.ui.formatSpeed
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Keeps the engine alive while something is downloading and shows one live notification.
 *
 * The notification uses a custom RemoteViews layout inside the shade's own card, and the
 * standard title, text, progress and both actions are always set on the builder as well. If a
 * phone refuses the custom layout, Android falls back to those and the notification still
 * shows the real numbers and still has working pause and cancel.
 */
class DownloadService : Service() {

    /**
     * The notification is refreshed from here, on the main thread, for as long as a download
     * runs. Without a handler of its own an exception in that loop goes to the thread's default
     * handler, which on Android kills the process - a crash while a download is running, with
     * nothing on screen to say why. The handler keeps the app up and writes the reason down.
     */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, error ->
            com.mohamedsaad.eldeeb.Crash.note(this, "service", error)
        },
    )
    private var watchJob: Job? = null
    private var idleSince: Long? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as DeebApp
        app.engine.startIfNeeded()
        // A foreground start is refused in some background states on Android 12 and later, and
        // the refusal throws on the main thread: the app closed, and the download with it. The
        // notification is best-effort; the download is not.
        runCatching { startForegroundCompat(buildNotification(app.engine.state.value)) }
            .onFailure { com.mohamedsaad.eldeeb.Crash.note(this, "foreground", it) }
        if (watchJob == null) {
            watchJob = scope.launch {
                app.engine.state.collect { state ->
                    getSystemService(NotificationManager::class.java)
                        .notify(DownloadNotifier.NOTIFICATION_ID, buildNotification(state))
                    // While the engine is still booting there is nothing to show yet, and
                    // stopping here is how a download started from the share sheet ended up
                    // with no notification at all.
                    // Anything still queued keeps the notification up: a waiting download is not a
                    // finished one, and the card used to vanish between two files.
                    if (state.items.any { it.isRunning || it.status == DownloadItem.Status.WAITING } ||
                        !state.running || state.starting
                    ) {
                        idleSince = null
                    } else {
                        val since = idleSince ?: System.currentTimeMillis().also { idleSince = it }
                        if (System.currentTimeMillis() - since > 8000) {
                            // The work is over. The card stops being a foreground-service card
                            // and becomes an ordinary one he can swipe away, instead of
                            // vanishing while he is still reading the finished line.
                            runCatching {
                                stopForeground(STOP_FOREGROUND_DETACH)
                                getSystemService(NotificationManager::class.java)
                                    .notify(DownloadNotifier.NOTIFICATION_ID, buildNotification(state))
                            }
                            stopSelf()
                        }
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        watchJob?.cancel()
        watchJob = null
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(DownloadNotifier.NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(DownloadNotifier.NOTIFICATION_ID, notification)
        }
    }

    /**
     * The notification itself lives in [DownloadNotifier]: the service only decides when it
     * is posted. A build that fails still has to leave a valid notification behind, or the
     * foreground start is refused and the download runs with nothing on screen.
     */
    private fun buildNotification(state: EngineState): Notification =
        runCatching { DownloadNotifier.build(this, state) }
            .getOrElse { DownloadNotifier.buildPlain(this, state) }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(DownloadNotifier.CHANNEL_ID) != null) return
        // Default, not low: a minimised channel is where the status-bar icon goes missing.
        // The notification itself stays silent, so nothing makes a sound.
        runCatching { manager.deleteNotificationChannel(DownloadNotifier.LEGACY_CHANNEL_ID) }
        val channel = NotificationChannel(
            DownloadNotifier.CHANNEL_ID,
            Strings.get(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = Strings.get(R.string.notif_channel_desc)
            setShowBadge(true)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        
        

        /**
         * Never throws: a foreground-service start is refused in some background states, and a
         * refused notification must not take the download down with it.
         */
        fun ensureStarted(context: Context) {
            val started = runCatching {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            }.isSuccess
            // A refused start (Android 12+ blocks one from the background) used to mean no
            // service, no notification and no sign anything was downloading. Posting it from
            // here keeps the shade honest even then.
            if (!started) postDirect(context)
        }

        /** Posts the current status without a service, for when the foreground start is refused. */
        fun postDirect(context: Context) {
            runCatching {
                val app = context.applicationContext as com.mohamedsaad.eldeeb.DeebApp
                val notification = runCatching {
                    DownloadNotifier.build(app, app.engine.state.value)
                }.getOrElse { DownloadNotifier.buildPlain(app, app.engine.state.value) }
                androidx.core.app.NotificationManagerCompat.from(app)
                    .notify(DownloadNotifier.NOTIFICATION_ID, notification)
            }
        }
    }
}
