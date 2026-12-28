package com.mohamedsaad.eldeeb.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mohamedsaad.eldeeb.DeebApp

/**
 * The notification's pause/resume and cancel buttons. They call the same engine methods the
 * in-app buttons call, so the notification cannot drift from the real state.
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val gid = intent.getStringExtra(EXTRA_GID) ?: return
        val app = context.applicationContext as DeebApp
        when (intent.action) {
            ACTION_PAUSE -> app.engine.pause(gid)
            ACTION_RESUME -> app.engine.resume(gid)
            ACTION_CANCEL -> app.engine.remove(gid)
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.mohamedsaad.eldeeb.action.PAUSE"
        const val ACTION_RESUME = "com.mohamedsaad.eldeeb.action.RESUME"
        const val ACTION_CANCEL = "com.mohamedsaad.eldeeb.action.CANCEL"
        private const val EXTRA_GID = "gid"

        fun intentFor(context: Context, action: String, gid: String): PendingIntent {
            val intent = Intent(context, NotificationActionReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_GID, gid)
            }
            return PendingIntent.getBroadcast(
                context,
                (action + gid).hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
