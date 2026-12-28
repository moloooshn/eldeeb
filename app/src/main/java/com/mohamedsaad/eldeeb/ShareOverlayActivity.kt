package com.mohamedsaad.eldeeb

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import com.mohamedsaad.eldeeb.notifications.Notify
import com.mohamedsaad.eldeeb.ui.DeebTheme
import com.mohamedsaad.eldeeb.ui.ShareOverlay

/**
 * The share sheet, on its own window.
 *
 * He shares a TikTok link and stays in TikTok: this activity is translucent and has no chrome,
 * so the app he came from stays visible behind the «نزّل إيه؟» sheet. It lives only as long as
 * the resolve and the pick, then closes back into that app. The download itself is watched in
 * the notification, never by pulling him into الديب.
 */
class ShareOverlayActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.mohamedsaad.eldeeb.settings.LocaleController.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent?.getStringExtra(EXTRA_URL).orEmpty()
        if (url.isBlank()) {
            finish()
            return
        }
        // On the share flow the app screen never opens, so this window is the only place the
        // permission can be asked for. Without it the download runs with nothing to show for it.
        Notify.request(this)
        // The foreground start is refused once this window is gone and TikTok is in front
        // again, and a refused start meant no notification at all. Ask for it while visible.
        com.mohamedsaad.eldeeb.service.DownloadService.ensureStarted(this)
        val mode = (application as DeebApp).settingsStore.settings.value.themeMode
        setContent {
            DeebTheme(mode = mode) {
                ShareOverlay(
                    url = url,
                    onClose = { finish() },
                    onAllowNotifications = { Notify.request(this) },
                )
            }
        }
    }

    companion object {
        const val EXTRA_URL = "share_url"

        fun intentFor(context: Context, url: String): Intent =
            Intent(context, ShareOverlayActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
