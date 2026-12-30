package com.mohamedsaad.eldeeb.ui

import android.content.ClipData
import com.mohamedsaad.eldeeb.R
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.annotation.SuppressLint
import android.os.Handler
import android.os.Message
import android.webkit.JavascriptInterface
import android.os.Looper
import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.View
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.widget.FrameLayout
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.media.VideoSites
import com.mohamedsaad.eldeeb.net.Session
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

/** A media file the page asked for, kept so the user can choose it. */
/** One line of truth about the queue, shown under the address bar while browsing. */
data class DownloadsStrip(val count: Int, val progress: Float, val speedBps: Long)

data class CaughtMedia(
    val url: String,
    val kind: String,
    val host: String,
    val isStream: Boolean,
    /** A name a person can read: Content-Disposition, else the file name, else host and type. */
    val name: String,
    /** Total bytes when the probe learned them, 0 when the server did not say. */
    val sizeBytes: Long,
    /** The poster the page itself declared for its video, when it declared one. */
    val poster: String?,
)

private const val DESKTOP_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

/**
 * Hiding what the blocker refused. A blocked request leaves a hole - an empty iframe, a
 * 300x250 box - and a page full of holes looks broken rather than clean. This collapses the
 * usual ad containers by the names the ad networks give them, and it runs again a few seconds
 * later for the slots that are inserted after load.
 */
private const val COSMETIC_SCRIPT = "(function(){try{" +
    "var css='ins.adsbygoogle,iframe[src*=\"doubleclick\"],iframe[src*=\"/ads\"]," +
    "iframe[src*=\"googlesyndication\"],[id^=\"google_ads\"],[id*=\"div-gpt-ad\"]," +
    "[id*=\"ad-slot\"],[class*=\"ad-slot\"],[class*=\"adsbox\"],[class*=\"ad-banner\"]," +
    "[id*=\"banner-ad\"],[class*=\"sponsored\"],[class*=\"advert\"]" +
    "{display:none!important;height:0!important;min-height:0!important;margin:0!important;padding:0!important;}';" +
    "var s=document.createElement('style');s.textContent=css;" +
    "(document.head||document.documentElement).appendChild(s);" +
    "var sweep=function(){try{" +
    "var f=document.querySelectorAll('iframe');" +
    "for(var i=0;i<f.length;i++){var w=f[i].width,h=f[i].height;" +
    "if((w==='300'&&h==='250')||(w==='728'&&h==='90')||(w==='160'&&h==='600')||(w==='320'&&h==='50')){" +
    "f[i].style.display='none';}}" +
    "var e=document.querySelectorAll('div,section,aside');" +
    "for(var j=0;j<e.length;j++){var t=(e[j].className||'')+' '+(e[j].id||'');" +
    "if(/(^|[^a-z])(ad|ads|adbox|adslot|adunit|advert|sponsor|promo-box)([^a-z]|$)/i.test(t)&&e[j].children.length<6&&" +
    "e[j].offsetHeight>0&&e[j].offsetHeight<400){e[j].style.display='none';}}" +
    "}catch(x){}};" +
    "sweep();setTimeout(sweep,1200);setTimeout(sweep,4000);" +
    "}catch(e){}})()"

private val MEDIA_EXTENSIONS = listOf("mp4", "webm", "m4a", "mp3", "mov", "m4v", "aac", "ogg", "flac", "mkv", "m3u8", "mpd")

/**
 * A small browser: an address bar, a page, an ad blocker that can be switched off per site,
 * and a catcher that notices media the page itself requests.
 *
 * All three live on the same request path, in one order that cannot cross wires:
 *   1. media requests are recorded and always let through - the catcher never blocks;
 *   2. everything else is offered to the host list, and blocked only if a rule matches;
 *   3. anything the page wants to download goes to our queue through WebView's own callback.
 */
/** Shortens a long address in the middle, keeping the site at the front and the id at the end. */
internal fun middleEllipsis(text: String, limit: Int): String {
    if (text.length <= limit) return text
    val keepHead = limit * 2 / 3
    val keepTail = limit - keepHead - 1
    return text.take(keepHead) + "\u2026" + text.takeLast(keepTail)
}

/**
 * The page that never arrived, as a state of its own.
 *
 * It covers the whole area on purpose: WebView draws its own English error page underneath, and
 * a card floating over it read as a notice rather than a failure. It is a separate composable so
 * the screenshot harness can draw exactly what he sees.
 */
