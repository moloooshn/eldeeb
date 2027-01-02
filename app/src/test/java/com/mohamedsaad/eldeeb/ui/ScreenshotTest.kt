package com.mohamedsaad.eldeeb.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.engine.DownloadItem
import com.mohamedsaad.eldeeb.engine.EngineState
import com.mohamedsaad.eldeeb.settings.SpeedSettings
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

/**
 * Renders the real screens to PNG on the build machine. Layout, text, fonts and colours are
 * the app's own - this is the screen drawn by Skia, not a mockup - so a clipped label, an
 * overlapping row or a bad RTL alignment shows up here instead of on his phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class ScreenshotTest {

    private val out = File("build/screenshots").apply { mkdirs() }
    private val w = 1233
    private val h = 2673

    private fun drawToFile(name: String, view: View) {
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

    private fun shoot(name: String, content: @Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { DeebTheme(mode = "dark") { content() } }
        repeat(8) { shadowOf(Looper.getMainLooper()).idle() }
        drawToFile(name, activity.window.decorView)
    }

    /** A bottom sheet lives in its own window, so the screenshot comes from that window. */
    private fun shootSheet(name: String, content: @Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { DeebTheme(mode = "dark") { content() } }
        repeat(10) { shadowOf(Looper.getMainLooper()).idle() }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        val dialog = ShadowDialog.getLatestDialog()
        val view = dialog?.window?.decorView
        if (view != null) drawToFile(name, view) else File(out, "$name.MISSING").createNewFile()
    }

    private fun item(
        gid: String,
        name: String,
        total: Long,
        done: Long,
        speed: Long,
        status: DownloadItem.Status,
        conns: Int = 8,
    ) = DownloadItem(
        gid = gid, name = name, totalBytes = total, doneBytes = done, speedBps = speed,
        status = status, connections = conns, sources = 1, dir = "/storage/emulated/0/Download/ElDeeb",
        error = null, isTorrent = false, isSingleServer = true, seeders = 0,
    )

    private val sampleState = EngineState(
        running = true,
        aria2Version = "1.35.0",
        items = listOf(
            item("a1", "alnada-3.3.12-play.apk", 55_385_078, 34_112_000, 4_820_000, DownloadItem.Status.ACTIVE, 16),
            item("a6", "حلقة-البودكاست-12.mp3", 44_000_000, 18_000_000, 0, DownloadItem.Status.ERROR)
                .copy(error = "السيرفر مش بيدعم استكمال التحميل من النص.", errorRaw = "HTTP 416"),
            item("a5", "voice-note-2026-12-20.m4a", 8_900_000, 8_900_000, 0, DownloadItem.Status.COMPLETE),
            item("a4", "وثائقي-البحر.mkv", 480_000_000, 96_000_000, 0, DownloadItem.Status.PAUSED),
            item("a2", "فرح-سلمى-كليب.mp4", 220_000_000, 88_000_000, 1_310_000, DownloadItem.Status.ACTIVE, 8),
            item("a3", "أغنية-الصيف.mp3", 12_400_000, 0, 0, DownloadItem.Status.WAITING),
        ),
        totalSpeed = 6_130_000,
        peakSpeed = 11_900_000,
        speedSeries = List(40) { (3_000_000 + (it % 7) * 900_000).toLong() },
    )

    /**
     * الملفات, drawn with the files a phone would actually have. The storage numbers are a
     * fixed pair rather than the build machine's disk, because the point of the shot is the
     * layout: a bar, two numbers, three cards and a list.
     */
    @Test
    fun filesList() {
        val history = listOf(
            record("f1", "فرح-سلمى-كليب.mp4", 220_000_000, 1_700_000_000_000),
            record("f2", "حلقة-البودكاست-12.mp3", 44_000_000, 1_699_000_000_000),
            record("f3", "وثائقي-البحر.mkv", 480_000_000, 1_698_000_000_000, torrent = true),
            record("f4", "alnada-3.3.12-play.apk", 55_385_078, 1_697_000_000_000),
        )
        shoot("files-list") {
            FilesScreen(
                history = history,
                storage = com.mohamedsaad.eldeeb.files.StorageInfo(
                    totalBytes = 128_000_000_000,
                    freeBytes = 45_000_000_000,
                ),
                torrentsOnly = false,
                onToggleTorrents = {},
                onOpen = {},
            )
        }
    }

    private fun record(id: String, name: String, bytes: Long, endedAt: Long, torrent: Boolean = false) =
        com.mohamedsaad.eldeeb.history.DownloadRecord(
            id = id, name = name, url = "", dir = "/storage/emulated/0/Download",
            totalBytes = bytes, doneBytes = bytes,
            outcome = com.mohamedsaad.eldeeb.history.DownloadRecord.Outcome.COMPLETE,
            endedAt = endedAt, isTorrent = torrent,
        )

    @Test
    fun homeList() {
        shoot("home-list") {
            HomeScreen(
                state = sampleState,
                onAddClick = {},
                listState = rememberLazyListState(),
                onPause = {}, onResume = {}, onRemove = {}, onOpen = {}, onShowDetails = {},
            )
        }
    }

    @Test
    fun homeFull() {
        // Exactly the structure AppRoot builds: the screen, then the tab bar under it.
        shoot("home-full") {
            androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxSize()) {
                androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    HomeScreen(
                        state = sampleState,
                        onAddClick = {},
                        listState = rememberLazyListState(),
                        onPause = {}, onResume = {}, onRemove = {}, onOpen = {}, onShowDetails = {},
                    )
                }
                DeebBottomNav(selected = Tab.Downloads, onSelect = {})
            }
        }
    }

    /** The downloads list in the second language, with the same rows and the same numbers. */
    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun homeEnglish() {
        shoot("home-full-en") {
            androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxSize()) {
                androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    HomeScreen(
                        state = sampleState,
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
    fun homeEmpty() {
        shoot("home-empty") {
            HomeScreen(
                state = EngineState(running = true, aria2Version = "1.35.0"),
                onAddClick = {},
                listState = rememberLazyListState(),
                onPause = {}, onResume = {}, onRemove = {}, onOpen = {}, onShowDetails = {},
                // The phone's own figure, so the screen is drawn as it is on the device.
                freeBytes = 375_170_000_000L,
            )
        }
    }

    /**
     * The same empty screen in English. It draws three strings that only existed in Arabic,
     * and a free-space chip whose unit lived in the Arabic sentence: this is the picture that
     * says both are gone.
     */
    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun homeEmptyEnglish() {
        shoot("home-empty-en") {
            HomeScreen(
                state = EngineState(running = true, aria2Version = "1.35.0"),
                onAddClick = {},
                listState = rememberLazyListState(),
                onPause = {}, onResume = {}, onRemove = {}, onOpen = {}, onShowDetails = {},
                freeBytes = 375_170_000_000L,
            )
        }
    }

    @Test
    fun settings() {
        shoot("settings-index") {
            SettingsScreen(
                settings = SpeedSettings(connectionsPerFile = 64),
                state = sampleState,
                onChange = {}, onBack = {}, onOpenVip = {},
                ytDlpVersion = "2026.12.01", onUpdateYtDlp = {},
            )
        }
        shoot("settings-engine") {
            SettingsScreen(
                settings = SpeedSettings(connectionsPerFile = 64),
                state = sampleState,
                onChange = {}, onBack = {}, onOpenVip = {},
                ytDlpVersion = "2026.12.01", onUpdateYtDlp = {},
                startPage = SettingsPage.Engine,
            )
        }
    }

    /** The same screen in the second language: nothing Arabic may survive in it. */
    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun settingsEnglish() {
        shoot("settings-index-en") {
            SettingsScreen(
                settings = SpeedSettings(connectionsPerFile = 64),
                state = sampleState,
                onChange = {}, onBack = {}, onOpenVip = {},
                ytDlpVersion = "2026.12.01", onUpdateYtDlp = {},
            )
        }
        shoot("settings-engine-en") {
            SettingsScreen(
                settings = SpeedSettings(connectionsPerFile = 64),
                state = sampleState,
                onChange = {}, onBack = {}, onOpenVip = {},
                ytDlpVersion = "2026.12.01", onUpdateYtDlp = {},
                startPage = SettingsPage.Engine,
            )
        }
    }

    @Test
    fun browser() {
        shoot("browser") {
            BrowserScreen(
                onBack = {}, onSettingsClick = {},
                downloadsStrip = DownloadsStrip(count = 2, progress = 0.42f, speedBps = 6_130_000),
                onShowDownloads = {}, onDownload = {}, onDownloadPage = {},
                pageResolving = false,
                adBlockEnabled = true, allowedHosts = emptyList(), onAllowHost = {},
                isBlockedUrl = { false },
                desktopMode = false, onToggleDesktopMode = {},
                searchEngine = "google",
            )
        }
    }

    @Test
    fun addressField() {
        // The browser's own address field, RTL, with a long TikTok URL in it. If this shows
        // only the tail, then what looks like a stripped host is how the field displays an
        // LTR string inside an RTL layout.
        shoot("address-field") {
            androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = "https://www.tiktok.com/@someuser/video/7703474123741170951?_r=18&_t=8fKq2Lm",
                    onValueChange = {},
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("ابحث أو اكتب لينك", fontSize = 12.sp) },
                    textStyle = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }

    @Test
    fun bottomNav() {
        shoot("bottom-nav") {
            androidx.compose.foundation.layout.Column {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().weight(1f).background(androidx.compose.material3.MaterialTheme.colorScheme.background))
                DeebBottomNav(selected = Tab.Downloads, onSelect = {})
            }
        }
    }

    @Test
    fun bottomNavGestureBar() {
        // The inset the system adds under the bar, drawn the way a gesture-nav phone shows it:
        // a 24dp strip with the home pill in it. If the labels touch the pill, it shows here.
        shoot("bottom-nav-gesture") {
            androidx.compose.foundation.layout.Column {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().weight(1f).background(androidx.compose.material3.MaterialTheme.colorScheme.background))
                DeebBottomNav(selected = Tab.Browser, onSelect = {}, bottomInset = 24.dp)
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .background(androidx.compose.material3.MaterialTheme.colorScheme.surface),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .width(108.dp)
                            .height(4.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                            .background(androidx.compose.ui.graphics.Color(0xFFB9C6D2)),
                    )
                }
            }
        }
    }

    @Test
    fun addSheet() {
        shootSheet("add-sheet") {
            AddLinkSheet(link = "", busy = false, error = null, onLinkChange = {}, onDismiss = {}, onStart = {})
        }
    }

    @Test
    fun detailsSheet() {
        shoot("details-sheet") {
            androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surface) {
                DownloadDetailsContent(
                    item = sampleState.items[0],
                    publishedUri = null,
                    onOpen = {}, onPause = {}, onResume = {}, onRemove = {}, onDismiss = {},
                )
            }
        }
    }

    /** The add sheet and the details sheet in the second language. */
    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun sheetsEnglish() {
        shootSheet("add-sheet-en") {
            AddLinkSheet(link = "", busy = false, error = null, onLinkChange = {}, onDismiss = {}, onStart = {})
        }
        shoot("details-sheet-en") {
            androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surface) {
                DownloadDetailsContent(
                    item = sampleState.items[0],
                    publishedUri = null,
                    onOpen = {}, onPause = {}, onResume = {}, onRemove = {}, onDismiss = {},
                )
            }
        }
    }

    @Test
    fun homeHistory() {
        // The downloads screen with work running and the full history under it: today's and
        // yesterday's rows, one done, one failed, one cancelled.
        val now = System.currentTimeMillis()
        val history = listOf(
            com.mohamedsaad.eldeeb.history.DownloadRecord(
                id = "h1", name = "alnada-3.3.12-play.apk", url = "https://example.com/a.apk",
                dir = "/storage/emulated/0/Download/ElDeeb", totalBytes = 55_385_078, doneBytes = 55_385_078,
                outcome = com.mohamedsaad.eldeeb.history.DownloadRecord.Outcome.COMPLETE, endedAt = now - 90_000,
            ),
            com.mohamedsaad.eldeeb.history.DownloadRecord(
                id = "h2", name = "tiktok-video.mp4", url = "https://v16-webapp-prime.tiktok.com/x",
                dir = "/storage/emulated/0/Download/ElDeeb", totalBytes = 0, doneBytes = 0,
                outcome = com.mohamedsaad.eldeeb.history.DownloadRecord.Outcome.FAILED, endedAt = now - 900_000,
                reason = "مش قادر ألاقي السيرفر. اتأكد من النت.",
            ),
            com.mohamedsaad.eldeeb.history.DownloadRecord(
                id = "h3", name = "فرح-سلمى-كليب.mp4", url = "https://example.com/b.mp4",
                dir = "/storage/emulated/0/Download/ElDeeb", totalBytes = 220_000_000, doneBytes = 88_000_000,
                outcome = com.mohamedsaad.eldeeb.history.DownloadRecord.Outcome.CANCELED, endedAt = now - 3_600_000,
            ),
            com.mohamedsaad.eldeeb.history.DownloadRecord(
                id = "h4", name = "ubuntu-24.04.iso", url = "https://example.com/u.iso",
                dir = "/storage/emulated/0/Download/ElDeeb", totalBytes = 3_100_000_000, doneBytes = 3_100_000_000,
                outcome = com.mohamedsaad.eldeeb.history.DownloadRecord.Outcome.COMPLETE, endedAt = now - 26 * 3_600_000L,
            ),
        )
        shoot("home-history") {
            HomeScreen(
                // One live row, so the history section is on screen in the render instead of
                // sitting below the fold.
                state = sampleState.copy(items = sampleState.items.take(1), history = history),
                onAddClick = {},
                listState = rememberLazyListState(),
                onPause = {}, onResume = {}, onRemove = {}, onOpen = {}, onShowDetails = {},
            )
        }
    }

    @Test
    fun notificationCard() {
        // The notification's own RemoteViews layouts, inflated and filled the way the service
        // fills them, so this is the card Android draws - collapsed and expanded, plus the
        // small icon the status bar shows while it runs.
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val root = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundColor(0xFF101A26.toInt())
            setPadding(28, 40, 28, 28)
        }
        activity.setContentView(root)

        fun label(text: String, size: Float = 13f, top: Int = 0) {
            root.addView(android.widget.TextView(activity).apply {
                this.text = text
                setTextColor(0xFF8BA1B6.toInt())
                textSize = size
                setPadding(0, top, 0, 10)
            })
        }

        label("الشكل المصغّر في شريط الإشعارات", 12f)
        val collapsed = activity.layoutInflater.inflate(R.layout.notification_download, root, false)
        collapsed.findViewById<android.widget.TextView>(R.id.notif_title).text = "al-deeb-0.17.2.apk"
        collapsed.findViewById<android.widget.TextView>(R.id.notif_percent).text = "20%"
        collapsed.findViewById<android.widget.ProgressBar>(R.id.notif_bar).progress = 205
        root.addView(collapsed)

        label("الشكل المفتوح", 12f, 26)
        val expanded = activity.layoutInflater.inflate(R.layout.notification_download_expanded, root, false)
        expanded.findViewById<android.widget.TextView>(R.id.notif_title).text = "al-deeb-0.17.2.apk"
        expanded.findViewById<android.widget.TextView>(R.id.notif_status).text = "8.9 / 43.2 ميجا · 20%"
        expanded.findViewById<android.widget.TextView>(R.id.notif_speed).text = "247 كيلو/ث"
        expanded.findViewById<android.widget.TextView>(R.id.notif_eta).text = "باقي دقيقتين"
        expanded.findViewById<android.widget.ProgressBar>(R.id.notif_progress).progress = 205
        root.addView(expanded)

        label("أيقونة شريط الحالة أثناء النزول", 12f, 26)
        val bar = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF000000.toInt())
            setPadding(24, 12, 24, 12)
        }
        bar.addView(android.widget.TextView(activity).apply {
            text = "4:58"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 14f
        })
        bar.addView(android.view.View(activity), android.widget.LinearLayout.LayoutParams(0, 1, 1f))
        bar.addView(android.widget.ImageView(activity).apply {
            setImageResource(R.drawable.ic_stat_flame)
            setColorFilter(0xFFFFFFFF.toInt())
            layoutParams = android.widget.LinearLayout.LayoutParams(64, 64)
        })
        root.addView(bar)
        drawToFile("notification-card", activity.window.decorView)
    }


    @Test
    fun tabGrid() {
        // The Chrome-style grid: four open tabs, the second one selected, its counter in the
        // corner, and the new-tab button at the bottom.
        val tabs = listOf(
            BrowserTabInfo("tab-1", "تيك توك — الفيديو", "https://www.tiktok.com/@x/video/1", false),
            BrowserTabInfo("tab-2", "الديب — تحميل مباشر", "https://gofile.io/d/G3kJzckU", true),
            BrowserTabInfo("tab-3", "صفحة جديدة", "", false),
            BrowserTabInfo("tab-4", "GitHub — eldeeb", "https://github.com/mohamedsaadselima-cpu", false),
        )
        shoot("tab-grid") {
            androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxSize()) {
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    TabCounter(count = 4) {}
                    Spacer(Modifier.width(10.dp))
                    Text("عداد التابات جوه شريط المتصفح", fontSize = 12.sp)
                }
                androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    TabGrid(
                        tabs = tabs,
                        onSelect = {}, onClose = {}, onNewTab = {}, onDismiss = {},
                    )
                }
            }
        }
    }

    @Test
    fun detailsSheetFailed() {
        // A failed row, the way the store edge failure arrived: the Arabic sentence on top and
        // aria2's own line underneath, so a screenshot of this sheet carries the diagnosis.
        val failed = sampleState.items[0].copy(
            status = DownloadItem.Status.ERROR,
            error = com.mohamedsaad.eldeeb.PlainError.BAD_CERT,
            errorRaw = "aria2 1: SSL/TLS handshake failure: unable to get local issuer certificate",
        )
        shoot("details-sheet-failed") {
            androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surface) {
                DownloadDetailsContent(
                    item = failed,
                    publishedUri = null,
                    onOpen = {}, onPause = {}, onResume = {}, onRemove = {}, onDismiss = {},
                )
            }
        }
    }

    @Test
    fun vip() {
        shoot("vip") { VipScreen(onBack = {}) }
    }

    @Test
    fun homeError() {
        // A row that failed, carrying the Arabic sentence the engine now produces instead of
        // aria2's own English. This is the screen he sees when a link is refused.
        val broken = sampleState.copy(
            items = listOf(
                sampleState.items[0].copy(
                    status = DownloadItem.Status.ERROR,
                    speedBps = 0L,
                    doneBytes = 34_112_000L,
                    error = com.mohamedsaad.eldeeb.PlainError.REFUSED,
                ),
            ),
            totalSpeed = 0L,
        )
        shoot("home-error") {
            HomeScreen(
                state = broken,
                onAddClick = {},
                listState = rememberLazyListState(),
                onPause = {}, onResume = {}, onRemove = {}, onOpen = {}, onShowDetails = {},
            )
        }
    }

    @Test
    fun noticeBar() {
        // The bar that replaced the toast: one sentence, one action that can fix it, a close.
        shoot("notice-bar") {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
            ) {
                NoticeBar(
                    notice = Notice(
                        message = "الموقع غيّر صفحته والمستخرج مش قادر يقراها. فتحتها في المتصفح.",
                        actionLabel = "حدّث المستخرج",
                        onAction = {},
                    ),
                    onDismiss = {},
                )
            }
        }
    }

    @Test
    fun noticeBarPlain() {
        // The same bar with no action, for news that needs nothing from him.
        shoot("notice-bar-plain") {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
            ) {
                NoticeBar(notice = Notice(message = "بدأ التحميل"), onDismiss = {})
            }
        }
    }

    @Test
    fun overlayResolving() {
        // The share overlay while it works: no app screen behind it, so the wait lives here.
        shoot("overlay-resolving") {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
            ) {
                ResolvingBlock(url = "https://vt.tiktok.com/ZSGGsVk8V/", spinner = false)
            }
        }
    }

    @Test
    fun overlayFailed() {
        // The same sheet when the link cannot be read: Arabic, one way out, back to his app.
        shoot("overlay-failed") {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
            ) {
                FailedBlock(
                    message = com.mohamedsaad.eldeeb.media.ResolveError.NETWORK,
                    detail = "url: https://www.tiktok.com/@x/video/1\n" +
                        "yt-dlp: unknown\n" +
                        "first: java.net.UnknownHostException: Unable to resolve host",
                    onClose = {},
                )
            }
        }
    }

    @Test
    fun overlayFailedDetailOpen() {
        shoot("overlay-failed-detail") {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
            ) {
                FailedBlock(
                    message = com.mohamedsaad.eldeeb.media.ResolveError.NETWORK,
                    detail = "url: https://www.tiktok.com/@x/video/1\n" +
                        "yt-dlp: unknown\n" +
                        "first: java.net.UnknownHostException: Unable to resolve host \"www.tiktok.com\"\n" +
                        "retry: java.net.SocketTimeoutException: Read timed out\n" +
                        "fallback: java.lang.IllegalStateException: المستخرج مش جاهز",
                    onClose = {},
                    initialDetailOpen = true,
                )
            }
        }
    }

    @Test
    fun notificationsOff() {
        // Said on the sheet before he picks, so a download he cannot see is never a surprise.
        shoot("notifications-off") {
            androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                NotificationsOff(onAllow = {})
            }
        }
    }

    @Test
    fun statusBarIcon() {
        // The notification icon at the size a status bar draws it: a flat white silhouette or
        // it is an unreadable blob. Rendered on the dark bar colour it will sit on.
        shoot("status-bar-icon") {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Color(0xFF101014))
                    .padding(12.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.Image(
                    painter = painterResource(R.drawable.ic_stat_flame),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
                androidx.compose.foundation.layout.Spacer(Modifier.width(16.dp))
                androidx.compose.foundation.Image(
                    painter = painterResource(R.drawable.ic_stat_flame),
                    contentDescription = null,
                    modifier = Modifier.size(96.dp),
                )
            }
        }
    }

    /** The browser chrome in the second language: every chip and hint on this screen. */
    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun browserEnglish() {
        shoot("browser-en") {
            BrowserScreen(
                onBack = {}, onSettingsClick = {},
                downloadsStrip = DownloadsStrip(count = 2, progress = 0.42f, speedBps = 6_130_000),
                onShowDownloads = {}, onDownload = {}, onDownloadPage = {},
                pageResolving = false,
                adBlockEnabled = true, allowedHosts = emptyList(), onAllowHost = {},
                isBlockedUrl = { false },
                desktopMode = false, onToggleDesktopMode = {},
                searchEngine = "google",
            )
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun vipEnglish() {
        shoot("vip-en") { VipScreen(onBack = {}) }
    }

    /**
     * The same download screen in the three palettes he has to choose between: his current
     * cyan, the turquoise from the brief, and black and gold. Same rows, same numbers, only
     * the colours move - including the primary button, which carries the most colour.
     */
    @Test
    fun paletteConcepts() {
        val original = DeebPalette.current
        try {
            listOf(
                "concept-cyan" to DeebPalette.CYAN,
                "concept-turquoise" to DeebPalette.TURQUOISE,
                "concept-gold" to DeebPalette.GOLD,
            ).forEach { (name, palette) ->
                DeebPalette.current = palette
                shoot(name) {
                    androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxSize()) {
                        androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            HomeScreen(
                                state = sampleState,
                                onAddClick = {},
                                listState = rememberLazyListState(),
                                onPause = {}, onResume = {}, onRemove = {}, onOpen = {}, onShowDetails = {},
                            )
                        }
                        DeebBottomNav(selected = Tab.Downloads, onSelect = {})
                    }
                }
            }
        } finally {
            DeebPalette.current = original
        }
    }
}
