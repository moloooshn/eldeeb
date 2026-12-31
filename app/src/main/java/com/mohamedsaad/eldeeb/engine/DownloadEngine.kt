package com.mohamedsaad.eldeeb.engine

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.mohamedsaad.eldeeb.Crash
import com.mohamedsaad.eldeeb.PlainError
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.files.FileSaver
import com.mohamedsaad.eldeeb.hls.HlsDrmException
import com.mohamedsaad.eldeeb.hls.HlsFetcher
import com.mohamedsaad.eldeeb.hls.HlsInspect
import com.mohamedsaad.eldeeb.hls.TsRemux
import com.mohamedsaad.eldeeb.history.DownloadHistory
import com.mohamedsaad.eldeeb.history.DownloadRecord
import com.mohamedsaad.eldeeb.net.MediaTypes
import com.mohamedsaad.eldeeb.net.NetworkWatcher
import com.mohamedsaad.eldeeb.net.Session
import com.mohamedsaad.eldeeb.net.Streams
import com.mohamedsaad.eldeeb.service.DownloadService
import com.mohamedsaad.eldeeb.ui.Strings
import com.mohamedsaad.eldeeb.settings.SettingsStore
import com.mohamedsaad.eldeeb.settings.SpeedSettings
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.ServerSocket
import java.util.UUID

data class EngineState(
    val running: Boolean = false,
    val starting: Boolean = false,
    val engineError: String? = null,
    val aria2Version: String? = null,
    val items: List<DownloadItem> = emptyList(),
    val totalSpeed: Long = 0L,
    val peakSpeed: Long = 0L,
    val speedSeries: List<Long> = emptyList(),
    val waitingForWifi: Boolean = false,
    val unlimitedNow: Boolean = false,
    val notices: Map<String, String> = emptyMap(),
    val publishedUris: Map<String, String> = emptyMap(),
    /** Downloads aria2 calls complete but whose copy into Downloads has not landed yet. */
    val publishing: Set<String> = emptySet(),
    /** Downloads that finished but whose bytes are a web page or JSON, not the file. */
    val contentRejects: Map<String, String> = emptyMap(),
    val lastEngineLine: String? = null,
    /** Every download that is over, newest first, kept across restarts. */
    val history: List<DownloadRecord> = emptyList(),
    /** gid -> the address it was asked for. The details sheet shows it; the card does not. */
    val urls: Map<String, String> = emptyMap(),
)

/**
 * Owns the aria2c process and its JSON-RPC connection, and turns aria2 status into UI state.
 * Every speed setting reaches aria2 as a real option: caps through changeGlobalOption /
 * changeOption, Wi-Fi only through pauseAll/unpauseAll.
 */