@Composable
fun BrowserErrorState(
    address: String,
    onRetry: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = Strings.get(R.string.browser_page_failed),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = Strings.get(R.string.browser_page_failed_hint),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        // One line, pinned LTR, cut in the middle: the head says which site and the tail is the
        // id he would need. The end is what an ordinary ellipsis would have eaten.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = middleEllipsis(address, 44),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
        }
        Row(
            modifier = Modifier.padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onRetry) {
                Text(Strings.get(R.string.browser_retry), fontSize = 13.sp)
            }
            // Not a second "try again": this one takes the address somewhere it can be pasted,
            // which is the only other thing that helps when the page will not open here.
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(address)) }) {
                Text(Strings.get(R.string.home_copy_url), fontSize = 13.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    onBack: () -> Unit,
    onSettingsClick: () -> Unit,
    onDownload: (String) -> Unit,
    onDownloadPage: (String) -> Unit,
    pageResolving: Boolean,
    downloadsStrip: DownloadsStrip?,
    onShowDownloads: () -> Unit,
    adBlockEnabled: Boolean,
    /** Pictures in the page: off unless he turned them on in Settings. */
    imagesEnabled: Boolean = false,
    allowedHosts: List<String>,
    onAllowHost: (String) -> Unit,
    isBlockedUrl: (String) -> Boolean,
    /** The same question with the request's page and kind, for the rules that carry a condition. */
    isBlockedRequest: (String, String?, com.mohamedsaad.eldeeb.net.AdBlock.RequestType) -> Boolean = { url, _, _ -> isBlockedUrl(url) },
    desktopMode: Boolean,
    onToggleDesktopMode: () -> Unit,
    searchEngine: String = "google",
    /** A page to open on arrival, set when the extractor could not read a link. */
    openUrl: String? = null,
    onOpenUrlConsumed: () -> Unit = {},
    onBlobStart: (String, Long, Int) -> String = { _, _, _ -> "" },
    onBlobChunk: (String, Int, String) -> Unit = { _, _, _ -> },
    onBlobFinish: (String) -> Unit = {},
    onBlobFail: (String, String) -> Unit = { _, _ -> },
    /** False while another tab is showing: the page is kept but its timers are paused. */
    visible: Boolean = true,
    /** The tab counter, drawn at the start of the top row. */
    tabsButton: @Composable () -> Unit = {},
    /** The tab strip, drawn above the address bar by the owner of the tabs. */
    tabStrip: @Composable () -> Unit = {},
    /** A URL this tab was opened with: a popup that belongs in a background tab. */
    initialUrl: String? = null,
    /** Opens [url] in a new background tab instead of taking over this page. */
    onOpenBackgroundTab: (String) -> Unit = {},
    /** Reports the page this tab is on, so the tab grid can name it. */
    onPageInfo: (url: String, title: String) -> Unit = { _, _ -> },
) {
    var address by remember { mutableStateOf("") }
    var caught by remember { mutableStateOf<String?>(null) }
    var pageFileLink by remember { mutableStateOf<String?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    // A URL that arrives before the WebView exists is held here and loaded the moment it does.
    var pendingGo by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    var blockedCount by remember { mutableIntStateOf(0) }
    // The page's own fullscreen video. The WebView hands us the view it wants shown; until it
    // is put in the window, the player's fullscreen button does nothing at all.
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    val fullscreenCallback = remember { java.util.concurrent.atomic.AtomicReference<WebChromeClient.CustomViewCallback?>() }
    // A page that never arrived is a fact to show, not WebView's English error page.
    var pageFailed by remember { mutableStateOf(false) }
    // True while a page is still arriving, so the toolbar can offer stop instead of reload.
    var loading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val hostActivity = context as? Activity
    var media by remember { mutableStateOf<List<CaughtMedia>>(emptyList()) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var mobileUserAgent by remember { mutableStateOf("") }
    var longPressUrl by remember { mutableStateOf<String?>(null) }
    var pagePoster by remember { mutableStateOf<String?>(null) }
    // Blocked requests are counted on the WebView's request thread and flushed at most twice a
    // second: posting one state write per blocked request was hundreds of recompositions a page.
    val blockedSeen = remember { AtomicInteger(0) }
    // Three probes at a time, queued. One thread per media URL starved the page it was reading.
    val probeExecutor = remember { Executors.newFixedThreadPool(3) }
    DisposableEffect(Unit) {
        onDispose { probeExecutor.shutdownNow() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            val seen = blockedSeen.getAndSet(0)
            if (seen > 0) blockedCount += seen
        }
    }
    // The WebView and its client are created once. These hold the current values so a switch
    // flipped in Settings reaches the page that is already open, on its next request.
    val liveAdBlock = rememberUpdatedState(adBlockEnabled)
    val liveImages = rememberUpdatedState(imagesEnabled)
    val liveAllowedHosts = rememberUpdatedState(allowedHosts)
    val liveIsBlockedUrl = rememberUpdatedState(isBlockedUrl)
    val liveIsBlockedRequest = rememberUpdatedState(isBlockedRequest)
    // The page a request came from, as the page itself sees it: this is what tells a
    // third-party rule from a first-party one.
    val livePageUrl = rememberUpdatedState(address)
    val liveDesktop = rememberUpdatedState(desktopMode)
    // URLs we have already asked the server about, so a page that requests the same file
    // repeatedly does not turn into repeated network calls.
    val probedUrls = remember { Collections.synchronizedSet(HashSet<String>()) }
    val pageBackgroundArgb = MaterialTheme.colorScheme.background.toArgb()

    // The agent only changes what the site sends back; the request path below - media catcher
    // and ad blocker - is untouched by it, so both keep working in desktop mode.
    val userAgent = if (desktopMode) DESKTOP_AGENT else mobileUserAgent
    LaunchedEffect(adBlockEnabled) {
        blockedCount = 0
        webView?.reload()
    }
    LaunchedEffect(imagesEnabled) {
        webView?.settings?.apply {
            blockNetworkImage = !imagesEnabled
            loadsImagesAutomatically = imagesEnabled
        }
        if (imagesEnabled) webView?.reload()
    }
    LaunchedEffect(desktopMode, webView) {
        val view = webView ?: return@LaunchedEffect
        if (mobileUserAgent.isBlank()) return@LaunchedEffect
        view.settings.userAgentString = userAgent
        Session.setDesktop(desktopMode)
        view.reload()
    }

    val currentHost = runCatching { Uri.parse(address).host.orEmpty() }.getOrDefault("")
    val allowedHere = allowedHosts.any { it.equals(currentHost, ignoreCase = true) }

    /** Leaves fullscreen: puts the page back, the bars back, and the phone the right way up. */
    fun exitFullscreen() {
        val view = fullscreenView ?: return
        fullscreenView = null
        fullscreenCallback.getAndSet(null)?.onCustomViewHidden()
        hostActivity?.let { activity ->
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            val window = activity.window
            WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
        (view.parent as? android.view.ViewGroup)?.removeView(view)
    }

    /** Enters fullscreen for the player's own view, in landscape with the bars out of the way. */
    fun enterFullscreen(view: View, callback: WebChromeClient.CustomViewCallback?) {
        fullscreenCallback.set(callback)
        fullscreenView = view
        hostActivity?.let { activity ->
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            val window = activity.window
            WindowCompat.getInsetsController(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }

    // Back leaves the video, not the page. And nothing may leave the overlay behind: a page
    // that navigates away, or a player that closes itself, both come back through here.
    BackHandler(enabled = fullscreenView != null) { exitFullscreen() }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && fullscreenView != null) exitFullscreen()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) { onDispose { exitFullscreen() } }

    fun go(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        // One field, two jobs, the way every browser does it: a link opens, anything else is a
        // search. "example.com" counts as a link even without the scheme.
        val url = if (looksLikeUrl(text)) {
            if (text.startsWith("http://") || text.startsWith("https://") ||
                text.startsWith("about:") || text.startsWith("file:")
            ) {
                text
            } else {
                "https://$text"
            }
        } else {
            searchUrl(searchEngine, text)
        }
        address = url
        caught = null
        blockedCount = 0
        media = emptyList()
        val view = webView
        if (view == null) pendingGo = url else view.loadUrl(url)
    }

    // The view is created inside AndroidView, after the first composition: a URL handed in
    // from outside waits for it rather than being dropped.
    LaunchedEffect(webView) {
        val view = webView ?: return@LaunchedEffect
        val queued = pendingGo ?: return@LaunchedEffect
        pendingGo = null
        view.loadUrl(queued)
    }

    LaunchedEffect(openUrl) {
        val target = openUrl ?: return@LaunchedEffect
        if (target.isNotBlank()) go(target)
        onOpenUrlConsumed()
    }

    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }

    /**
     * Nothing starts from the browser without this: the sheet shows what the file is before
     * anything reaches the list. A second trigger while one is open is ignored rather than
     * stacking two sheets or starting two downloads.
     */
    fun requestDownload(url: String) {
        if (pendingDownload != null) return
        val key = "url:" + url
        pendingDownload = PendingDownload(key = key, name = fileNameOf(url), sizeBytes = -1L, url = url, isBlob = false)
        val agent = if (liveDesktop.value) DESKTOP_AGENT else mobileUserAgent
        probeExecutor.execute {
            // A pool thread with no guard is a crash waiting for a bad connection: an exception
            // here goes to the default uncaught handler and takes the app with it.
            val (size, name) = try {
                probeDownload(url, agent)
            } catch (failed: Throwable) {
                com.mohamedsaad.eldeeb.Crash.note(context, "probe", failed)
                return@execute
            }
            Handler(Looper.getMainLooper()).post {
                val current = pendingDownload
                if (current != null && current.key == key) {
                    pendingDownload = current.copy(
                        sizeBytes = if (size > 0L) size else current.sizeBytes,
                        name = name ?: current.name,
                    )
                }
            }
        }
    }

    /**
     * A popup is never rendered. Its first URL is taken here and routed the same way a
     * navigation is: a file goes to the downloader, a page is opened in this view, and an
     * ad host is dropped on purpose. Nothing is swallowed silently.
     */
    // A tab born from a popup starts on the address it was opened with, once.
    val startUrl = remember { initialUrl }
    LaunchedEffect(startUrl) {
        if (!startUrl.isNullOrBlank() && address.isBlank()) {
            address = startUrl
            go(startUrl)
        }
    }

    fun routePopupUrl(url: String) {
        val uri = runCatching { java.net.URI(url) }.getOrNull()
        val scheme = uri?.scheme?.lowercase().orEmpty()
        if (scheme == "blob") return // a blob popup has no URL to fetch; the bridge owns those
        if (scheme != "http" && scheme != "https") return
        val host = uri?.host.orEmpty().lowercase()
        if (isBlockedUrl(url)) {
            blockedSeen.incrementAndGet()
            return
        }
        if (isFileHostDownload(url) || looksLikeFileUrl(url)) {
            requestDownload(url)
            return
        }
        // Containment, not refusal: the page he is reading keeps its place and its history,
        // and the window the page opened lands in a tab of its own that he can close.
        onOpenBackgroundTab(url)
    }

    // Back, once, for both the arrow and the system gesture.
    //
    // The handler is registered for the tab on screen only. Every tab stays composed, so an
    // always-on handler meant the last tab to be composed answered a back press meant for the
    // tab he was looking at: the visible page did not move, and a hidden tab's history was
    // consumed instead.
    //
    // The rule: page history first; when there is none, leave the browser - and say so once
    // before leaving, because a browser that closes on the first press feels like a crash.
    var exitArmed by remember { mutableStateOf(false) }
    LaunchedEffect(exitArmed) {
        if (exitArmed) {
            delay(2000)
            exitArmed = false
        }
    }
    fun backOnce() {
        val view = webView
        if (view != null && view.canGoBack()) {
            view.goBack()
            return
        }
        if (exitArmed) {
            exitArmed = false
            onBack()
        } else {
            exitArmed = true
            android.widget.Toast.makeText(
                context,
                Strings.get(R.string.browser_back_exit_hint),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    BackHandler(enabled = visible) { backOnce() }

    // The screen is kept composed across tab switches, so this disposer only runs when the
    // app itself goes away. Destroying the WebView here on every tab switch is what lost the
    // page he was on.
    DisposableEffect(Unit) {
        onDispose {
            webView?.stopLoading()
            webView?.destroy()
        }
    }

    // Off screen is not gone: the page keeps its DOM and history, but its timers stop, so a
    // video he left playing does not keep running while he is on the downloads tab.
    LaunchedEffect(visible) {
        val view = webView ?: return@LaunchedEffect
        if (visible) {
            view.onResume()
            view.resumeTimers()
        } else {
            view.onPause()
            view.pauseTimers()
        }
    }

    // The player's fullscreen view, in its own window so it covers the app's chrome too.
    // Closing it, or Back, or the page navigating away, all come back through exitFullscreen.
    fullscreenView?.let { player ->
        Dialog(
            onDismissRequest = { exitFullscreen() },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(
                    factory = { ctx -> FrameLayout(ctx).apply { addView(player) } },
                    modifier = Modifier.fillMaxSize(),
                )
                IconButton(
                    onClick = { exitFullscreen() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = Strings.get(R.string.browser_exit_fullscreen),
                        tint = Color.White,
                    )
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column {
                tabStrip()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabsButton()
                    // The arrow and the system back must do the same thing: page history first,
                    // then out of the browser.
                    IconButton(onClick = { backOnce() }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = Strings.get(R.string.browser_back),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        onClick = { webView?.let { if (it.canGoForward()) it.goForward() } },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = Strings.get(R.string.browser_forward),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    // One button, two jobs: while the page is arriving it stops it, otherwise it
                    // reloads. Without it the only way to retry a stuck page was to retype the
                    // address.
                    IconButton(
                        onClick = {
                            val view = webView ?: return@IconButton
                            if (loading) {
                                view.stopLoading()
                                loading = false
                            } else {
                                view.reload()
                            }
                        },
                    ) {
                        Icon(
                            if (loading) Icons.Filled.Close else Icons.Filled.Refresh,
                            contentDescription = Strings.get(
                                if (loading) R.string.browser_stop else R.string.browser_reload,
                            ),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text(Strings.get(R.string.browser_search_label), fontSize = 12.sp) },
                        placeholder = { Text(Strings.get(R.string.browser_search_hint), fontSize = 13.sp) },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(onGo = { go(address) }),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { go(address) }, modifier = Modifier.height(52.dp)) {
                        Text(Strings.get(R.string.browser_go), fontSize = 14.sp)
                    }
                }

                if (true) {
                    // Wrapped, not scrolled: the row used to run off the right edge, and the chip
                    // that downloads the video was the first thing to disappear.
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Chip(if (desktopMode) Strings.get(R.string.browser_mode_desktop) else Strings.get(R.string.browser_mode_mobile)) { onToggleDesktopMode() }
                        if (media.isNotEmpty()) {
                            Chip(Strings.get(R.string.browser_media_count, dedupeMedia(media).size)) { showMediaSheet = true }
                        }
                        pageFileLink?.let { link ->
                            Chip(Strings.get(R.string.browser_download_this_file)) { requestDownload(link) }
                        }
                        // These pages never expose a URL with an extension, so the catcher
                        // above cannot see their video. The page itself is the way in.
                        if (VideoSites.isVideoPage(address)) {
                            Chip(if (pageResolving) Strings.get(R.string.browser_fetching_formats) else Strings.get(R.string.browser_download_this_video)) {
                                if (!pageResolving) onDownloadPage(address)
                            }
                        }
                        if (blockedCount > 0) {
                            Text(
                                text = Strings.get(R.string.browser_ads_blocked, Bidi.ltr(blockedCount)),
                                style = TabularNumbers,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (adBlockEnabled && currentHost.isNotBlank() && !allowedHere) {
                            Chip(Strings.get(R.string.browser_allow_host)) { onAllowHost(currentHost) }
                        }
                    }
                }

                // A strip, not a panel: one line and a hairline bar, and it goes to the list.
                if (downloadsStrip != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onShowDownloads),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = Strings.get(R.string.browser_strip_downloading, Bidi.ltr(downloadsStrip.count)),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = formatSpeed(downloadsStrip.speedBps),
                                style = TabularNumbers,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = formatPercent(downloadsStrip.progress),
                                style = TabularNumbers,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { downloadsStrip.progress },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                }
            }
        }

        if (progress in 0.01f..0.99f) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surface,
            )
        }

        caught?.let { url ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = Strings.get(R.string.browser_link_added),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = url,
                            // The whole line is a URL: give it its own left-to-right direction
                            // rather than wrapping a Latin run inside an Arabic paragraph.
                            style = TextStyle(textDirection = TextDirection.Ltr),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onBack) { Text(Strings.get(R.string.browser_see_downloads)) }
                }
            }
        }

        if (address.isBlank()) {
            Text(
                text = Strings.get(R.string.browser_empty_hint),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp),
            )
        }

        Box(modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            if (pageFailed) {
                BrowserErrorState(
                    address = address,
                    onRetry = {
                        pageFailed = false
                        webView?.reload()
                    },
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxSize().clipToBounds(),
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(pageBackgroundArgb)
                        mobileUserAgent = settings.userAgentString.orEmpty()
                        if (desktopMode) settings.userAgentString = DESKTOP_AGENT
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        // Pictures are most of a page's weight and none of what he came for.
                        // Off unless he asks in Settings; the page still lays out and the
                        // links are all there.
                        settings.blockNetworkImage = !liveImages.value
                        settings.loadsImagesAutomatically = liveImages.value
                        // Nothing plays by itself: a page that starts a video costs data and
                        // holds the decoder while he is only looking for a link.
                        settings.mediaPlaybackRequiresUserGesture = true
                        // Popups are offered to onCreateWindow instead of being dropped silently.
                        settings.setSupportMultipleWindows(true)
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        // An embedded player on another domain needs its cookies or it never
                        // plays, and a player that never plays is a video nothing can catch.
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        // An https page whose player pulls http media is blocked by the default
                        // and says nothing about it.
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        Session.adopt(this)
                        Session.setDesktop(desktopMode)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val target = request.url
                                val scheme = target.scheme ?: return true
                                if (scheme != "http" && scheme != "https") return true
                                // A page that redirects itself to an ad host is the usual way
                                // an ad gets in front of a video. The navigation dies here.
                                if (liveAdBlock.value) {
                                    val targetHost = target.host.orEmpty()
                                    val allowed = liveAllowedHosts.value.any { it.equals(targetHost, ignoreCase = true) }
                                    if (!allowed && liveIsBlockedUrl.value(target.toString())) {
                                        blockedSeen.incrementAndGet()
                                        return true
                                    }
                                }
                                // The page's own download button navigates to a file host link.
                                // Handing it to the app keeps the page's cookies on the request;
                                // letting the WebView follow it loses the file whenever the host
                                // answers with a redirect to an HTML page instead of the bytes.
                                val url = target.toString()
                                if (isFileHostDownload(url)) {
                                    requestDownload(url)
                                    return true
                                }
                                return false
                            }

                            override fun shouldInterceptRequest(
                                view: WebView,
                                request: WebResourceRequest,
                            ): WebResourceResponse? {
                                val url = request.url.toString()
                                val host = request.url.host.orEmpty()
                                if (isMediaUrl(url)) {
                                    // An extension is a guess. Before the chip appears we ask the
                                    // server what the file is: a page that merely links to a
                                    // download must not claim it has a video.
                                    if (probedUrls.add(url)) {
                                        // The probe is the page's own request or it is nothing:
                                        // a CDN that checks Referer, cookies or the player's UA
                                        // answers a bare request with 403 and the row never appears.
                                        val headers = LinkedHashMap<String, String>()
                                        headers.putAll(Session.headersFor(url))
                                        headers["User-Agent"] = if (liveDesktop.value) DESKTOP_AGENT else mobileUserAgent
                                        Session.cookieHeaderFor(url)?.let { headers["Cookie"] = it }
                                        val referer = address
                                        if (referer.startsWith("http")) headers["Referer"] = referer
                                        probeExecutor.execute {
                                            // Same guard: this runs on the same pool, on a
                                            // page that can request anything at any time.
                                            val probed = try {
                                                probeMedia(url, headers)
                                            } catch (failed: Throwable) {
                                                com.mohamedsaad.eldeeb.Crash.note(context, "probe", failed)
                                                null
                                            }
                                            if (probed != null) {
                                                Handler(Looper.getMainLooper()).post {
                                                    if (media.none { it.url == url } && media.size < 24) {
                                                        media = media + CaughtMedia(
                                                            url = url,
                                                            kind = probed.kind,
                                                            host = host,
                                                            isStream = probed.isStream,
                                                            name = probed.name
                                                                ?: fileNameOf(url).takeIf { it.contains('.') }
                                                                ?: (host + " · " + probed.kind),
                                                            sizeBytes = probed.sizeBytes,
                                                            poster = pagePoster,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    return null // media is never blocked, never delayed
                                }
                                if (!liveAdBlock.value) return null
                                if (liveAllowedHosts.value.any { it.equals(host, ignoreCase = true) }) return null
                                // What kind of request this is, and which page it came from:
                                // a rule that carries `$script` or `$third-party` is only
                                // right if it is told both.
                                val kind = com.mohamedsaad.eldeeb.net.AdBlock.typeOf(
                                    isMainFrame = request.isForMainFrame,
                                    destination = request.requestHeaders.anyHeader("sec-fetch-dest"),
                                    accept = request.requestHeaders.anyHeader("accept"),
                                    url = url,
                                )
                                if (!liveIsBlockedRequest.value(url, livePageUrl.value, kind)) return null
                                blockedSeen.incrementAndGet()
                                return WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    ByteArrayInputStream(ByteArray(0)),
                                )
                            }

                            override fun onReceivedError(
                                view: WebView,
                                request: WebResourceRequest,
                                error: WebResourceError,
                            ) {
                                if (request.isForMainFrame) pageFailed = true
                            }

                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                pageFailed = false
                                loading = true
                                // A page that navigates away takes its player with it.
                                if (fullscreenView != null) exitFullscreen()
                                if (url != null && url != "about:blank") {
                                    address = url
                                    onPageInfo(url, view.title.orEmpty())
                                    // The downloader needs to know which page a file came from.
                                    Session.setPage(url)
                                    Session.setPageTitle(view.title.orEmpty())
                                }
                                blockedCount = 0
                                blockedSeen.set(0)
                                pagePoster = null
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                loading = false
                                // WebView calls this even when it is showing its own error page,
                                // so clearing the failure here hid the Arabic card and left
                                // WebView English page in its place. It is cleared when the
                                // next page starts, and not before.
                                // Read-only DOM query: the page cannot call anything back, and
                                // nothing is exposed to it. We only take the poster it declared.
                                val script = "(function(){try{" +
                                    "var v=document.querySelector('video');" +
                                    "if(v&&v.poster)return v.poster;" +
                                    "var m=document.querySelector('meta[property=\"og:image\"]');" +
                                    "if(m&&m.content)return m.content;" +
                                    "var t=document.querySelector('meta[name=\"twitter:image\"]');" +
                                    "if(t&&t.content)return t.content;" +
                                    "return '';}catch(e){return '';}})()"
                                // Second route, independent of any click: if the finished page
                                // carries a direct file link, offer it. Only unambiguous links
                                // (absolute, with a file extension) become a chip.
                                val linkScript = "(function(){try{" +
                                    "var re=/\\.(apk|zip|rar|7z|iso|pdf|docx?|xlsx?|mp4|mkv|mp3|m4a|torrent)$/i;" +
                                    "var a=document.querySelectorAll('a[href]');" +
                                    "for(var i=0;i<a.length;i++){var h=a[i].href;" +
                                    "if(!h||h.indexOf('http')!==0)continue;" +
                                    "if(h.indexOf('javascript:')===0)continue;" +
                                    "var p=h.split('?')[0];if(re.test(p))return h;}" +
                                    "return '';}catch(e){return '';}})()"
                                view.evaluateJavascript(BLOB_SCRIPT, null)
                                if (liveAdBlock.value) view.evaluateJavascript(COSMETIC_SCRIPT, null)
                                view.evaluateJavascript(linkScript) { raw ->
                                    val found = raw.orEmpty().trim().trim('"')
                                        .replace("\\/", "/")
                                    pageFileLink = if (found.startsWith("http")) found else null
                                }
                                view.evaluateJavascript(script) { raw ->
                                    val cleaned = raw.orEmpty().trim().trim('"')
                                        .replace("\\/", "/")
                                    if (cleaned.startsWith("http")) {
                                        pagePoster = cleaned
                                        // Rows caught before the page finished have no poster
                                        // yet; fill them in rather than leaving a blank tile.
                                        media = media.map { row ->
                                            if (row.poster == null) row.copy(poster = cleaned) else row
                                        }
                                    }
                                }
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: Message?,
                            ): Boolean {
                                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                // The popup exists only to tell us where it was going. It is
                                // destroyed as soon as the first URL arrives, so a site that
                                // navigates its popup twice still yields one decision and no
                                // leaked window.
                                val popup = WebView(context)
                                popup.settings.javaScriptEnabled = true
                                popup.webViewClient = object : WebViewClient() {
                                    private var taken = false
                                    override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                                        if (!taken) {
                                            taken = true
                                            val target = request.url.toString()
                                            Handler(Looper.getMainLooper()).post {
                                                routePopupUrl(target)
                                                v.stopLoading()
                                                v.destroy()
                                            }
                                        }
                                        return true
                                    }
                                }
                                // A popup that opens and never navigates is an ad window: it is
                                // counted and destroyed, so nothing flashes on screen.
                                Handler(Looper.getMainLooper()).postDelayed({
                                    if (popup.url.isNullOrBlank()) {
                                        blockedSeen.incrementAndGet()
                                        popup.stopLoading()
                                        popup.destroy()
                                    }
                                }, 1200)
                                transport.webView = popup
                                resultMsg.sendToTarget()
                                return true
                            }

                            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                if (view == null) return
                                // One player at a time: a second request replaces the first.
                                if (fullscreenView != null) exitFullscreen()
                                enterFullscreen(view, callback)
                            }

                            override fun onHideCustomView() {
                                exitFullscreen()
                            }

                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                val url = view?.url ?: return
                                if (title.isNullOrBlank()) return
                                onPageInfo(url, title)
                                Session.setPageTitle(title)
                            }

                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                // Writing state on every 1% step recomposed the whole screen a
                                // hundred times per page; five-point steps are invisible to the
                                // eye and cost a fifth as much.
                                if (newProgress / 5 != (progress * 100f).toInt() / 5) {
                                    progress = newProgress / 100f
                                }
                            }
                        }
                        @SuppressLint("JavascriptInterface")
                        addJavascriptInterface(
                            BlobBridge(
                                onOffer = { name, size ->
                                    if (pendingDownload != null) {
                                        ""
                                    } else {
                                        val key = "blob:" + System.nanoTime()
                                        pendingDownload = PendingDownload(
                                            key = key, name = name, sizeBytes = size, url = null, isBlob = true,
                                        )
                                        key
                                    }
                                },
                                onStart = onBlobStart,
                                onChunk = onBlobChunk,
                                onFinish = onBlobFinish,
                                onFail = onBlobFail,
                            ),
                            "ElDeebBlob",
                        )
                        setDownloadListener { url, _, _, _, _ ->
                            requestDownload(url)
                        }
                        // Long-pressing a link gives our menu, not the WebView's "import to my
                        // files". Anything that is not a link keeps the system behaviour.
                        setOnLongClickListener {
                            val hit = hitTestResult
                            val link = hit.extra
                            val isLink = hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                                hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                            if (isLink && !link.isNullOrBlank()) {
                                Handler(Looper.getMainLooper()).post { longPressUrl = link }
                                true
                            } else {
                                false
                            }
                        }
                        webView = this
                    }
                },
            )
        }
    }

    val longPressed = longPressUrl
    if (longPressed != null) {
        val clipboard = LocalContext.current.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        AlertDialog(
            onDismissRequest = { longPressUrl = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(Strings.get(R.string.browser_long_press_title)) },
            text = {
                Text(
                    text = longPressed,
                    style = TextStyle(textDirection = TextDirection.Ltr),
                    fontSize = 12.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    longPressUrl = null
                    onDownload(longPressed)
                }) { Text(Strings.get(R.string.browser_download_it)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        clipboard.setPrimaryClip(ClipData.newPlainText("link", longPressed))
                        longPressUrl = null
                    }) { Text(Strings.get(R.string.browser_copy)) }
                    TextButton(onClick = { longPressUrl = null }) { Text(Strings.get(R.string.set_cancel)) }
                }
            },
        )
    }

    if (showMediaSheet) {
        PageMediaSheet(
            media = media,
            headersFor = { target ->
                val merged = LinkedHashMap<String, String>()
                merged.putAll(Session.headersFor(target))
                Session.cookieHeaderFor(target)?.let { merged["Cookie"] = it }
                merged
            },
            onDismiss = { showMediaSheet = false },
            onPick = { picks ->
                showMediaSheet = false
                picks.forEach { pick ->
                    com.mohamedsaad.eldeeb.engine.HlsExpect.remember(
                        pick.url,
                        pick.durationSeconds,
                        pick.segments,
                    )
                    caught = pick.url
                    onDownload(pick.url)
                }
            },
        )
    }
    pendingDownload?.let { pending ->
        ConfirmDownloadSheet(
            name = pending.name,
            sizeBytes = pending.sizeBytes,
            folder = com.mohamedsaad.eldeeb.files.FileSaver.DISPLAY_PATH,
            onStart = {
                val target = pending.url
                val wasBlob = pending.isBlob
                val key = pending.key
                pendingDownload = null
                if (wasBlob) {
                    webView?.evaluateJavascript("window.__eldeebProceed('" + key + "')", null)
                } else if (target != null) {
                    caught = target
                    onDownload(target)
                }
            },
            onCancel = {
                val wasBlob = pending.isBlob
                val key = pending.key
                pendingDownload = null
                if (wasBlob) {
                    webView?.evaluateJavascript("window.__eldeebCancel('" + key + "')", null)
                }
            },
        )
    }
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primary)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** One download waiting for the person's yes, with what is known about it right now. */
private data class PendingDownload(
    val key: String,
    val name: String,
    val sizeBytes: Long,
    val url: String?,
    val isBlob: Boolean,
)

