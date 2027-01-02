package com.mohamedsaad.eldeeb.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.files.FileSaver
import com.mohamedsaad.eldeeb.media.MediaResult
import com.mohamedsaad.eldeeb.notifications.Notify
import com.mohamedsaad.eldeeb.media.ResolveError
import com.mohamedsaad.eldeeb.media.VideoSites
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

internal enum class Tab { Downloads, Browser, Files, Settings }

@Composable
fun AppRoot(
    vm: DownloadsViewModel,
    sharedLink: StateFlow<String?>,
    onSharedLinkConsumed: () -> Unit,
    torrentFile: StateFlow<Uri?>,
    onTorrentConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val state by vm.engineState.collectAsState()
    val settings by vm.settings.collectAsState()
    // The files screen keeps its own filter, and reads the volume every time a download ends:
    // free space moves with every finished file, and a bar that does not move is a lie.
    var filesTorrentsOnly by remember { mutableStateOf(false) }
    val downloadDir = remember(settings.saveToDownloadsFolder) {
        if (settings.saveToDownloadsFolder) {
            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
        } else {
            context.filesDir
        }
    }
    val storage = remember(state.history.size, downloadDir) { com.mohamedsaad.eldeeb.files.readStorage(downloadDir) }
    val incoming by sharedLink.collectAsState()
    val incomingTorrent by torrentFile.collectAsState()
    var notice by remember { mutableStateOf<Notice?>(null) }

    var tab by remember { mutableStateOf(Tab.Downloads) }
    var showSettings by remember { mutableStateOf(false) }
    var showVip by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var detailsGid by remember { mutableStateOf<String?>(null) }
    // The browser is built the first time he opens it and kept from then on.
    var browserOpened by remember { mutableStateOf(false) }
    // Tabs: one id per open tab, each with its own BrowserScreen and its own WebView. The cap
    // is 8 live pages; the title and url are kept so the grid can name a tab it has dropped.
    val tabIds = remember { mutableStateListOf("tab-1") }
    var activeTab by remember { mutableStateOf("tab-1") }
    var tabSerial by remember { mutableIntStateOf(1) }
    val tabTitles = remember { mutableStateMapOf<String, String>() }
    val tabUrls = remember { mutableStateMapOf<String, String>() }
    var showTabGrid by remember { mutableStateOf(false) }

    /** URLs a tab was born with; read once by that tab and then forgotten. */
    val tabStart = remember { mutableStateMapOf<String, String>() }

    fun newTab(url: String? = null, background: Boolean = false) {
        if (tabIds.size >= MAX_LIVE_TABS) return
        tabSerial += 1
        val id = "tab-" + tabSerial
        tabIds.add(id)
        if (!url.isNullOrBlank()) {
            tabStart[id] = url
            tabUrls[id] = url
        }
        // A page that opens a window gets a tab of its own, in the background: the page he is
        // reading keeps its place, its scroll and its history.
        if (!background) {
            activeTab = id
            showTabGrid = false
        }
    }

    fun closeTab(id: String) {
        val index = tabIds.indexOf(id)
        if (index < 0) return
        tabIds.removeAt(index)
        tabTitles.remove(id)
        tabUrls.remove(id)
        // Closing the tab he is on lands him on its neighbour; closing the last one leaves a
        // fresh home tab, so the browser is never empty.
        if (tabIds.isEmpty()) {
            tabSerial += 1
            val fresh = "tab-" + tabSerial
            tabIds.add(fresh)
            activeTab = fresh
        } else if (activeTab == id) {
            activeTab = tabIds[index.coerceAtMost(tabIds.lastIndex)]
        }
        showTabGrid = false
    }
    var mediaResult by remember { mutableStateOf<MediaResult?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var pageResolving by remember { mutableStateOf(false) }
    var desktopMode by remember { mutableStateOf(false) }
    var ytDlpVersion by remember { mutableStateOf("") }
    var ytDlpCurrent by remember { mutableStateOf(false) }
    var browserUrl by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    var linkText by remember { mutableStateOf("") }
    var linkError by remember { mutableStateOf<String?>(null) }

    /**
     * Everything the person is told, in one place. A snackbar can carry the one action that
     * changes the outcome - a fresh extractor - which a toast never could.
     */
    fun notify(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        notice = Notice(message = message, actionLabel = actionLabel, onAction = onAction)
    }

    // A .torrent is a file on the phone, so the torrent tile opens the phone's own picker.
    val torrentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes == null || bytes.isEmpty()) {
                notify(Strings.get(R.string.root_torrent_unreadable))
            } else {
                vm.addTorrent(bytes) { error -> notify(error ?: Strings.get(R.string.root_link_added)) }
            }
        }
    }

    fun updateExtractor() {
        notify(Strings.get(R.string.root_fetching_extractor))
        vm.updateYtDlp { message, current ->
            ytDlpVersion = vm.ytDlpVersion()
            ytDlpCurrent = current
            notify(message)
        }
    }

    /** The browser, opened on the page the extractor could not read. */
    fun openInBrowser(url: String) {
        browserUrl = url
        browserOpened = true
        tab = Tab.Browser
    }

    /**
     * A link that could not be read stops here and says so. It never turns into a download of
     * the page it came from - that produced a 389 KB index.html that looked like a finished
     * audio file. The one action offered is the honest way forward: open the page itself.
     */
    fun resolveFailed(url: String, error: Throwable?) {
        val message = ResolveError.message(error)
        if (message == ResolveError.EXTRACTOR_CHANGED) {
            notify(message, actionLabel = Strings.get(R.string.root_update_extractor)) { updateExtractor() }
        } else {
            notify(message, actionLabel = Strings.get(R.string.root_open_in_browser)) { openInBrowser(url) }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(Unit) {
        vm.startEngine()
        // One anonymous count per open: a random id and a number, nothing about the person.
        com.mohamedsaad.eldeeb.stats.Stats.appOpened(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // The download runs with or without the permission; what he loses when it is off is
        // any sight of it. Say so once, with the way to switch it back on.
        kotlinx.coroutines.delay(1200)
        if (!com.mohamedsaad.eldeeb.notifications.Notify.enabled(context)) {
            notify(
                Strings.get(R.string.root_notifications_off),
                actionLabel = Strings.get(R.string.root_open_settings),
            ) { com.mohamedsaad.eldeeb.notifications.Notify.openSettings(context) }
        }
    }

    // A notice goes away on its own, and a newer one replaces it instead of stacking.
    LaunchedEffect(notice) {
        val shown = notice ?: return@LaunchedEffect
        delay(7000)
        if (notice === shown) notice = null
    }

    LaunchedEffect(showSettings) {
        if (showSettings) ytDlpVersion = vm.ytDlpVersion()
    }

    LaunchedEffect(incoming) {
        val url = incoming ?: return@LaunchedEffect
        // A link from a video site carries no file the queue could fetch - asking the queue
        // for it downloads the page itself. Those go to the extractor, and when it cannot
        // deliver the person is told why instead of getting an HTML file named "watch".
        if (VideoSites.isVideoPage(url)) {
            vm.resolveMedia(url) { result ->
                val media = result.getOrNull()
                if (media != null) {
                    mediaResult = media
                } else {
                    resolveFailed(url, result.exceptionOrNull())
                }
            }
        } else {
            vm.addLink(url) { error ->
                notify(error ?: Strings.get(R.string.root_download_started))
            }
        }
        onSharedLinkConsumed()
    }

    LaunchedEffect(incomingTorrent) {
        val uri = incomingTorrent ?: return@LaunchedEffect
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            notify(Strings.get(R.string.root_torrent_unreadable))
        } else {
            vm.addTorrent(bytes) { error ->
                notify(error ?: Strings.get(R.string.root_torrent_started))
            }
        }
        onTorrentConsumed()
    }

    if (showVip) {
        VipScreen(onBack = { showVip = false })
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                    // The browser is never taken out of composition once it has been opened.
                    // Leaving it to the downloads tab used to dispose this screen, which ran
                    // its disposer, which destroyed the WebView: the page, the history and the
                    // scroll position all died there. Moving it off screen keeps the same
                    // WebView alive, so coming back lands on the page he left.
                    if (browserOpened) {
                        // One BrowserScreen per tab, all of them composed and laid out at full
                        // size, with every tab but the selected one moved off screen. That is
                        // what keeps each tab's page, history and scroll alive: the WebView is
                        // never detached and never destroyed until its tab is closed.
                        tabIds.forEach { tabId ->
                            key(tabId) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .offset(
                                            x = if (tab == Tab.Browser && activeTab == tabId) 0.dp else 4000.dp,
                                        ),
                                ) {
                            BrowserScreen(
                                visible = tab == Tab.Browser && activeTab == tabId,
                                imagesEnabled = settings.browserImages,
                                tabsButton = {
                                    TabCounter(count = tabIds.size) { showTabGrid = true }
                                },
                                tabStrip = {
                                    TabStrip(
                                        tabs = tabIds.map { id ->
                                            BrowserTabInfo(
                                                id = id,
                                                title = tabTitles[id].orEmpty(),
                                                url = tabUrls[id].orEmpty(),
                                                selected = id == activeTab,
                                            )
                                        },
                                        activeId = activeTab,
                                        onSelect = { id -> activeTab = id; showTabGrid = false },
                                        onClose = { id -> closeTab(id) },
                                        onNew = { newTab() },
                                    )
                                },
                                initialUrl = tabStart[tabId],
                                onOpenBackgroundTab = { url -> newTab(url = url, background = true) },
                                onPageInfo = { url, title ->
                                    tabTitles[tabId] = if (title.isBlank()) {
                                        runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault("")
                                    } else {
                                        title
                                    }
                                    tabUrls[tabId] = url
                                },
                                onBack = { tab = Tab.Downloads },
                                onSettingsClick = { showSettings = true; tab = Tab.Settings },
                                downloadsStrip = run {
                                    val active = state.items.filter { it.isRunning }
                                    if (active.isEmpty()) {
                                        null
                                    } else {
                                        val total = active.sumOf { it.totalBytes }
                                        val done = active.sumOf { it.doneBytes }
                                        DownloadsStrip(
                                            count = active.size,
                                            progress = if (total > 0L) (done.toFloat() / total).coerceIn(0f, 1f) else 0f,
                                            speedBps = state.totalSpeed,
                                        )
                                    }
                                },
                                onShowDownloads = { tab = Tab.Downloads },
                                onDownload = { url ->
                                    vm.addLink(url) { error ->
                                        notify(error ?: Strings.get(R.string.root_link_added))
                                    }
                                },
                                onDownloadPage = { pageUrl ->
                                    pageResolving = true
                                    vm.resolveMedia(pageUrl) { result ->
                                        pageResolving = false
                                        val media = result.getOrNull()
                                        if (media != null) {
                                            mediaResult = media
                                        } else {
                                            // Already in the browser: only the reason is news.
                                            val canUpdate = VideoSites.needsExtractorUpdate(pageUrl)
                                            notify(
                                                message = ResolveError.message(result.exceptionOrNull()),
                                                actionLabel = if (canUpdate) Strings.get(R.string.root_update_extractor) else null,
                                            ) { updateExtractor() }
                                        }
                                    }
                                },
                                pageResolving = pageResolving,
                                adBlockEnabled = settings.adBlockEnabled,
                                allowedHosts = settings.adBlockAllowedHosts,
                                onAllowHost = { host ->
                                    vm.allowHost(host)
                                    notify(Strings.get(R.string.root_ads_allowed, host))
                                },
                                isBlockedUrl = vm::isBlockedUrl,
                                isBlockedRequest = vm::isBlockedRequest,
                                desktopMode = desktopMode,
                                onToggleDesktopMode = { desktopMode = !desktopMode },
                                searchEngine = settings.searchEngine,
                                openUrl = browserUrl,
                                onOpenUrlConsumed = { browserUrl = null },
                                onBlobStart = { name, total, chunk -> vm.startBlob(name, total, chunk) },
                                onBlobChunk = { gid, index, base64 -> vm.blobChunk(gid, index, base64) },
                                onBlobFinish = { gid -> vm.blobFinish(gid) },
                                onBlobFail = { gid, message -> vm.blobFail(gid, message) },
                            )
                                }
                            }
                        }

                        if (tab == Tab.Browser && showTabGrid) {
                            TabGrid(
                                tabs = tabIds.map { id ->
                                    BrowserTabInfo(
                                        id = id,
                                        title = tabTitles[id].orEmpty(),
                                        url = tabUrls[id].orEmpty(),
                                        selected = id == activeTab,
                                    )
                                },
                                onSelect = { id -> activeTab = id; showTabGrid = false },
                                onClose = { id -> closeTab(id) },
                                onNewTab = { newTab() },
                                onDismiss = { showTabGrid = false },
                            )
                        }
                    }

                    if (tab == Tab.Downloads) {
                        HomeScreen(
                            state = state,
                            onAddClick = {
                                linkText = ""
                                linkError = null
                                showAdd = true
                            },
                            onPickTorrent = {
                                runCatching {
                                    torrentPicker.launch(
                                        arrayOf("application/x-bittorrent", "application/octet-stream"),
                                    )
                                }.onFailure { notify(Strings.get(R.string.root_torrent_unreadable)) }
                            },
                            onOpenBrowser = {
                                browserOpened = true
                                tab = Tab.Browser
                            },
                            listState = listState,
                            onPause = vm::pause,
                            onResume = vm::resume,
                            onRemove = vm::remove,
                            onOpen = { gid ->
                                val uri = state.publishedUris[gid]
                                if (uri != null) {
                                    openUri(context, uri, state.items.firstOrNull { it.gid == gid }?.name.orEmpty())
                                } else {
                                    // Nothing was copied into Downloads, so there is no link to
                                    // open: say why instead of a button that does nothing.
                                    notify(Strings.get(R.string.open_no_publish))
                                }
                            },
                            onShowDetails = { detailsGid = it },
                            onOpenSettings = { tab = Tab.Settings },
                            onHistoryOpen = { record -> openHistoryRecord(context, record) },
                            onHistoryRetry = { record ->
                                vm.retry(record) { error ->
                                    notify(error ?: Strings.get(R.string.root_link_added))
                                }
                            },
                            onHistoryForget = { record -> vm.forget(record.id) },
                            onHistoryDeleteFile = { record -> vm.deleteFile(record) },
                            onClearAllHistory = { vm.clearHistory() },
                            freeBytes = storage?.freeBytes,
                            onOpenFiles = { tab = Tab.Files },
                        )
                    }

                    if (tab == Tab.Files) {
                        FilesScreen(
                            history = state.history,
                            storage = storage,
                            torrentsOnly = filesTorrentsOnly,
                            onToggleTorrents = { filesTorrentsOnly = !filesTorrentsOnly },
                            onOpen = { record -> openHistoryRecord(context, record) },
                        )
                    }

                    if (tab == Tab.Settings) {
                        SettingsScreen(
                            settings = settings,
                            state = state,
                            onChange = vm::updateSettings,
                            onBack = { tab = Tab.Downloads },
                            onOpenVip = { showVip = true },
                            ytDlpVersion = ytDlpVersion,
                            ytDlpCurrent = ytDlpCurrent,
                            onUpdateYtDlp = { updateExtractor() },
                        )
                    }
                }

                DeebBottomNav(
                    selected = tab,
                    onSelect = {
                        if (it == Tab.Browser) browserOpened = true
                        tab = it
                    },
                )
            }

            val current = notice
            if (current != null) {
                NoticeBar(
                    notice = current,
                    onDismiss = { if (notice === current) notice = null },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 10.dp, end = 10.dp, bottom = 74.dp)
                        .navigationBarsPadding(),
                )
            }
        }
    }

    mediaResult?.let { result ->
        MediaSheet(
            result = result,
            onDismiss = { mediaResult = null },
            onStart = { choice ->
                mediaResult = null
                vm.startMedia(choice, result.title) { error ->
                    notify(error ?: Strings.get(R.string.root_download_started))
                }
            },
        )
    }

    detailsGid?.let { gid ->
        val item = state.items.firstOrNull { it.gid == gid }
        if (item == null) {
            detailsGid = null
        } else {
            DownloadDetailsSheet(
                item = item,
                publishedUri = state.publishedUris[gid],
                onOpen = {
                    val uri = state.publishedUris[gid]
                    if (uri != null) openUri(context, uri, item.name)
                },
                onPause = { vm.pause(gid) },
                onResume = { vm.resume(gid) },
                onRemove = { vm.remove(gid) },
                onDismiss = { detailsGid = null },
                onExportLog = { shareEngineLog(context) },
                url = state.urls[gid],
                onDeleteFile = {
                    detailsGid = null
                    vm.deleteFile(gid)
                },
            )
        }
    }

    if (showAdd) {
        AddLinkSheet(
            link = linkText,
            busy = resolving,
            error = linkError,
            onLinkChange = {
                linkText = it
                linkError = null
            },
            onDismiss = { showAdd = false },
            onStart = {
                val url = linkText.trim()
                when {
                    url.startsWith("magnet:", ignoreCase = true) -> {
                        vm.addLink(url) { error ->
                            if (error != null) linkError = error else showAdd = false
                        }
                    }
                    !url.startsWith("http://") && !url.startsWith("https://") -> {
                        linkError = Strings.get(R.string.root_bad_link)
                    }
                    else -> {
                        // A page might be a video: ask yt-dlp first, and fall back to a plain
                        // download when it has nothing to say.
                        resolving = true
                        vm.resolveMedia(url) { result ->
                            resolving = false
                            val media = result.getOrNull()
                            if (media != null) {
                                showAdd = false
                                mediaResult = media
                            } else if (VideoSites.isVideoPage(url)) {
                                // Queuing this URL would download the page, not the video.
                                showAdd = false
                                resolveFailed(url, result.exceptionOrNull())
                            } else {
                                vm.addLink(url) { error ->
                                    if (error != null) {
                                        linkError = error
                                    } else {
                                        showAdd = false
                                        notify(Strings.get(R.string.root_download_started))
                                    }
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}


/**
 * One line of news, an optional action, and a way out. Written by hand rather than the stock
 * snackbar: with an Arabic sentence and an Arabic action the stock one let the button ride over
 * the text, and a bar that hides its own words is worse than no bar.
 */
@Composable
internal fun NoticeBar(notice: Notice, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = notice.message,
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            if (notice.actionLabel != null) {
                TextButton(onClick = { notice.onAction?.invoke(); onDismiss() }) {
                    Text(
                        text = notice.actionLabel,
                        color = MaterialTheme.colorScheme.inversePrimary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = Strings.get(R.string.root_close),
                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** How many pages can be alive at once. Each one is a WebView, and a WebView is not free. */
internal const val MAX_LIVE_TABS = 8

/** One tab as the grid shows it. */
internal data class BrowserTabInfo(
    val id: String,
    val title: String,
    val url: String,
    val selected: Boolean,
)

/**
 * The tab strip: every open page by name, the active one marked, a close on each and a plus.
 */
@Composable
internal fun TabStrip(
    tabs: List<BrowserTabInfo>,
    activeId: String,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNew: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val active = tab.id == activeId
            Row(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .clickable { onSelect(tab.id) }
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = Bidi.auto(tab.title.ifBlank { Strings.get(R.string.browser_tab_new) }),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(max = 120.dp),
                )
                IconButton(onClick = { onClose(tab.id) }, modifier = Modifier.size(22.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = Strings.get(R.string.browser_tab_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        IconButton(onClick = onNew, modifier = Modifier.size(28.dp)) {
            Icon(
                Icons.Filled.Add,
                contentDescription = Strings.get(R.string.browser_tab_new),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** The counter in the browser's top row: how many tabs are open. */
@Composable
internal fun TabCounter(count: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(start = 6.dp)
            .size(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = Bidi.ltr(count),
            style = TabularNumbers,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The tab grid. It is an overlay inside the browser area, not a screen: the tabs behind it
 * stay composed, so opening or closing it never touches a page.
 */
@Composable
internal fun TabGrid(
    tabs: List<BrowserTabInfo>,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNewTab: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.97f)),
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Strings.get(R.string.root_tabs),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Strings.get(R.string.size_of_two, Bidi.ltr(tabs.size), Bidi.ltr(MAX_LIVE_TABS)),
                    style = TabularNumbers,
                    fontSize = 12.sp,
                    color = DeebMute,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = Strings.get(R.string.root_close_tab),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onDismiss).padding(6.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(tabs.size) { index ->
                    val tabInfo = tabs[index]
                    TabCard(
                        tab = tabInfo,
                        onSelect = { onSelect(tabInfo.id) },
                        onClose = { onClose(tabInfo.id) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onNewTab),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text("+", fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(Strings.get(R.string.root_new_tab), fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun TabCard(tab: BrowserTabInfo, onSelect: () -> Unit, onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(112.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .then(
                if (tab.selected) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onSelect)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = Bidi.auto(tab.title.ifBlank { Strings.get(R.string.root_new_page) }),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text("×", fontSize = 16.sp, color = DeebMute)
            }
        }
        Spacer(Modifier.height(6.dp))
        // A URL is an LTR string: laid out left to right it reads as one address instead of
        // breaking after "https://" and wrapping the host under it.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr,
        ) {
            Text(
                text = tab.url,
                fontSize = 10.5.sp,
                color = DeebMute,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal data class Notice(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

/**
 * The three destinations, always visible at the bottom, each one labelled.
 *
 * 66dp is the bar itself; the system's own navigation inset goes underneath it, so the labels
 * clear the gesture pill and the three-button bar. Without that the app draws edge to edge
 * (mandatory from Android 15) and «المتصفح» sits on the home indicator.
 */
@Composable
internal fun DeebBottomNav(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    bottomInset: Dp? = null,
) {
    Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(DeebLine))
        Row(
            modifier = Modifier.fillMaxWidth().height(66.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            NavItem(Tab.Downloads, selected == Tab.Downloads, Strings.get(R.string.root_tab_downloads)) { onSelect(Tab.Downloads) }
            NavItem(Tab.Browser, selected == Tab.Browser, Strings.get(R.string.root_tab_browser)) { onSelect(Tab.Browser) }
            NavItem(Tab.Files, selected == Tab.Files, Strings.get(R.string.root_tab_files)) { onSelect(Tab.Files) }
            NavItem(Tab.Settings, selected == Tab.Settings, Strings.get(R.string.root_tab_settings)) { onSelect(Tab.Settings) }
        }
        if (bottomInset != null) {
            Spacer(Modifier.height(bottomInset))
        } else {
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun NavItem(tab: Tab, active: Boolean, label: String, onClick: () -> Unit) {
    val tint = if (active) MaterialTheme.colorScheme.primary else DeebMute
    Column(
        modifier = Modifier
            .width(88.dp)
            .fillMaxHeight()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (tab) {
            Tab.Downloads -> DeebIcon(Glyph.Download, tint, size = 23.dp)
            Tab.Browser -> Icon(
                painterResource(R.drawable.ic_globe), contentDescription = null,
                tint = tint, modifier = Modifier.size(23.dp),
            )
            Tab.Files -> DeebIcon(Glyph.Folder, tint, size = 23.dp)
            Tab.Settings -> DeebIcon(Glyph.Sliders, tint, size = 23.dp)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = tint,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/**
 * Sends the engine's own log out through the share sheet. It is the only artefact that can
 * tell a handshake failure from a rate-limited edge, and it stays on the phone until he
 * chooses a destination - nothing is uploaded by us.
 */
private fun shareEngineLog(context: android.content.Context) {
    val log = File(context.cacheDir, "aria2.log")
    if (!log.exists() || log.length() == 0L) {
        Toast.makeText(context, Strings.get(R.string.root_no_engine_log), Toast.LENGTH_SHORT).show()
        return
    }
    val copy = File(context.cacheDir, "eldeeb-engine-log.txt")
    val shared = runCatching {
        // The names and the links are taken out here too: aria2 writes this file itself, in
        // its own process, and the lines it adds carry the file it saved and the address
        // it came from. Redact is applied where our own lines are written as well.
        copy.writeText(com.mohamedsaad.eldeeb.Redact.text(log.readText().takeLast(400_000)))
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", copy)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, Strings.get(R.string.root_engine_log))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, Strings.get(R.string.root_send_engine_log)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        // The banner on the list has done its job: the trace has been sent.
        com.mohamedsaad.eldeeb.Crash.clear(context)
    }
    if (shared.isFailure) {
        Toast.makeText(context, Strings.get(R.string.root_cannot_share), Toast.LENGTH_SHORT).show()
    }
}

/**
 * Opens a file from the history. The engine's own copy lives in the app's files directory,
 * which the FileProvider already exposes, so a row from yesterday still opens after a restart
 * even though the published uri from that session is long gone.
 */
private fun openHistoryRecord(context: android.content.Context, record: com.mohamedsaad.eldeeb.history.DownloadRecord) {
    val file = File(record.dir, record.name)
    if (!file.exists()) {
        Toast.makeText(context, Strings.get(R.string.root_file_missing), Toast.LENGTH_SHORT).show()
        return
    }
    val opened = runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, FileSaver.guessMime(record.name))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, Strings.get(R.string.root_open_with)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
    if (opened.isFailure) {
        Toast.makeText(context, Strings.get(R.string.root_no_app_for_file), Toast.LENGTH_SHORT).show()
    }
}

private fun openUri(context: android.content.Context, uri: String, name: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(uri), FileSaver.guessMime(name))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, Strings.get(R.string.root_no_app_for_file), Toast.LENGTH_SHORT).show()
    }
}
