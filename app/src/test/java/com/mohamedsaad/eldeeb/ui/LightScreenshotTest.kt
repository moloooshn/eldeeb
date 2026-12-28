package com.mohamedsaad.eldeeb.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mohamedsaad.eldeeb.engine.DownloadItem
import com.mohamedsaad.eldeeb.engine.EngineState
import com.mohamedsaad.eldeeb.history.DownloadRecord
import com.mohamedsaad.eldeeb.settings.SpeedSettings
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The same screens in daylight, drawn at 1152 px wide.
 *
 * A contrast ratio worked out from hex values is a promise. This draws the real screen with the
 * real palette and the real fonts, so the claim can be checked by looking instead of by trusting
 * arithmetic.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w384dp-h832dp-xxhdpi")
class LightScreenshotTest {

    private val out = File("build/screenshots").apply { mkdirs() }
    private val w = 1152
    private val h = 2496

    private fun draw(name: String, view: View) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        repeat(8) { shadowOf(Looper.getMainLooper()).idle() }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shootLight(name: String, content: @Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { DeebTheme(mode = "light") { content() } }
        repeat(8) { shadowOf(Looper.getMainLooper()).idle() }
        draw(name, activity.window.decorView)
    }

    private fun row(
        gid: String,
        name: String,
        total: Long,
        done: Long,
        speed: Long,
        status: DownloadItem.Status,
        error: String? = null,
        raw: String? = null,
    ) = DownloadItem(
        gid = gid, name = name, totalBytes = total, doneBytes = done, speedBps = speed,
        status = status, connections = 8, sources = 1, dir = "/storage/emulated/0/Download/ElDeeb",
        error = error, errorRaw = raw, isTorrent = false, isSingleServer = true, seeders = 0,
    )

    private val state = EngineState(
        running = true,
        aria2Version = "1.35.0",
        items = listOf(
            row("a1", "alnada-3.3.12-play.apk", 55_385_078, 34_112_000, 4_820_000, DownloadItem.Status.ACTIVE),
            row(
                "a6", "حلقة-البودكاست-12.mp3", 44_000_000, 18_000_000, 0,
                DownloadItem.Status.ERROR,
                error = "السيرفر مش بيدعم استكمال التحميل من النص.",
                raw = "HTTP 416",
            ),
        ),
        totalSpeed = 4_820_000,
        peakSpeed = 9_100_000,
        speedSeries = List(40) { (3_000_000 + (it % 7) * 900_000).toLong() },
        history = listOf(
            DownloadRecord(
                id = "h1", name = "وثائقي-البحر.mkv", url = "https://example.com/sea.mkv",
                dir = "/storage/emulated/0/Download/ElDeeb", totalBytes = 480_000_000,
                doneBytes = 480_000_000, outcome = DownloadRecord.Outcome.COMPLETE,
                endedAt = System.currentTimeMillis(),
            ),
        ),
    )

    @Test
    fun homeLight() {
        shootLight("home-light") {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    HomeScreen(
                        state = state,
                        onAddClick = {},
                        listState = rememberLazyListState(),
                        onPause = {}, onResume = {}, onRemove = {}, onOpen = {}, onShowDetails = {},
                    )
                }
                DeebBottomNav(selected = Tab.Downloads, onSelect = {})
            }
        }
    }

    @Test
    fun settingsLight() {
        shootLight("settings-light") {
            SettingsScreen(
                settings = SpeedSettings(),
                state = state,
                onChange = {}, onBack = {}, onOpenVip = {},
                ytDlpVersion = "2026.12.01", onUpdateYtDlp = {},
            )
        }
        shootLight("settings-engine-light") {
            SettingsScreen(
                settings = SpeedSettings(),
                state = state,
                onChange = {}, onBack = {}, onOpenVip = {},
                ytDlpVersion = "2026.12.01", onUpdateYtDlp = {},
                startPage = SettingsPage.Engine,
            )
        }
    }

    @Test
    fun settingsEngineDark() {
        // His phone is on dark; a screen shown to him in light only is a screen he has not seen.
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            DeebTheme(mode = "dark") {
                SettingsScreen(
                    settings = SpeedSettings(),
                    state = state,
                    onChange = {}, onBack = {}, onOpenVip = {},
                    ytDlpVersion = "2026.12.01", onUpdateYtDlp = {},
                    startPage = SettingsPage.Engine,
                )
            }
        }
        repeat(8) { shadowOf(Looper.getMainLooper()).idle() }
        draw("settings-engine-dark", activity.window.decorView)
    }

    @Test
    fun browserErrorLight() {
        shootLight("browser-error-light") {
            BrowserErrorState(
                address = "https://www.tiktok.com/@user/video/7300000000000000000",
                onRetry = {},
            )
        }
    }
}