/**
 * The page side of a blob download. A page that builds the file in memory hands it over in
 * chunks; each chunk is written at its offset and the row shows the real progress. The bridge
 * is deliberately dumb: it can only write inside the app's own download folder, and only after
 * a download was started.
 */
private class BlobBridge(
    private val onOffer: (String, Long) -> String,
    private val onStart: (String, Long, Int) -> String,
    private val onChunk: (String, Int, String) -> Unit,
    private val onFinish: (String) -> Unit,
    private val onFail: (String, String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gid: String? = null

    /**
     * The page knows the size before it streams anything, so it offers the file and waits.
     * This blocks the page's own thread (never the UI thread) until the sheet answers.
     */
    @JavascriptInterface
    fun offer(name: String, total: Long): String {
        if (total <= 0L || total > 2L * 1024 * 1024 * 1024) return ""
        val holder = arrayOf("")
        val latch = java.util.concurrent.CountDownLatch(1)
        main.post {
            holder[0] = onOffer(name, total)
            latch.countDown()
        }
        latch.await(3, java.util.concurrent.TimeUnit.SECONDS)
        return holder[0]
    }

    @JavascriptInterface
    fun start(name: String, total: Long, chunk: Int): String {
        if (total <= 0L || total > 2L * 1024 * 1024 * 1024) return ""
        val id = onStart(name, total, chunk)
        gid = id
        return id
    }

    @JavascriptInterface
    fun chunk(id: String, index: Int, base64: String) {
        main.post { onChunk(id, index, base64) }
    }

    @JavascriptInterface
    fun finish(id: String) {
        main.post { onFinish(id) }
    }

    @JavascriptInterface
    fun fail(id: String, message: String) {
        main.post { onFail(id, message) }
    }
}

/**
 * Runs on the page after it loads. It only acts on links whose target is a blob: URL - the
 * one case the WebView never hands to the download path - and it reads the blob in 64 KB
 * slices so nothing is ever held whole in memory.
 */
private const val BLOB_SCRIPT = """
(function(){
  if (window.__eldeebBlob) return;
  window.__eldeebBlob = true;
  window.__eldeebPending = {};
  function b64(bytes){
    var s='', step=0x8000;
    for(var i=0;i<bytes.length;i+=step){
      s+=String.fromCharCode.apply(null, bytes.subarray(i, Math.min(i+step, bytes.length)));
    }
    return btoa(s);
  }
  async function stream(blob, name){
    var CH=65536;
    var gid=ElDeebBlob.start(name||'file', blob.size, CH);
    if(!gid) return;
    try{
      var index=0;
      for(var off=0; off<blob.size; off+=CH){
        var buf=await blob.slice(off, Math.min(off+CH, blob.size)).arrayBuffer();
        ElDeebBlob.chunk(gid, index++, b64(new Uint8Array(buf)));
      }
      ElDeebBlob.finish(gid);
    }catch(e){
      ElDeebBlob.fail(gid, String(e));
    }
  }
  window.__eldeebProceed = function(key){
    var p = window.__eldeebPending[key];
    if(!p) return;
    delete window.__eldeebPending[key];
    stream(p.blob, p.name);
  };
  window.__eldeebCancel = function(key){ delete window.__eldeebPending[key]; };
  document.addEventListener('click', function(ev){
    var a = ev.target && ev.target.closest ? ev.target.closest('a[href]') : null;
    if(!a) return;
    var href = a.getAttribute('href')||'';
    if(href.indexOf('blob:')!==0) return;
    ev.preventDefault();
    ev.stopPropagation();
    var name = a.getAttribute('download')||document.title||'file';
    fetch(href).then(function(r){ return r.blob(); }).then(function(blob){
      var key = ElDeebBlob.offer(name, blob.size);
      if(!key) return;
      window.__eldeebPending[key] = {blob: blob, name: name};
    }).catch(function(){});
  }, true);
})();
"""

/**
 * A file host's /download/ path is a file, not a page. This rule is deliberately narrow:
 * it covers gofile.io and its store subdomains and nothing else. A wrong interception breaks
 * ordinary browsing, while a missed one only leaves the WebView to handle the request the way
 * it did before - so anything uncertain is left to the WebView.
 */
/**
 * Used only for popups, never for normal navigation: a popup that ends in a file extension is
 * almost always a download, and a popup that does not is a page. Normal browsing keeps the
 * narrow rule above, because hijacking a page load is worse than missing a download.
 */
internal fun looksLikeFileUrl(url: String): Boolean {
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme != "http" && scheme != "https") return false
    val path = uri.path.orEmpty().lowercase()
    return FILE_EXTENSIONS.any { path.endsWith("." + it) }
}