class DownloadEngine(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val history: DownloadHistory = DownloadHistory(File(context.filesDir, "download-history.json")),
) {

    /** Set when the engine has no usable trust store: every HTTPS row then says why. */
    @Volatile
    private var trustProblem: String? = null

    /** gids already written to the history, so a poll does not rewrite the same row. */
    private val recorded = HashSet<String>()

    /**
     * Everything the engine does for a long time happens here: the poll, the aria2 process
     * reader, a stream being assembled, a file being copied into Downloads.
     *
     * The SupervisorJob keeps one failure from cancelling its siblings, but it does not stop the
     * exception: a coroutine that throws with no handler of its own hands the exception to the
     * thread's default handler, and on Android that kills the process. That is what a crash in
     * the middle of a download looks like from the outside - a few megabytes arrive, something
     * in the failure path throws, and the app closes. The handler keeps the app alive and puts
     * the trace in the log he can send.
     */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
            Crash.note(context, "engine", error)
        },
    )

    /**
     * The downloads that are not finished, on disk.
     *
     * aria2 has a session file of its own, but a stream the app assembles from pieces and a
     * file a page made in memory had no record anywhere except the three maps below - which
     * die with the process. Thirty megabytes and no row was the result. This is the row.
     */
    private val activeStore = ActiveStore(File(context.filesDir, "active-downloads.json"))

    /** Rows read back at launch, put into the list once aria2 has answered. */
    private var restorePending: List<ActiveRow> = emptyList()
    private var restored = false
    private var lastActiveWrite = 0L
    private var lastActiveSignature = ""
    /** Files a web page produced in memory; they never touch aria2. */
    private val blobs = java.util.concurrent.ConcurrentHashMap<String, BlobDownload>()

    /** Rows being fetched with the phone's own HTTP stack after aria2's TLS was refused. */
    private val fallbacks = java.util.concurrent.ConcurrentHashMap<String, DownloadItem>()

    /** aria2 gid -> the URL it was asked for. */
    private val urlByAriaGid = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** gid -> the byte count last seen and when it was first seen at that count. */
    private val stallSamples = HashMap<String, StallWatch.Sample>()

    /** Rows the watch has already ended: one end per row, never a loop. */
    private val stallEnded = HashSet<String>()

    /** gid -> the sentence that ends it, for a row that has to fail whatever aria2 says. */
    private val forced = HashMap<String, String>()

    /** gids the network coming back has already given their one automatic retry. */
    private val autoResumed = HashSet<String>()

    /** aria2 gids already handed to the platform stack: one retry, not a loop. */
    private val triedPlatform = java.util.Collections.newSetFromMap(
        java.util.concurrent.ConcurrentHashMap<String, Boolean>(),
    )

    /** HLS streams the app assembles from a playlist; aria2 would save the playlist itself. */
    private val hlsStreams = java.util.concurrent.ConcurrentHashMap<String, HlsDownload>()

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val network = NetworkWatcher(context)
    private val speedMeter = SpeedMeter()
    private val notices = LinkedHashMap<String, String>()
    private val published = HashSet<String>()

    /** Files already copied into Downloads, by path: two rows for one file copy it once. */
    private val publishedPaths = java.util.Collections.newSetFromMap(
        java.util.concurrent.ConcurrentHashMap<String, Boolean>(),
    )
    private val hostByGid = HashMap<String, String>()

    /** The link each gid came from, so the history can offer «أعد التحميل». */
    private val urlByGid = HashMap<String, String>()

    /** gids that already had their one gentle retry, so a bad link cannot loop. */
    private val retriedGently = HashSet<String>()
    private val engineLines = ArrayDeque<String>()

    private var client: Aria2Client? = null
    private var process: Process? = null
    private var pollJob: Job? = null

    private val sniffed = HashSet<String>()

    /** Downloads whose file has been checked on disk. One check per download. */
    private val verified = HashSet<String>()
    private var outputJob: Job? = null
    private var settingsJob: Job? = null
    private var pausedForWifi = false

    @Volatile
    private var booting = false

    /** One restart per process when the engine reports it could not read the trust store. */
    private val trustRetried = java.util.concurrent.atomic.AtomicBoolean(false)

    private val downloadDir: File by lazy {
        val external = context.getExternalFilesDir("downloads")
        (external ?: File(context.filesDir, "downloads")).apply { mkdirs() }
    }

    /** Where every finished download lands, for the parts that do not go through aria2. */
    fun downloadsDirectory(): File = downloadDir

    fun startIfNeeded() {
        history.load()
        restorePending = runCatching { activeStore.load() }.getOrDefault(emptyList())
        watchNetwork()
        _state.value = _state.value.copy(history = history.records.value)
        if (_state.value.running || booting) return
        booting = true
        _state.value = _state.value.copy(starting = true, engineError = null)
        scope.launch {
            // A boot that throws used to take the process with it. Now the reason is written
            // and the row says the engine could not start, which is a thing he can act on.
            runCatching { boot() }.onFailure { error ->
                Crash.note(context, "boot", error)
                fail(Strings.get(R.string.err_engine))
            }
        }
    }

    private suspend fun boot() {
        network.start()
        val binary = File(context.applicationInfo.nativeLibraryDir, "libaria2c.so")
        if (!binary.exists()) {
            fail(Strings.get(R.string.err_engine_missing))
            return
        }
        binary.setExecutable(true, false)

        val port = freePort()
        val secret = UUID.randomUUID().toString().replace("-", "")
        val logFile = File(context.cacheDir, "aria2.log")
        val settings = settingsStore.settings.value

        // aria2 has no CA store of its own on Android; without this every HTTPS download
        // dies in the handshake. The bundle is packaged in assets and passed explicitly.
        val caBundle = CaBundle.ensure(context)
        if (caBundle == null) {
            // Not a quiet fallback: without a trust store every HTTPS link fails at the
            // handshake, and the row has to say that instead of "failed".
            trustProblem = Strings.get(R.string.err_no_trust_store, CaBundle.lastProblem.orEmpty())
            engineLines.addLast("no usable CA bundle: " + CaBundle.lastProblem.orEmpty())
        } else {
            trustProblem = null
        }

        val config = Aria2LaunchConfig(
            binary = binary,
            port = port,
            secret = secret,
            downloadDir = downloadDir,
            logFile = logFile,
            sessionFile = java.io.File(context.filesDir, "aria2-session.txt"),
            split = settings.connectionsPerFile.coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_FILE),
            connectionsPerServer = settings.connectionsPerServer.coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_SERVER),
            caBundle = caBundle,
            dht = settings.torrentDht,
            lpd = settings.torrentLpd,
            seed = settings.torrentSeed,
            seedRatio = settings.torrentSeedRatio,
        )

        // The log outlives the app and is the only witness of what the engine did, so it says
        // which build wrote it and whether the trust store loaded. Without this, a log from a
        // phone is a wall of NOTICE lines that names no version.
        runCatching {
            // Read from the installed package rather than a generated constant: the build has
            // no BuildConfig, and this is the version that is actually on the phone.
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            logFile.appendText(
                "eldeeb " + (info.versionName ?: "?") + " (" + info.longVersionCode + ") starting, " +
                    "CA bundle: " + (CaBundle.lastSummary ?: CaBundle.lastProblem ?: "none") + "\n",
            )
        }

        // aria2 refuses an --input-file that is not there, so the first run gets an empty one.
        runCatching {
            config.sessionFile.parentFile?.mkdirs()
            if (!config.sessionFile.exists()) config.sessionFile.createNewFile()
        }
        val started = runCatching {
            ProcessBuilder(Aria2Launcher.command(config))
                .redirectErrorStream(true)
                .start()
        }.getOrElse { error ->
            fail(Strings.get(R.string.err_engine_dead))
            return
        }
        process = started
        outputJob = scope.launch { drainOutput(started) }

        val rpc = Aria2Client(port, secret)
        var version: String? = null
        repeat(40) {
            if (version != null) return@repeat
            runCatching { rpc.version() }.onSuccess { version = it }
            if (version == null) delay(400)
        }
        if (version == null) {
            fail(Strings.get(R.string.err_engine_no_answer, engineLines.lastOrNull() ?: Strings.get(R.string.msg_nothing)))
            return
        }

        client = rpc
        booting = false
        _state.value = _state.value.copy(
            running = true,
            starting = false,
            aria2Version = version,
            engineError = null,
        )
        applyGlobalOptions()
        watchSettings()
        pollJob = scope.launch { pollLoop() }
    }

    /**
     * aria2 could not read the trust store.
     *
     * The file is rewritten from the shipped bundle and the engine is restarted once, because
     * an engine with no trust anchors is worse than a slow start: every HTTPS row would fail
     * with a handshake error that blames the server. One retry per process, and if it fails
     * again the row says so with aria2's own line instead of pretending.
     */
    private fun onTrustStoreFailed() {
        if (!trustRetried.compareAndSet(false, true)) return
        scope.launch {
            val bundle = withContext(Dispatchers.IO) { CaBundle.ensure(context) }
            if (bundle == null) {
                trustProblem = Strings.get(R.string.err_no_trust_store, CaBundle.lastProblem.orEmpty())
                _state.value = _state.value.copy(engineError = trustProblem)
                return@launch
            }
            engineLines.addLast("trust store reloaded: " + (CaBundle.lastSummary ?: "?"))
            restartEngine()
        }
    }

    /** Stops the engine and starts it again against the bundle that was just written. */
    private suspend fun restartEngine() {
        pollJob?.cancel()
        pollJob = null
        client = null
        runCatching { process?.destroy() }
        process = null
        outputJob?.cancel()
        _state.value = _state.value.copy(running = false, starting = true)
        delay(700)
        boot()
    }

    private fun fail(message: String) {
        // The engine is dead, but the rows that were running when it died are still on disk.
        // Showing them paused is the honest picture: the bytes are there, and the engine
        // coming back is all a resume needs.
        if (!restored) {
            restored = true
            runCatching { adopt(emptyList()) }
        }
        booting = false
        _state.value = _state.value.copy(
            running = false,
            starting = false,
            engineError = message,
            lastEngineLine = engineLines.lastOrNull(),
        )
    }

    private suspend fun drainOutput(process: Process) {
        runCatching {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    if (engineLines.size > 40) engineLines.removeFirst()
                    engineLines.addLast(line)
                    _state.value = _state.value.copy(lastEngineLine = line)
                    // The engine could not read the file it was given. It does not stop: it
                    // carries on with an empty trust store, which fails every HTTPS download
                    // with a handshake error that names the server and not the real cause.
                    if (line.contains("Failed to load trusted CA certificates")) onTrustStoreFailed()
                }
            }
        }
        if (_state.value.running) {
            // The raw last line stays in lastEngineLine for diagnosis; it is never shown.
            fail(Strings.get(R.string.err_engine_stopped))
        }
    }

    private fun watchSettings() {
        settingsJob?.cancel()
        settingsJob = scope.launch {
            settingsStore.settings.collect { settings ->
                applyGlobalOptions()
                val unlimited = unlimitedNow(settings)
                val rpc = client ?: return@collect
                for (item in _state.value.items.filter { it.isRunning }) {
                    runCatching {
                        rpc.changeOption(
                            item.gid,
                            Aria2Options.perDownloadOptions(settings, unlimited, hostByGid[item.gid].orEmpty())
                        )
                    }
                }
            }
        }
    }

    private fun unlimitedNow(settings: SpeedSettings = settingsStore.settings.value): Boolean =
        settings.maxWifiMode && network.isWifi.value

    private fun applyGlobalOptions() {
        val rpc = client ?: return
        val settings = settingsStore.settings.value
        runCatching { rpc.changeGlobalOption(Aria2Options.globalOptions(settings, unlimitedNow(settings))) }
    }

    private suspend fun pollLoop() {
        val rpc = client ?: return
        while (scope.isActive) {
            try {
                pollOnce(rpc)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failed: Throwable) {
                // One bad pass is not the end of the engine: the reason goes to the log and
                // the next pass tries again. A poll that threw used to take the whole app
                // down with it, which is what a crash in the middle of a download was.
                Crash.note(context, "poll", failed)
            }
            delay(700)
        }
    }

    /** One pass: read aria2, judge every row, show it, and remember what is in flight. */
    private suspend fun pollOnce(rpc: Aria2Client) {
        val settings = settingsStore.settings.value
        val onWifi = network.isWifi.value

        if (settings.wifiOnly && !onWifi) {
            if (!pausedForWifi) {
                runCatching { rpc.pauseAll() }
                pausedForWifi = true
            }
        } else if (pausedForWifi) {
            runCatching { rpc.unpauseAll() }
            pausedForWifi = false
        }

        val judged = DownloadReconcile.apply(
            items = runCatching { snapshot(rpc) }.getOrElse { emptyList() },
            // The row follows the file. aria2 can fail a download the app's own stack then
            // finishes, and the row used to keep saying "failed" over a file that was
            // sitting on the phone.
            sizeOf = { row ->
                val file = File(row.dir.ifBlank { downloadDir.absolutePath }, row.name)
                if (file.exists()) file.length() else null
            },
            urlOf = { row -> urlByGid[row.gid] },
        )
        // A row that has not moved a byte in minutes is not downloading, whatever aria2 says.
        val items = judgeRows(judged, rpc)
        if (!restored) {
            restored = true
            adopt(items)
            // Files that already reached the phone with no extension get theirs back, once.
            scope.launch { repairExtensionlessFiles() }
        }
        retryRefusedHandshakes(items)
        retryAfterHandshakeFailure(items, rpc, settings)
        recordHistory(items)
        // A stream moves bytes too: its speed belongs in the summary, or the header reads
        // zero while a film is downloading right under it.
        val streams = hlsItems()
        val total = items.filter { it.status == DownloadItem.Status.ACTIVE }.sumOf { it.speedBps } +
            streams.filter { it.status == DownloadItem.Status.ACTIVE }.sumOf { it.speedBps }
        speedMeter.add(total)
        // The bytes are judged before they are published: a page saved as a file must never
        // reach Downloads/ElDeeb and must never show as a finished download.
        verifyFinished(items)
        sniffFinished(items)
        publishFinished(items, settings)

        val shown = items + blobItems() + streams + fallbacks.values.toList()
        _state.value = _state.value.copy(
            items = shown,
            urls = shown.mapNotNull { row -> urlByGid[row.gid]?.let { row.gid to it } }.toMap(),
            totalSpeed = total,
            peakSpeed = speedMeter.peak(),
            speedSeries = speedMeter.series(),
            waitingForWifi = pausedForWifi,
            unlimitedNow = unlimitedNow(settings),
            notices = notices.toMap(),
        )
        persistActive(_state.value.items)
    }

    /**
     * Ends the rows that will never end themselves.
     *
     * aria2 can hold a transfer open on a connection that is gone, retry a link that answers
     * nothing, or leave a row in a queue that will not move. The row then spins for ever - which
     * is exactly what he described: it takes a very long time and neither finishes nor fails.
     * The watch gives such a row one honest outcome and a sentence that says why.
     *
     * A row can also be ended from elsewhere in the engine (an unpause aria2 refused, a link
     * that is no longer known); those land in [forced] and are applied here, on every pass, so
     * the reason cannot be washed away by the next snapshot.
     */
    private fun judgeRows(items: List<DownloadItem>, rpc: Aria2Client): List<DownloadItem> {
        val now = System.currentTimeMillis()
        val out = ArrayList<DownloadItem>(items.size)
        for (item in items) {
            val said = forced[item.gid]
            if (said != null) {
                out += item.copy(status = DownloadItem.Status.ERROR, error = said, speedBps = 0L)
                continue
            }
            if (item.isHls || item.isBlob) {
                out += item
                continue
            }
            val previous = stallSamples[item.gid]
            val stuck = item.gid !in stallEnded &&
                StallWatch.isStalled(item.status, item.doneBytes, previous, now)
            val sample = StallWatch.observe(item.status, item.doneBytes, previous, now)
            if (sample == null) stallSamples.remove(item.gid) else stallSamples[item.gid] = sample
            if (!stuck) {
                out += item
                continue
            }
            stallEnded.add(item.gid)
            val reason = if (item.status == DownloadItem.Status.WAITING) {
                Strings.get(R.string.err_stalled_waiting)
            } else {
                Strings.get(R.string.err_stalled)
            }
            out += item.copy(status = DownloadItem.Status.ERROR, error = reason, speedBps = 0L)
            // Out of aria2 as well: left there it is handed back on the next pass and the row
            // looks alive again with the same dead connection behind it.
            runCatching { rpc.remove(item.gid) }
            runCatching { rpc.removeResult(item.gid) }
            engineLines.addLast("stalled: " + item.name)
        }
        return out
    }

    /** Ends a row with a reason, on screen and in the history, without touching its bytes. */
    private fun markFailed(gid: String, reason: String) {
        forced[gid] = reason
        fallbacks[gid]?.let { row ->
            fallbacks[gid] = row.copy(status = DownloadItem.Status.ERROR, error = reason, speedBps = 0L)
            emitFallbacks()
            return
        }
        _state.value = _state.value.copy(
            items = _state.value.items.map { item ->
                if (item.gid == gid) {
                    item.copy(status = DownloadItem.Status.ERROR, error = reason, speedBps = 0L)
                } else {
                    item
                }
            },
        )
    }

    /**
     * Puts back the rows that were running when the process died, and adopts what is on disk.
     *
     * aria2 restores its own queue from its session file, so a download it was running comes
     * back by itself. What it cannot restore is the app's own work: a stream assembled from
     * pieces, a file a page made in memory. Those rows are read back here, pointing at the
     * bytes that are still on the phone, and they come back paused - a resume carries on from
     * the piece that was in flight, not from the first one.
     *
     * Then the folder itself is read. A partial with no row pointing at it is invisible: it
     * sits in the app's own private directory, which no file manager or gallery shows. Rather
     * than delete it, the row is rebuilt from it, so the bytes are visible and can be finished.
     */
    private fun adopt(items: List<DownloadItem>) {
        val liveIds = items.map { it.gid }.toHashSet()
        val liveNames = items.map { it.dir + "/" + it.name }.toHashSet()
        for (row in restorePending) {
            val sameFile = (row.dir + "/" + row.name) in liveNames
            if (row.id in liveIds || sameFile) {
                // aria2 already has it: keep its address, which aria2 cannot give back.
                if (row.url.isNotBlank()) {
                    urlByGid[row.id] = row.url
                    urlByAriaGid[row.id] = row.url
                }
                continue
            }
            if (row.url.isNotBlank()) urlByGid[row.id] = row.url
            when (row.kind) {
                ActiveRow.Kind.HLS -> {
                    // Only if the pieces are still there: a row with nothing behind it would
                    // offer a resume that has nothing to resume from.
                    val workDir = File(downloadDir, ".hls-" + row.id)
                    if (workDir.exists()) hlsStreams[row.id] = HlsDownload(
                        gid = row.id,
                        url = row.url,
                        baseName = row.name.substringBeforeLast('.'),
                        dir = downloadDir,
                        workDir = workDir,
                        headers = row.headers,
                    ).apply {
                        status = DownloadItem.Status.PAUSED
                        name = row.name
                        doneBytes = row.doneBytes
                        totalBytes = row.totalBytes
                        speedBps = 0L
                    }
                }
                else -> fallbacks[row.id] = DownloadItem(
                    gid = row.id,
                    name = row.name,
                    totalBytes = row.totalBytes,
                    doneBytes = row.doneBytes,
                    speedBps = 0L,
                    status = DownloadItem.Status.PAUSED,
                    connections = 0,
                    sources = 0,
                    dir = row.dir,
                    error = null,
                    isTorrent = false,
                    isSingleServer = true,
                    seeders = 0,
                )
            }
        }
        restorePending = emptyList()
        adoptFromDisk(liveIds)
        emitHls()
        emitFallbacks()
    }

    /** Rows for whatever is sitting in the download folder with nothing pointing at it. */
    private fun adoptFromDisk(liveIds: Set<String>) {
        val files = runCatching { downloadDir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        val named = (_state.value.items.map { it.name } + fallbacks.values.map { it.name }).toHashSet()
        for (entry in files) {
            if (entry.isDirectory && entry.name.startsWith(".hls-")) {
                val gid = entry.name.removePrefix(".hls-")
                if (gid in liveIds || hlsStreams.containsKey(gid)) continue
                val joined = runCatching {
                    entry.listFiles()?.firstOrNull { it.isFile && !it.name.startsWith("seg-") }
                }.getOrNull() ?: continue
                if (joined.name in named) continue
                hlsStreams[gid] = HlsDownload(
                    gid = gid,
                    url = "",
                    baseName = joined.name.substringBeforeLast('.'),
                    dir = downloadDir,
                    workDir = entry,
                    headers = emptyMap(),
                ).apply {
                    status = DownloadItem.Status.PAUSED
                    name = joined.name
                    doneBytes = joined.length()
                    totalBytes = 0L
                    speedBps = 0L
                }
                continue
            }
            // aria2's own control file: the partial is <name> with <name>.aria2 beside it.
            if (!entry.isFile || !entry.name.endsWith(".aria2")) continue
            val name = entry.name.removeSuffix(".aria2")
            if (name in named || name in liveIds) continue
            val partial = File(downloadDir, name)
            if (!partial.exists()) continue
            val gid = "orphan-" + name.hashCode().toUInt().toString(16)
            if (gid in liveIds) continue
            fallbacks[gid] = DownloadItem(
                gid = gid,
                name = name,
                totalBytes = 0L,
                doneBytes = partial.length(),
                speedBps = 0L,
                status = DownloadItem.Status.PAUSED,
                connections = 0,
                sources = 0,
                dir = downloadDir.absolutePath,
                error = null,
                isTorrent = false,
                isSingleServer = true,
                seeders = 0,
            )
        }
    }

    /**
     * Writes the in-flight list now.
     *
     * Called on every poll, and once more from the crash handler before the process goes: a
     * row that is in memory when the process dies is a row he has lost, and the point of the
     * file is that it is already on disk by then.
     */
    private fun persistActive(items: List<DownloadItem>, force: Boolean = false) {
        val live = items.filter {
            it.status == DownloadItem.Status.ACTIVE ||
                it.status == DownloadItem.Status.WAITING ||
                it.status == DownloadItem.Status.PAUSED ||
                it.status == DownloadItem.Status.VERIFYING
        }
        val signature = live.joinToString("|") {
            it.gid + ":" + it.status + ":" + (it.doneBytes / 262144L) + ":" + it.totalBytes
        }
        val now = System.currentTimeMillis()
        if (!force && signature == lastActiveSignature && now - lastActiveWrite < 5_000L) return
        lastActiveSignature = signature
        lastActiveWrite = now
        val rows = live.map { item ->
            ActiveRow(
                id = item.gid,
                url = urlByGid[item.gid].orEmpty(),
                name = item.name,
                dir = item.dir,
                kind = when {
                    item.isHls -> ActiveRow.Kind.HLS
                    item.isBlob -> ActiveRow.Kind.BLOB
                    else -> ActiveRow.Kind.ARIA2
                },
                doneBytes = item.doneBytes,
                totalBytes = item.totalBytes,
                headers = hlsStreams[item.gid]?.headers.orEmpty(),
                updatedAt = now,
            )
        }
        runCatching { activeStore.save(rows) }
    }

    /** The crash handler calls this: the list is on disk before the process goes. */
    fun flushActive() {
        persistActive(_state.value.items, force = true)
    }

    /** The HTTP status inside a raw failure line, when the line carries one. */
    private fun statusIn(raw: String?): Int? =
        raw?.let { Regex("HTTP\\s+(\\d{3})").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }

    /**
     * Writes each download that has ended into the history, once.
     *
     * aria2 forgets a gid as soon as the app restarts, and its own stopped list is capped, so
     * without this the list he scrolls through would be empty the next morning.
     */
    private fun recordHistory(items: List<DownloadItem>) {
        var changed = false
        for (item in items) {
            if (item.status != DownloadItem.Status.COMPLETE && item.status != DownloadItem.Status.ERROR) continue
            if (item.gid in forgotten) continue
            if (!recorded.add(item.gid)) continue
            // A page saved as a file is a failure, not a download: the row is recorded with the
            // reason the bytes were refused.
            val reject = _state.value.contentRejects[item.gid]
            val outcome = when {
                reject != null -> DownloadRecord.Outcome.FAILED
                item.status == DownloadItem.Status.COMPLETE -> DownloadRecord.Outcome.COMPLETE
                else -> DownloadRecord.Outcome.FAILED
            }
            history.add(
                DownloadRecord(
                    id = item.gid,
                    name = item.name,
                    url = urlByGid[item.gid].orEmpty(),
                    dir = item.dir,
                    totalBytes = item.totalBytes,
                    doneBytes = item.doneBytes,
                    outcome = outcome,
                    endedAt = System.currentTimeMillis(),
                    isTorrent = item.isTorrent,
                    reason = reject ?: item.error,
                    rawError = reject ?: item.errorRaw,
                    httpStatus = statusIn(reject ?: item.errorRaw),
                ),
            )
            changed = true
        }
        if (changed) _state.value = _state.value.copy(history = history.records.value)
    }

    /**
     * One retry, with fewer connections, when aria2 reports a TLS handshake failure.
     *
     * Sixteen connections to one server is what the speed slider asks for, and a store edge
     * that starts refusing handshakes part way through the transfer looks exactly like a
     * certificate problem to aria2. Retrying the same URLs once with four connections tells
     * the two apart: if it is the connection count, the retry runs; if the certificate really
     * is untrusted, it fails again and the row keeps the honest sentence. One retry per gid,
     * never more, and the new row says what happened.
     */
    private fun retryAfterHandshakeFailure(
        items: List<DownloadItem>,
        rpc: Aria2Client,
        settings: SpeedSettings,
    ) {
        for (item in items) {
            if (item.status != DownloadItem.Status.ERROR) continue
            if (!PlainError.isTlsFailure(item.errorRaw)) continue
            if (item.isTorrent || item.isBlob || item.isHls) continue
            if (!retriedGently.add(item.gid)) continue
            val done = runCatching {
                val files = rpc.tellStatus(item.gid, listOf("files")).optJSONArray("files")
                val uris = files?.optJSONObject(0)?.optJSONArray("uris")
                val links = (0 until (uris?.length() ?: 0)).mapNotNull { index ->
                    uris?.optJSONObject(index)?.optString("uri")?.takeIf { it.isNotBlank() }
                }
                if (links.isEmpty()) return@runCatching false

                val unlimited = unlimitedNow(settings)
                val options = Aria2Options
                    .perDownloadOptions(settings, unlimited, hostByGid[item.gid].orEmpty(), Session.userAgent())
                    .toMutableMap()
                options["split"] = "4"
                options["max-connection-per-server"] = "4"

                val headers = LinkedHashMap<String, String>()
                headers.putAll(Session.headersFor(links.first()))
                Session.cookieHeaderFor(links.first())?.let { headers["Cookie"] = it }

                val gid = rpc.addUriWithHeaders(links, options, headers.map { (k, v) -> "$k: $v" })
                hostByGid[gid] = hostByGid[item.gid].orEmpty()
                urlByAriaGid[gid] = urlByGid[item.gid].orEmpty()
                urlByGid[gid] = urlByGid[item.gid].orEmpty()
                retriedGently.add(gid)
                notices[gid] =
                    Strings.get(R.string.msg_tls_midway)
                runCatching { rpc.removeResult(item.gid) }
                hostByGid.remove(item.gid)
                _state.value = _state.value.copy(notices = notices.toMap())
                true
            }.getOrDefault(false)
            if (done) break
        }
    }

    /**
     * A finished download whose bytes are a web page or a JSON body is not a download. Sites
     * that answer with a page - a login wall, an expired link, a bot check - used to end as a
     * successful 3 KB "file"; now they end as a failure with a reason.
     */
    /**
 * A finished download has to be a file on the phone.
 *
 * aria2 answering "complete" only means it finished its own bookkeeping. A name that was
 * already there, a folder that refused the write, a transfer that stopped short - each of
 * those ended as a 100% card with nothing behind it, and the person had no way to tell.
 */
private fun verifyFinished(items: List<DownloadItem>) {
    for (item in items) {
        if (item.status != DownloadItem.Status.COMPLETE) continue
        // A torrent is many files under one name; the single-path check would lie about it.
        if (item.isTorrent) continue
        if (!verified.add(item.gid)) continue
        val dir = item.dir.takeIf { it.isNotBlank() }?.let { File(it) } ?: downloadDir
        val problem = Completion.problem(dir, item.name, item.totalBytes)
        if (problem != null) {
            _state.value = _state.value.copy(
                contentRejects = _state.value.contentRejects + (item.gid to problem),
            )
        }
    }
}

private fun sniffFinished(items: List<DownloadItem>) {
        for (item in items) {
            if (item.status != DownloadItem.Status.COMPLETE) continue
            if (!sniffed.add(item.gid)) continue
            val file = File(item.dir, item.name)
            val head = runCatching {
                file.inputStream().use { stream ->
                    val buffer = ByteArray(96)
                    val read = stream.read(buffer)
                    if (read <= 0) "" else String(buffer, 0, read, Charsets.UTF_8).trimStart()
                }
            }.getOrNull().orEmpty()
            if (head.isEmpty()) continue
            val reason = ContentSniff.reason(head) ?: continue
            // A page is not a file: drop it instead of leaving junk in the folder, and keep the
            // row out of the published set below.
            runCatching { file.delete() }
            _state.value = _state.value.copy(
                contentRejects = _state.value.contentRejects + (item.gid to reason),
            )
        }
    }

    private fun snapshot(rpc: Aria2Client): List<DownloadItem> {
        val keys = DownloadItem.KEYS
        val active = rpc.tellActive(keys).map { DownloadItem.from(it) }
        val waiting = rpc.tellWaiting(0, 30, keys).map { DownloadItem.from(it) }
        val stopped = rpc.tellStopped(0, 40, keys).map { DownloadItem.from(it) }
        // A page saved as a file is a failure, so it reads as one on the card: no 100%, no
        // "complete", just the Arabic reason.
        val rejects = _state.value.contentRejects
        // A row he cancelled is gone, whatever aria2 still lists: without this the next poll put
        // it straight back on screen and the cancel button looked dead.
        val all = RowCleanup.withoutForgotten((active + waiting + stopped).distinctBy { it.gid }, forgotten)
        return if (rejects.isEmpty()) all else all.map { item ->
            val reason = rejects[item.gid]
            if (reason != null && item.status == DownloadItem.Status.COMPLETE) {
                item.copy(status = DownloadItem.Status.ERROR, error = reason)
            } else {
                item
            }
        }
    }

    private fun publishFinished(items: List<DownloadItem>, settings: SpeedSettings) {
        if (!settings.saveToDownloadsFolder) return
        val rejects = _state.value.contentRejects
        for (item in items) {
            if (item.status != DownloadItem.Status.COMPLETE) continue
            if (rejects.containsKey(item.gid)) continue
            if (item.gid in published) continue
            published.add(item.gid)
            // The same file can be named by two rows - the engine's failed one and the one that
            // finished it. Copying it twice leaves him two identical files in Downloads.
            if (!publishedPaths.add(File(item.dir.ifBlank { downloadDir.absolutePath }, item.name).absolutePath)) continue
            // The copy into Downloads runs after aria2 already says "complete", and until it
            // lands the file cannot be opened. The card must not claim it is done meanwhile.
            _state.value = _state.value.copy(publishing = _state.value.publishing + item.gid)
            val source = File(item.dir, item.name)
            scope.launch {
                val uri = withContext(Dispatchers.IO) { FileSaver.publish(context, source) }
                _state.value = _state.value.copy(
                    publishing = _state.value.publishing - item.gid,
                    publishedUris = if (uri == null) {
                        _state.value.publishedUris
                    } else {
                        _state.value.publishedUris + (item.gid to uri.toString())
                    },
                )
            }
        }
    }

    /** Waits for a running engine, or says why there is none. */
    private suspend fun readyClient(): Result<Aria2Client> {
        startIfNeeded()
        var waited = 0
        while (!_state.value.running && _state.value.engineError == null && waited < 60) {
            delay(300)
            waited++
        }
        _state.value.engineError?.let { return Result.failure(IllegalStateException(it)) }
        val rpc = client ?: return Result.failure(IllegalStateException(Strings.get(R.string.err_engine_starting)))
        return Result.success(rpc)
    }

    /**
     * Is this a link the app may download?
     *
     * Mo's rule is media, archives and apps - not pages. The name settles most links, but the
     * media a site hands back often has no name at all: `googlevideo.com/videoplayback`,
     * `cdn.example/stream/8f3a`, a TikTok CDN path. Those were refused as "not media" while
     * they were the very file he had just picked in the sheet, so when the name says nothing
     * the server is asked what it is sending, and the answer decides. A name that already says
     * "document" is never asked: that is the case the rule exists for.
     */
    /**
     * Media only: sound, pictures, video, music, and the two he allowed (zip, apk).
     *
     * A link with no extension is asked what it is, and the question is asked with the headers
     * the site gave the extractor. Without them a CDN answers 403 and the answer reads as "not a
     * media file" - which is how a TikTok video link failed while its own resolved stream was a
     * perfectly good mp4.
     */
    private suspend fun mediaAllowed(url: String, headers: Map<String, String> = emptyMap()): Boolean {
        if (MediaTypes.isAllowed(url)) return true
        if (MediaTypes.extensionOf(url).isNotEmpty()) return false
        val type = withContext(Dispatchers.IO) { contentTypeOf(url, headers) }
        // No answer is not the same as "not media": when the caller already resolved this link
        // through the extractor, the stream it handed us is the evidence, not a probe the CDN
        // may refuse for its own reasons.
        if (type == null) return headers.isNotEmpty()
        return MediaTypes.isAllowed(url, type)
    }

    /** The Content-Type of one link, asked with a one-byte range so nothing is downloaded. */
    private fun contentTypeOf(url: String, extraHeaders: Map<String, String> = emptyMap()): String? = runCatching {
        val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=0-0")
            setRequestProperty("Accept", "*/*")
            setRequestProperty("User-Agent", Session.userAgent())
            Session.headersFor(url).forEach { (key, value) -> if (key.isNotBlank()) setRequestProperty(key, value) }
            extraHeaders.forEach { (key, value) -> if (key.isNotBlank()) setRequestProperty(key, value) }
            Session.cookieHeaderFor(url)?.let { setRequestProperty("Cookie", it) }
        }
        try {
            if (connection.responseCode !in 200..299) null else connection.contentType
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    /** A .torrent file the user opened or shared: aria2 takes it as base64 over RPC. */
    suspend fun addTorrentFile(bytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        // The notification is what makes a download visible, and the share sheet closes the
        // moment the pick is made: the service is started here, not left to the caller.
        DownloadService.ensureStarted(context)
        if (bytes.isEmpty()) return@withContext Result.failure(IllegalArgumentException(Strings.get(R.string.err_torrent_empty)))
        val rpc = readyClient().getOrElse { return@withContext Result.failure(it) }
        val settings = settingsStore.settings.value
        val unlimited = unlimitedNow(settings)
        return@withContext try {
            val gid = rpc.addTorrent(
                Base64.encodeToString(bytes, Base64.NO_WRAP),
                Aria2Options.perDownloadOptions(settings, unlimited, ""),
            )
            hostByGid[gid] = ""
            Result.success(gid)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /** A resolved media URL straight from the site, with the headers that go with it. */
    suspend fun addDirect(
        url: String,
        headers: Map<String, String>,
        note: String? = null,
        fileName: String? = null,
        /**
         * One socket, no splitting. A photo post is twenty small pictures on one CDN: sixteen
         * connections each is hundreds of sockets at once, and the CDN answers by refusing.
         */
        singleConnection: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        DownloadService.ensureStarted(context)
        if (url.isBlank()) return@withContext Result.failure(IllegalArgumentException(Strings.get(R.string.err_link_empty)))
        // Media only: sound, pictures, video, music, and the two he allowed (zip, apk). The
        // headers travel with the question: a resolved stream from a site only answers when it
        // is asked the way that site expects.
        if (!mediaAllowed(url, headers)) {
            return@withContext Result.failure(IllegalArgumentException(Strings.get(R.string.err_not_media)))
        }
        // A playlist is not a file: aria2 would save a few KB of text and call it done.
        if (Streams.isManifest(url)) {
            // A playlist is not a file, and aria2 would save the few KB of text and call it
            // done. An HLS playlist the app can build itself; anything else is still refused.
            if (Streams.isHls(url)) {
                return@withContext Result.success(startHls(url, headers, fileName))
            }
            return@withContext Result.failure(IllegalArgumentException(Streams.refusal(url)))
        }
        val rpc = readyClient().getOrElse { return@withContext Result.failure(it) }
        val settings = settingsStore.settings.value
        val unlimited = unlimitedNow(settings)
        val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
        return@withContext try {
            // The session's headers go first and the site's own headers win where they overlap.
            val merged = LinkedHashMap<String, String>()
            merged.putAll(Session.headersFor(url))
            Session.cookieHeaderFor(url)?.let { merged["Cookie"] = it }
            headers.forEach { (k, v) -> merged[k] = v }
            // One user agent, not two: aria2 sets its own from the option, so a User-Agent
            // header line beside it could leave the CDN seeing the desktop string the site
            // gave us instead of the phone string its media URLs expect.
            val userAgent = merged.remove("User-Agent") ?: Session.userAgent()
            val headerLines = merged.map { (k, v) -> "$k: $v" }
            val options = Aria2Options.perDownloadOptions(settings, unlimited, host, userAgent)
                .toMutableMap()
            if (singleConnection) {
                options["split"] = "1"
                options["max-connection-per-server"] = "1"
            }
            // A media URL whose path ends in "/" gives aria2 nothing to name the file after, so
            // it calls every one of them "index.html". The site's own title is the real name.
            // A name he can read: the link's own name when it has one, the page title otherwise.
            options["out"] = UniqueName.free(downloadDir, DownloadNaming.nameFor(url, fileName))
            val gid = rpc.addUriWithHeaders(listOf(url), options, headerLines)
            hostByGid[gid] = host
            // The URL has to be remembered here: this is the only place a normal download's gid
            // is created, and without it a refused handshake has nothing to retry and «حاول تاني»
            // has nothing to re-add.
            urlByAriaGid[gid] = url
            urlByGid[gid] = url
            if (note != null) {
                notices[gid] = note
                _state.value = _state.value.copy(notices = notices.toMap())
            }
            Result.success(gid)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun add(
    rawUrl: String,
    dir: String? = null,
    out: String? = null,
    /**
     * False only for a retry: that one is meant to land on the half-file already on disk.
     * Everything else gets a free name, so a second download of the same name is a second
     * file instead of aria2 finding the old one complete and reporting 100% in a second.
     */
    unique: Boolean = true,
): Result<String> = withContext(Dispatchers.IO) {
        DownloadService.ensureStarted(context)
        val url = rawUrl.trim()
        val isMagnet = url.startsWith("magnet:", ignoreCase = true)
        if (!isMagnet && !url.startsWith("http://") && !url.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException(Strings.get(R.string.err_link_scheme)))
        }
        if (!mediaAllowed(url)) {
            return@withContext Result.failure(IllegalArgumentException(Strings.get(R.string.err_not_media)))
        }
        // An HLS link is not a file aria2 can fetch: it belongs to the stream downloader, which
        // creates the row first and fills it as the pieces arrive. Refusing it here is what made
        // a download started from the media sheet vanish without a row.
        if (Streams.isHls(url)) {
            return@withContext runCatching { startHls(url) }
        }
        if (Streams.isManifest(url)) {
            return@withContext Result.failure(IllegalArgumentException(Streams.refusal(url)))
        }
        // The same link while it is still moving is the same download, not a second row. A retry
        // is the exception: it is meant to land on the row that already exists.
        if (unique && !isMagnet) {
            DuplicateGuard.runningGid(_state.value.items, { row -> urlByGid[row.gid] }, url)
                ?.let { return@withContext Result.success(it) }
        }
        val rpc = readyClient().getOrElse { return@withContext Result.failure(it) }

        val settings = settingsStore.settings.value
        val unlimited = unlimitedNow(settings)
        val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
        val targetDir = dir ?: downloadDir.absolutePath
        // A plain link has no name of its own either: aria2 would save it as the URL's last
        // segment, which on a media CDN is a word like videoplayback. Torrents keep aria2's own
        // naming, because a magnet carries a real name inside it.
        // A link whose last segment is a bare id (a GitHub release asset is a UUID) says nothing
        // about the file, so the server is asked: its Content-Disposition carries the real name
        // and its Content-Type carries the extension. Without this the file landed on the phone
        // as "release-assets.githubusercontent" with no extension, and Android refused to install
        // the APK.
        val probe = if (!isMagnet && !DownloadNaming.looksNamed(url)) runCatching { probeName(url) }.getOrNull() else null
        val wanted = when {
            !out.isNullOrBlank() -> out
            isMagnet -> null
            else -> DownloadNaming.nameFor(url, probe?.first, mime = probe?.second)
        }
        val targetOut = when {
            wanted.isNullOrBlank() -> null
            unique -> UniqueName.free(File(targetDir), wanted)
            else -> wanted
        }
        val options = Aria2Options.perDownloadOptions(
            settings, unlimited, host, Session.userAgent(),
            dir = targetDir, out = targetOut,
        )
        return@withContext try {
            val headerMap = LinkedHashMap<String, String>()
            headerMap.putAll(Session.headersFor(url))
            Session.cookieHeaderFor(url)?.let { headerMap["Cookie"] = it }
            val gid = rpc.addUriWithHeaders(
                listOf(url),
                options,
                headerMap.map { (k, v) -> "$k: $v" },
            )
            hostByGid[gid] = host
            // Every transport path records its URL here. The first version of the handshake
            // fallback recorded it in addDirect only, so a download started from the UI had no
            // URL to retry and the fallback never ran - the same defect twice.
            urlByAriaGid[gid] = url
            urlByGid[gid] = url
            if (!isMagnet && Aria2Options.exceedsSingleServerCeiling(settings, unlimited, host)) {
                notices[gid] = Strings.get(R.string.msg_single_server, Strings.get(R.string.msg_split_ceiling))
            }
            Result.success(gid)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Gives a downloaded file the extension it should have had.
     *
     * A file that landed as "release-assets.githubusercontent" with no extension cannot be opened
     * by anything on the phone, and Android refuses to install it. Only completed rows, only when
     * the server answers with a type we know, and never over a file that already exists.
     */
    private suspend fun repairExtensionlessFiles() = withContext(Dispatchers.IO) {
        val broken = history.records.value.filter { record ->
            record.outcome == DownloadRecord.Outcome.COMPLETE &&
                record.url.isNotBlank() &&
                record.name.isNotBlank() &&
                !record.name.substringAfterLast('/').contains('.')
        }.take(20)
        for (record in broken) {
            val file = File(record.dir.ifBlank { downloadDir.absolutePath }, record.name)
            if (!file.isFile) continue
            val probe = runCatching { probeName(record.url) }.getOrNull() ?: continue
            val ext = DownloadNaming.extensionFor(probe.second)
                .ifBlank { DownloadNaming.extensionFor(DownloadNaming.mimeFromUrl(record.url)) }
            if (ext.isBlank()) continue
            val target = File(file.parentFile, file.name + ext)
            if (target.exists()) continue
            if (runCatching { file.renameTo(target) }.getOrDefault(false)) history.add(record.copy(name = target.name))
        }
    }

    /**
     * The server's own name and type for a link, asked with the same headers and cookies the
     * download itself will use. Null when the server will not answer a HEAD: the name then comes
     * from the link alone, as before.
     */
    private fun probeName(url: String): Pair<String?, String?>? {
        val conn = runCatching { java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection }.getOrNull() ?: return null
        return try {
            conn.requestMethod = "HEAD"
            conn.connectTimeout = 6_000
            conn.readTimeout = 6_000
            conn.instanceFollowRedirects = true
            Session.headersFor(url).forEach { (k, v) -> conn.setRequestProperty(k, v) }
            Session.cookieHeaderFor(url)?.let { conn.setRequestProperty("Cookie", it) }
            conn.setRequestProperty("User-Agent", Session.userAgent())
            if (conn.responseCode !in 200..299) return null
            val disposition = conn.getHeaderField("Content-Disposition")
            val name = disposition?.let { header ->
                Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(header)?.groupValues?.getOrNull(1)
            }
            name to conn.contentType
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    /**
     * Starts a download that a page will feed in chunks. Returns the gid the row uses; the
     * same row, notification and cancel as any other download, without a URL to fetch.
     */
    fun startBlob(name: String, totalBytes: Long, chunkSize: Int): String {
        DownloadService.ensureStarted(context)
        val safe = name.ifBlank { "blob-" + System.currentTimeMillis() }
            .replace('/', '_').replace('\\', '_')
        val gid = "blob-" + System.nanoTime()
        val size = if (chunkSize in 16_384..1_048_576) chunkSize else 65_536
        blobs[gid] = BlobDownload(gid, safe, downloadDir, totalBytes, size)
        emitBlobs()
        return gid
    }

    fun blobChunk(gid: String, index: Int, base64: String): Boolean {
        val blob = blobs[gid] ?: return false
        val accepted = blob.sink.accept(index, base64)
        if (accepted) {
            val now = System.currentTimeMillis()
            if (now - blob.lastEmitAt > 200L) {
                blob.lastEmitAt = now
                emitBlobs()
            }
        }
        return accepted
    }

    /**
     * Ends a blob download. A short file fails loudly instead of being published: a truncated
     * file that looks complete is worse than a failed download.
     */
    fun blobFinish(gid: String) {
        val blob = blobs[gid] ?: return
        val short = blob.shortFileError()
        if (short != null) {
            blob.status = DownloadItem.Status.ERROR
            blob.error = short
            blob.sink.cancel()
            emitBlobs()
            return
        }
        val file = blob.sink.finish()
        if (file == null) {
            blob.status = DownloadItem.Status.ERROR
            blob.error = Strings.get(R.string.err_page_closed)
            emitBlobs()
            return
        }
        blob.status = DownloadItem.Status.COMPLETE
        emitBlobs()
        _state.value = _state.value.copy(publishing = _state.value.publishing + gid)
        scope.launch {
            val uri = withContext(Dispatchers.IO) { FileSaver.publish(context, file) }
            _state.value = _state.value.copy(
                publishing = _state.value.publishing - gid,
                publishedUris = if (uri == null) {
                    _state.value.publishedUris
                } else {
                    _state.value.publishedUris + (gid to uri.toString())
                },
            )
        }
    }

    fun blobFail(gid: String, message: String) {
        val blob = blobs[gid] ?: return
        blob.status = DownloadItem.Status.ERROR
        // The page's own JavaScript wrote this; it is English and internal.
        blob.error = Strings.get(R.string.err_page_stopped)
        blob.sink.cancel()
        emitBlobs()
    }

    /**
     * Starts an HLS download. The playlist is not fetched here: the row appears at once and
     * the pieces start arriving behind it, the way every other download behaves.
     */
    fun startHls(url: String, headers: Map<String, String> = emptyMap(), name: String? = null): String {
        DownloadService.ensureStarted(context)
        val gid = "hls-" + System.nanoTime()
        // The same naming rule as every other download: the page title when the link has no
        // name of its own, never a meaningless path segment.
        val base = DownloadNaming.nameFor(url, name).substringBeforeLast('.')
        val stream = HlsDownload(
            gid = gid,
            url = url,
            baseName = base,
            dir = downloadDir,
            workDir = File(downloadDir, ".hls-" + gid),
            headers = headers,
        )
        hlsStreams[gid] = stream
        urlByGid[gid] = url
        emitHls()
        launchHls(stream)
        return gid
    }

    /**
     * The downloaded stream, as an MP4 when it came down as a transport stream.
     *
     * The .ts is kept if the rewrapping fails or produces nothing: a file that plays in some
     * players is worth more than no file, and the row says which one he has.
     */
    private fun rewrap(downloaded: File, stream: HlsDownload): File {
        if (!downloaded.name.endsWith(".ts", ignoreCase = true)) return downloaded
        val target = File(downloaded.parentFile, downloaded.name.substringBeforeLast('.') + ".mp4")
        val attempt = runCatching { TsRemux.remux(downloaded, target) }
        val result = attempt.getOrNull()
        if (result != null && result.videoSamples > 0) {
            downloaded.delete()
            return target
        }
        target.delete()
        stream.note = Strings.get(
            when ((attempt.exceptionOrNull() as? TsRemux.Unsupported)?.codec) {
                "HEVC" -> R.string.msg_remux_hevc
                "AC-3" -> R.string.msg_remux_ac3
                else -> R.string.msg_remux_kept_ts
            },
        )
        return downloaded
    }

    /** Runs (or carries on with) one HLS stream. Pieces already on disk are not fetched again. */
    private fun launchHls(stream: HlsDownload) {
        if (stream.job?.isActive == true) return
        stream.cancelRequested = false
        stream.status = DownloadItem.Status.ACTIVE
        stream.error = null
        stream.note = null
        stream.workDir.mkdirs()
        val headersFor: (String) -> Map<String, String> = { target ->
            val merged = LinkedHashMap<String, String>()
            merged.putAll(Session.headersFor(target))
            Session.cookieHeaderFor(target)?.let { merged["Cookie"] = it }
            stream.headers.forEach { (k, v) -> merged[k] = v }
            merged.remove("User-Agent")
            merged["User-Agent"] = Session.userAgent()
            merged
        }
        val fetcher = HlsFetcher(
            headersFor = headersFor,
            workDir = stream.workDir,
            onProgress = { done, total, speed ->
                stream.doneBytes = done
                if (total > 0L) stream.totalBytes = total
                stream.speedBps = speed
                val now = System.currentTimeMillis()
                if (now - lastHlsEmit > 400L) {
                    lastHlsEmit = now
                    emitHls()
                }
            },
            isCancelled = { stream.cancelRequested },
        )
        stream.job = scope.launch {
            try {
                // The sheet measured this URL before the button was pressed. Ask the same
                // question again, the same way, and refuse to save something else.
                // Defence in depth: the sheet keeps adverts out, and so does the engine.
                if (com.mohamedsaad.eldeeb.ui.looksLikeAd(stream.url, stream.baseName) ||
                    stream.url.contains("iframes-v1-a1")
                ) {
                    throw IllegalStateException(Strings.get(R.string.msg_ad_link))
                }
                val expected = HlsExpect.take(stream.url)
                if (expected != null) {
                    val now = withContext(Dispatchers.IO) {
                        HlsInspect.inspect(stream.url, headersFor)
                    }
                    val wanted = expected[0]
                    if (now != null && wanted > 0) {
                        val tolerance = maxOf(30, wanted / 20)
                        if (kotlin.math.abs(now.durationSeconds - wanted) > tolerance) {
                            throw IllegalStateException(
                                Strings.get(
                                    R.string.err_duration_changed,
                                    wanted,
                                    now.durationSeconds,
                                ),
                            )
                        }
                    }
                }
                val fetched = withContext(Dispatchers.IO) { fetcher.fetch(stream.url, stream.baseName) }
                // A transport stream does not open in the phone's gallery: the pieces came down
                // as .ts, and the same bytes rewrapped as MP4 do. Only a .ts is rewritten - an
                // fMP4 stream already is an MP4 - and a rewrapping that fails keeps the .ts
                // and says so, rather than handing back a file that opens to nothing.
                val built = withContext(Dispatchers.IO) { rewrap(fetched, stream) }
                val target = withContext(Dispatchers.IO) {
                    val free = UniqueName.free(downloadDir, built.name)
                    val moved = File(downloadDir, free)
                    if (moved.exists()) moved.delete()
                    if (!built.renameTo(moved)) {
                        built.copyTo(moved, overwrite = true)
                        built.delete()
                    }
                    moved
                }
                stream.name = target.name
                stream.doneBytes = target.length()
                stream.totalBytes = target.length()
                stream.speedBps = 0L
                stream.status = DownloadItem.Status.COMPLETE
                emitHls()
                _state.value = _state.value.copy(publishing = _state.value.publishing + stream.gid)
                val uri = withContext(Dispatchers.IO) { FileSaver.publish(context, target) }
                _state.value = _state.value.copy(
                    publishing = _state.value.publishing - stream.gid,
                    publishedUris = if (uri == null) _state.value.publishedUris
                    else _state.value.publishedUris + (stream.gid to uri.toString()),
                )
                withContext(Dispatchers.IO) { fetcher.cleanup() }
                if (recorded.add(stream.gid)) {
                    history.add(
                        DownloadRecord(
                            id = stream.gid,
                            name = target.name,
                            url = stream.url,
                            dir = downloadDir.absolutePath,
                            totalBytes = target.length(),
                            doneBytes = target.length(),
                            outcome = DownloadRecord.Outcome.COMPLETE,
                            endedAt = System.currentTimeMillis(),
                            isTorrent = false,
                            // A file kept as .ts keeps the reason with it, or the row stops
                            // being able to explain itself the moment the app restarts.
                            note = stream.note,
                        ),
                    )
                    _state.value = _state.value.copy(history = history.records.value)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                stream.status = DownloadItem.Status.PAUSED
                emitHls()
                throw cancelled
            } catch (live: HlsFetcher.LiveStreamException) {
                stream.status = DownloadItem.Status.ERROR
                stream.error = live.reason
                stream.speedBps = 0L
                emitHls()
            } catch (drm: HlsDrmException) {
                stream.status = DownloadItem.Status.ERROR
                stream.error = drm.reason
                stream.speedBps = 0L
                emitHls()
            } catch (t: Throwable) {
                if (stream.cancelRequested) {
                    stream.status = DownloadItem.Status.PAUSED
                } else {
                    stream.status = DownloadItem.Status.ERROR
                    // The real reason, not a shrug: a refused token, a 404 piece and a dead
                    // connection are three different problems and he has to be able to tell.
                    stream.error = t.message?.takeIf { it.isNotBlank() }
                        ?: Strings.get(R.string.msg_stream_stopped)
                }
                stream.speedBps = 0L
                emitHls()
            }
        }
    }

    /** Ids he removed from history: never written back by a later poll. */
    private val forgotten = java.util.Collections.newSetFromMap(
        java.util.concurrent.ConcurrentHashMap<String, Boolean>(),
    )

    @Volatile
    private var lastHlsEmit = 0L

    private val platformCancelled = java.util.Collections.newSetFromMap(
        java.util.concurrent.ConcurrentHashMap<String, Boolean>(),
    )

    /**
     * aria2 refused a TLS handshake: try the same URL with the phone's own stack.
     *
     * The row said the certificate was not acceptable, and that was not true - the chain
     * verifies against the bundle the app ships. What fails is the handshake from aria2's own
     * TLS library on hosts that fingerprint clients. Chrome on the same phone opens the file,
     * so the app fetches it the way Chrome would, and only if that fails too does the row
     * report a reason.
     */
    private fun retryRefusedHandshakes(items: List<DownloadItem>) {
        for (item in items) {
            if (item.gid in triedPlatform) continue
            val url = urlByAriaGid[item.gid]
            if (!PlatformRetry.shouldRetry(
                    status = item.status,
                    isTorrent = item.isTorrent,
                    isHls = item.isHls,
                    isBlob = item.isBlob,
                    shown = item.error,
                    raw = item.errorRaw,
                    url = url,
                )
            ) {
                continue
            }
            if (url == null) continue
            triedPlatform.add(item.gid)
            startPlatformDownload(item, url)
        }
    }

    private fun startPlatformDownload(previous: DownloadItem, url: String, reuseGid: String? = null) {
        val gid = reuseGid ?: ("http-" + System.nanoTime())
        val name = previous.name.ifBlank { "file" }
        // The resume path needs the address again, and the row itself does not carry one.
        urlByGid[gid] = url
        fallbacks[gid] = previous.copy(
            gid = gid,
            status = DownloadItem.Status.ACTIVE,
            doneBytes = if (reuseGid != null) previous.doneBytes else 0L,
            speedBps = 0L,
            error = null,
            errorRaw = null,
        )
        emitFallbacks()
        scope.launch {
            val target = File(downloadDir, name)
            val headers = LinkedHashMap<String, String>()
            headers.putAll(Session.headersFor(url))
            Session.cookieHeaderFor(url)?.let { headers["Cookie"] = it }
            var lastEmit = 0L
            // The row shows a speed like every other row: bytes since the last sample, over
            // the time it took to arrive.
            var sampleBytes = 0L
            var sampleAt = System.currentTimeMillis()
            try {
                withContext(Dispatchers.IO) {
                    val live = settingsStore.settings.value
                    HttpFileDownload(
                        url = url,
                        target = target,
                        headers = headers,
                        maxRedirects = live.maxRedirects.coerceIn(0, 30),
                        connectTimeoutMs = live.connectTimeoutSeconds.coerceIn(5, 120) * 1000,
                        onProgress = { done, total ->
                            val now = System.currentTimeMillis()
                            val elapsed = now - sampleAt
                            val speed = if (elapsed >= 500L) {
                                ((done - sampleBytes) * 1000L / elapsed).coerceAtLeast(0L)
                            } else {
                                null
                            }
                            if (speed != null) {
                                sampleBytes = done
                                sampleAt = now
                            }
                            fallbacks[gid]?.let { row ->
                                fallbacks[gid] = row.copy(
                                    doneBytes = done,
                                    totalBytes = if (total > 0L) total else row.totalBytes,
                                    speedBps = speed ?: row.speedBps,
                                )
                            }
                            if (now - lastEmit > 400L) {
                                lastEmit = now
                                emitFallbacks()
                            }
                        },
                        isCancelled = { gid in platformCancelled },
                    ).run()
                }
                val finished = fallbacks[gid] ?: return@launch
                fallbacks[gid] = finished.copy(
                    status = DownloadItem.Status.COMPLETE,
                    doneBytes = target.length(),
                    totalBytes = target.length(),
                    speedBps = 0L,
                )
                emitFallbacks()
                val uri = withContext(Dispatchers.IO) { FileSaver.publish(context, target) }
                if (uri != null) {
                    _state.value = _state.value.copy(
                        publishedUris = _state.value.publishedUris + (gid to uri.toString()),
                    )
                }
                history.add(
                    DownloadRecord(
                        id = gid,
                        name = target.name,
                        url = url,
                        dir = downloadDir.absolutePath,
                        totalBytes = target.length(),
                        doneBytes = target.length(),
                        outcome = DownloadRecord.Outcome.COMPLETE,
                        endedAt = System.currentTimeMillis(),
                        isTorrent = false,
                    ),
                )
                _state.value = _state.value.copy(history = history.records.value)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failed: Throwable) {
                val refused = failed as? HttpFileDownload.Refused
                val raw = refused?.raw ?: failed.message
                fallbacks[gid]?.let { row ->
                    fallbacks[gid] = row.copy(
                        status = DownloadItem.Status.ERROR,
                        speedBps = 0L,
                        error = PlainError.forText(failed.message.orEmpty()),
                        errorRaw = raw,
                    )
                }
                emitFallbacks()
                // The row on screen dies with the process; the record keeps the address, the
                // transport and the raw answer, so it can be looked at tomorrow.
                history.add(
                    DownloadRecord(
                        id = gid,
                        name = name,
                        url = url,
                        dir = downloadDir.absolutePath,
                        totalBytes = fallbacks[gid]?.totalBytes ?: 0L,
                        doneBytes = fallbacks[gid]?.doneBytes ?: 0L,
                        outcome = DownloadRecord.Outcome.FAILED,
                        endedAt = System.currentTimeMillis(),
                        isTorrent = false,
                        reason = PlainError.forText(failed.message.orEmpty()),
                        rawError = raw,
                        httpStatus = statusIn(raw),
                    ),
                )
                _state.value = _state.value.copy(history = history.records.value)
            }
        }
    }

    private fun emitFallbacks() {
        val ids = fallbacks.keys
        val others = _state.value.items.filter { item -> item.gid !in ids }
        _state.value = _state.value.copy(items = others + fallbacks.values.toList())
    }

    private fun hlsItems(): List<DownloadItem> = hlsStreams.values.map { it.item() }

    private fun emitHls() {
        val others = _state.value.items.filter { !it.isHls }
        _state.value = _state.value.copy(items = others + hlsItems())
    }

    private fun blobItems(): List<DownloadItem> = blobs.values.map { it.item() }

    private fun emitBlobs() {
        val aria = _state.value.items.filter { !it.isBlob }
        _state.value = _state.value.copy(items = aria + blobItems())
    }

    /**
     * When the phone is back online, a download that gave up carries on by itself: the same
     * link into the same file, so aria2 continues from the byte it stopped at instead of
     * making a second copy.
     */
    fun resumeFailed() {
        val failed = _state.value.items.filter { it.status == DownloadItem.Status.ERROR && !it.isBlob && !it.isHls }
        if (failed.isEmpty()) return
        scope.launch {
            for (item in failed) {
                // One automatic retry per row per run. Without this every network event - and
                // mobile data hands out several - re-added the same dead row, and a row the
                // watch had just ended was resurrected on the next flap.
                if (!autoResumed.add(item.gid)) continue
                if (item.gid in stallEnded) continue
                val url = urlByGid[item.gid]?.takeIf { it.isNotBlank() } ?: continue
                runCatching { client?.remove(item.gid) }
                // Same folder, same name, no fresh name: the retry lands on the half-file.
                runCatching { add(url, item.dir, item.name, unique = false) }
            }
        }
    }

    private var netCallback: android.net.ConnectivityManager.NetworkCallback? = null

    private fun watchNetwork() {
        if (netCallback != null) return
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                resumeFailed()
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
        netCallback = callback
    }

    fun pause(gid: String) {
        if (blobs.containsKey(gid)) return
        // A row the platform stack is fetching has no aria2 job to pause: stop its loop.
        fallbacks[gid]?.let { row ->
            platformCancelled.add(gid)
            fallbacks[gid] = row.copy(status = DownloadItem.Status.PAUSED, speedBps = 0L)
            emitFallbacks()
            return
        }
        hlsStreams[gid]?.let { stream ->
            stream.cancelRequested = true
            stream.job?.cancel()
            stream.status = DownloadItem.Status.PAUSED
            emitHls()
            return
        }
        scope.launch { client?.let { runCatching { it.pause(gid) } } }
    }

    fun resume(gid: String) {
        if (blobs.containsKey(gid)) return
        fallbacks[gid]?.let { row ->
            if (row.status == DownloadItem.Status.PAUSED || row.status == DownloadItem.Status.ERROR) {
                // The bytes stay on disk: the platform stack continues with a Range request.
                platformCancelled.remove(gid)
                val url = urlByGid[gid]
                if (!url.isNullOrBlank()) {
                    startPlatformDownload(row, url, reuseGid = gid)
                }
            }
            return
        }
        hlsStreams[gid]?.let { stream ->
            if (stream.status == DownloadItem.Status.PAUSED || stream.status == DownloadItem.Status.ERROR) {
                launchHls(stream)
            }
            return
        }
        // A failed download cannot be unpaused: aria2 keeps it stopped for good, which is why
        // the button looked dead. Re-adding the same link into the same folder and the same
        // name is what continues it from the byte it stopped at - the partial file and its
        // .aria2 control file are still on disk, and the options ask aria2 to continue.
        val failed = _state.value.items.firstOrNull { it.gid == gid && it.status == DownloadItem.Status.ERROR }
        if (failed != null) {
            val url = urlByGid[gid].orEmpty()
            if (url.isNotBlank()) {
                scope.launch {
                    runCatching { client?.remove(gid) }
                    // The old row must not come back from aria2 beside the new one: that is how
                    // one link became three rows called app-release (1), (2), (3).
                    forgotten.add(gid)
                    recorded.remove(gid)
                    _state.value = _state.value.copy(items = _state.value.items.filterNot { it.gid == gid })
                    add(url, failed.dir, failed.name, unique = false)
                }
                return
            }
        }
        // A paused row that aria2 no longer knows about - the engine was restarted, or the row
        // came back from the disk - answers unpause with an error, and the row then sits there
        // for ever: the dead button. If aria2 will not take it back, the link goes in again into
        // the same file; if there is no link left, the row says so instead of waiting.
        scope.launch {
            val rpc = client
            val taken = rpc != null && runCatching { rpc.unpause(gid) }.isSuccess
            if (taken) return@launch
            val row = _state.value.items.firstOrNull { it.gid == gid } ?: return@launch
            val url = urlByGid[gid].orEmpty()
            if (RowCleanup.cannotResume(row, url)) {
                // Nothing to unpause and no link to fetch it again with: say so, rather than
                // leaving a resume button that does nothing at all.
                markFailed(gid, Strings.get(R.string.err_no_url_for_resume))
                return@launch
            }
            if (url.isNotBlank()) {
                recorded.remove(gid)
                forgotten.add(gid)
                _state.value = _state.value.copy(items = _state.value.items.filterNot { it.gid == gid })
                add(url, row.dir, row.name, unique = false)
            } else {
                markFailed(gid, Strings.get(R.string.err_no_url_for_resume))
            }
        }
    }

    fun remove(gid: String) {
        // A platform-stack row: stop its loop and drop it, the same way an aria2 row goes.
        if (fallbacks.containsKey(gid)) {
            platformCancelled.add(gid)
            fallbacks.remove(gid)
            emitFallbacks()
            return
        }
        // Deleting a row means it goes away. It used to be written into the history on the way
        // out, so the row he had just deleted came straight back in the other list - which reads
        // as a dead delete button. It is marked forgotten instead, so the poll cannot bring it
        // back either.
        if (_state.value.items.any { it.gid == gid }) {
            recorded.remove(gid)
            forgotten.add(gid)
            history.remove(gid)
            // Off the screen on the same frame, not on whatever the engine answers: a cancel that
            // waits for aria2 and then fails leaves a row with a button that does nothing.
            _state.value = _state.value.copy(
                items = _state.value.items.filterNot { it.gid == gid },
                history = history.records.value,
                notices = _state.value.notices - gid,
                publishing = _state.value.publishing - gid,
            )
            runCatching { persistActive(_state.value.items, force = true) }
        }
        hlsStreams.remove(gid)?.let { stream ->
            stream.cancelRequested = true
            stream.job?.cancel()
            stream.workDir.deleteRecursively()
            _state.value = _state.value.copy(
                publishing = _state.value.publishing - gid,
                notices = _state.value.notices - gid,
            )
            emitHls()
            return
        }
        blobs.remove(gid)?.let { blob ->
            blob.sink.cancel()
            _state.value = _state.value.copy(
                publishing = _state.value.publishing - gid,
                notices = _state.value.notices - gid,
            )
            emitBlobs()
            return
        }
        scope.launch {
            client?.let { rpc ->
                // aria2 keeps an ended download in its stopped list, where remove() answers
                // with an error and the row survives. An ended gid is cleared with
                // removeDownloadResult; an active one is stopped with remove.
                val ended = _state.value.items.firstOrNull { it.gid == gid }?.let {
                    it.status == DownloadItem.Status.COMPLETE ||
                        it.status == DownloadItem.Status.ERROR ||
                        it.status == DownloadItem.Status.REMOVED
                } ?: false
                runCatching { if (ended) rpc.removeResult(gid) else rpc.remove(gid) }
                runCatching { rpc.removeResult(gid) }
            }
            notices.remove(gid)
            hostByGid.remove(gid)
        }
    }

    /**
     * Starts a history row again on the transport that fetched it.
     *
     * A row the platform stack handled failed on a link aria2 could not open in the first
     * place; sending it back to aria2 would fail the same way a second time.
     */
    fun retryPlatform(record: DownloadRecord) {
        if (record.url.isBlank()) return
        val row = DownloadItem(
            gid = "http-" + System.nanoTime(),
            name = record.name,
            totalBytes = record.totalBytes,
            doneBytes = 0L,
            speedBps = 0L,
            status = DownloadItem.Status.ACTIVE,
            connections = 1,
            sources = 1,
            dir = record.dir,
            error = null,
            isTorrent = false,
            isSingleServer = false,
            seeders = 0,
        )
        startPlatformDownload(row, record.url)
    }

    /**
     * Deletes the bytes of a row that is on screen, then the row.
     *
     * Delete used to mean "hide the row", and the half-file stayed in the folder for ever with
     * nothing on screen pointing at it. This is the action that actually frees the space.
     */
    fun deleteFile(gid: String) {
        val row = _state.value.items.firstOrNull { it.gid == gid } ?: return
        deleteBytes(row.dir, row.name)
        remove(gid)
    }

    /** The same, for a row that is only in the history now. */
    fun deleteFileForRecord(record: DownloadRecord) {
        deleteBytes(record.dir, record.name)
        forget(record.id)
    }

    private fun deleteBytes(dir: String, name: String) {
        if (name.isBlank()) return
        runCatching { File(dir, name).delete() }
        // aria2's control file sits next to the half-file and is worth the same space.
        runCatching { File(dir, name + ".aria2").delete() }
    }

    /**
     * Clears every row in the history at once.
     *
     * The files stay on disk; this is the list, not the bytes. Each id is marked forgotten so
     * the running poll cannot write the same rows straight back.
     */
    fun clearHistory() {
        _state.value.history.forEach { forgotten.add(it.id) }
        history.clear()
        _state.value = _state.value.copy(history = emptyList())
    }

    /** Removes one row from the history only; the downloaded file stays where it is. */
    fun forget(id: String) {
        history.remove(id)
        recorded.remove(id)
        // aria2 still lists the finished gid, and the poll would write the row straight back.
        // A row he deleted stays deleted.
        forgotten.add(id)
        _state.value = _state.value.copy(history = history.records.value)
    }

    fun dismissNotice(gid: String) {
        notices.remove(gid)
        _state.value = _state.value.copy(notices = notices.toMap())
    }

    fun hasActiveWork(): Boolean = _state.value.items.any { it.isRunning }

    fun shutdown() {
        pollJob?.cancel()
        settingsJob?.cancel()
        outputJob?.cancel()
        hlsStreams.values.forEach { it.cancelRequested = true; it.job?.cancel() }
        runCatching { client?.pauseAll() }
        runCatching { process?.destroy() }
        network.stop()
        process = null
        client = null
        _state.value = EngineState()
    }

    private fun freePort(): Int = runCatching {
        ServerSocket(0).use { it.localPort }
    }.getOrDefault(6800)
}
