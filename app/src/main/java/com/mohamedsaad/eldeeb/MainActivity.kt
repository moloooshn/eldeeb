package com.mohamedsaad.eldeeb

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mohamedsaad.eldeeb.ui.AppRoot
import com.mohamedsaad.eldeeb.ui.DownloadsViewModel
import com.mohamedsaad.eldeeb.ui.DeebTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    /** A link that arrived from the share sheet or from "open with". */
    private val sharedLink = MutableStateFlow<String?>(null)

    /** A .torrent file that arrived from the share sheet or from "open with". */
    private val torrentFile = MutableStateFlow<Uri?>(null)

    /**
     * The interface reads in the language chosen in settings (or the phone's own). Wrapping
     * the base context is what makes the whole activity - Compose included - come up in it.
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.mohamedsaad.eldeeb.settings.LocaleController.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A video page goes to the overlay, not to this screen: he keeps his place in the app
        // he shared from, and the pick happens on a sheet over it.
        com.mohamedsaad.eldeeb.service.DownloadService.ensureStarted(this)
        // A relaunch hands the same intent back: the share that started this task is still on
        // it. Handling it again resolved a link he had already dealt with and put the format
        // sheet on screen by itself, which is what he saw. Only a genuinely new launch takes
        // the intent; a screen coming back from the recent list, or from a rotation, does not.
        // A download already being written is unaffected - that is restored by the engine.
        if (savedInstanceState == null) {
            if (handOffToOverlay(intent)) return
            sharedLink.value = extractLink(intent)
            torrentFile.value = extractTorrent(intent)
        }
        setContent {
            val vm: DownloadsViewModel = viewModel()
            val settings by vm.settings.collectAsState()
            val light = when (settings.themeMode) {
                "light" -> true
                "system" -> !isSystemInDarkTheme()
                else -> false
            }
            // The status bar icons have to flip with the theme, or a light screen gets
            // white icons on white.
            LaunchedEffect(light) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
            DeebTheme(mode = settings.themeMode) {
                AppRoot(
                    vm = vm,
                    sharedLink = sharedLink,
                    onSharedLinkConsumed = { sharedLink.value = null },
                    torrentFile = torrentFile,
                    onTorrentConsumed = { torrentFile.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handOffToOverlay(intent)) return
        sharedLink.value = extractLink(intent)
        torrentFile.value = extractTorrent(intent)
    }

    /**
     * True when the link was handed to the share overlay, which then owns the flow. The screen
     * is finished rather than left behind, so what he sees after the pick is the app he shared
     * from - not الديب.
     */
    private fun handOffToOverlay(intent: Intent?): Boolean {
        val link = extractLink(intent) ?: return false
        if (!com.mohamedsaad.eldeeb.media.VideoSites.isVideoPage(link)) return false
        startActivity(ShareOverlayActivity.intentFor(this, link))
        finish()
        return true
    }

    private fun extractTorrent(intent: Intent?): Uri? {
        if (intent == null) return null
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            else -> null
        } ?: return null
        val type = intent.type.orEmpty()
        val looksLikeTorrent = type == "application/x-bittorrent" ||
            uri.lastPathSegment?.endsWith(".torrent", ignoreCase = true) == true
        return if (looksLikeTorrent) uri else null
    }

    private fun extractLink(intent: Intent?): String? {
        if (intent == null) return null
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return null
        Regex("magnet:\\?\\S+").find(text)?.let { return it.value.trimEnd('.', ',', ')', ']', '"', '\'') }
        return Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', ']', '"', '\'')
    }
}