private val FILE_EXTENSIONS = setOf(
    "apk", "zip", "rar", "7z", "iso", "pdf", "doc", "docx", "xls", "xlsx",
    "mp4", "mkv", "mp3", "m4a", "torrent",
)

internal fun isFileHostDownload(url: String): Boolean {
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme != "http" && scheme != "https") return false
    val host = uri.host?.lowercase().orEmpty()
    val path = uri.path.orEmpty()
    val fileHost = host == "gofile.io" || host.endsWith(".gofile.io")
    return fileHost && path.contains("/download/")
}

private fun extensionOf(url: String): String {
    val path = runCatching { Uri.parse(url).path }.getOrNull().orEmpty()
    val name = path.substringAfterLast('/', "")
    return name.substringAfterLast('.', "").lowercase()
}

private fun isMediaUrl(url: String): Boolean {
    if (!url.startsWith("http", ignoreCase = true)) return false
    return MEDIA_EXTENSIONS.contains(extensionOf(url))
}

/** What the server says about a file before anyone commits to downloading it. */
private fun probeDownload(url: String, userAgent: String): Pair<Long, String?> = runCatching {
    val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
        requestMethod = "HEAD"
        connectTimeout = 6000
        readTimeout = 6000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", userAgent)
        Session.cookieHeaderFor(url)?.let { setRequestProperty("Cookie", it) }
        Session.pageUrl().takeIf { it.isNotBlank() }?.let { setRequestProperty("Referer", it) }
    }
    val size = conn.contentLengthLong
    val name = dispositionName(conn.getHeaderField("Content-Disposition"))
    conn.disconnect()
    (if (size > 0L) size else -1L) to name
}.getOrDefault(-1L to null)

private fun fileNameOf(url: String): String {
    val path = runCatching { Uri.parse(url).path }.getOrNull().orEmpty()
    val name = path.substringAfterLast('/', "")
    return if (name.isBlank()) url.take(60) else name.take(60)
}

/**
 * True when the text is a link rather than words to search for: it has a scheme, or it is a
 * single token with a dot in it and no spaces ("example.com", "bbc.co.uk/news").
 */
private fun looksLikeUrl(text: String): Boolean {
    if (text.any { it.isWhitespace() }) return false
    if (text.startsWith("http://") || text.startsWith("https://") ||
        text.startsWith("about:") || text.startsWith("file:")
    ) {
        return true
    }
    val host = text.substringBefore('/').substringBefore('?')
    if (host.length < 4) return false
    val dot = host.lastIndexOf('.')
    if (dot <= 0 || dot == host.length - 1) return false
    val tld = host.substring(dot + 1)
    return tld.length in 2..24 && tld.all { it.isLetter() }
}

/** Where the words go when they are not a link. */
private fun searchUrl(engine: String, query: String): String {
    val q = Uri.encode(query)
    return when (engine) {
        "bing" -> "https://www.bing.com/search?q=$q"
        else -> "https://www.google.com/search?q=$q"
    }
}

/**
 * Asks the server what a candidate URL actually is. Media must answer with a video or audio
 * content type, or be a playlist whose first bytes are a manifest. Anything else - an APK, a
 * zip, an HTML page - is not media and never reaches the chip.
 */
private data class ProbeResult(
    val kind: String,
    val isStream: Boolean,
    val sizeBytes: Long,
    val name: String?,
)

/**
 * Asks the server what a candidate URL actually is, and takes everything the catcher needs
 * from that one response: the content type, the real size (Content-Range carries the total
 * when we asked for a slice), and the file name the server chose. A second request just for
 * the size would double the cost of every row.
 */
private fun probeMedia(url: String, headers: Map<String, String>): ProbeResult? {
    val ext = extensionOf(url)
    val playlist = ext == "m3u8" || ext == "mpd"
    return runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 6000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=0-2047")
            headers.forEach { (key, value) -> if (key.isNotBlank()) setRequestProperty(key, value) }
        }
        try {
            if (conn.responseCode !in 200..299) {
                null
            } else {
                val type = (conn.contentType ?: "").lowercase()
                val size = totalSize(conn)
                val name = dispositionName(conn.getHeaderField("Content-Disposition"))
                when {
                    type.startsWith("video/") || type.startsWith("audio/") ->
                        ProbeResult(ext, false, size, name)
                    playlist -> {
                        val head = ByteArray(2048)
                        var read = 0
                        conn.inputStream.use { stream ->
                            while (read < head.size) {
                                val n = stream.read(head, read, head.size - read)
                                if (n <= 0) break
                                read += n
                            }
                        }
                        val text = String(head, 0, read, Charsets.UTF_8)
                        if (text.contains("#EXTM3U") || text.contains("<MPD")) {
                            ProbeResult(ext, true, size, name)
                        } else {
                            null
                        }
                    }
                    else -> null
                }
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}

/** The whole file's size from a ranged response, without asking for it twice. */
private fun totalSize(conn: HttpURLConnection): Long {
    val range = conn.getHeaderField("Content-Range").orEmpty()
    val total = range.substringAfterLast('/', "").trim()
    if (total.isNotEmpty() && total != "*") return total.toLongOrNull() ?: 0L
    return conn.contentLengthLong.coerceAtLeast(0L)
}

private fun dispositionName(header: String?): String? {
    if (header.isNullOrBlank()) return null
    val star = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(header)
    if (star != null) {
        return runCatching { java.net.URLDecoder.decode(star.groupValues[1].trim(), "UTF-8") }.getOrNull()
    }
    val plain = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(header)
    return plain?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
}

@Composable
internal fun Thumb(url: String?, modifier: Modifier = Modifier) {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        bitmap = url?.let { Thumbs.load(it) }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * A request header by name, whatever case the WebView used.
 *
 * WebResourceRequest's header map is not guaranteed to keep one case, and a `Sec-Fetch-Dest`
 * that reads as missing turns every script into an unknown request.
 */
private fun Map<String, String>.anyHeader(name: String): String? =
    entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
