package com.mohamedsaad.eldeeb.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.engine.DownloadItem
import com.mohamedsaad.eldeeb.engine.EngineState
import com.mohamedsaad.eldeeb.history.DownloadRecord

/**
 * The downloads screen, in the three states it actually has: nothing yet, work in progress, and
 * something that failed. The header says whether the engine is alive and how fast it is going,
 * the three numbers say what the list amounts to, and the one big button adds a download.
 * Everything that is only interesting sometimes stays one tap away.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: EngineState,
    onAddClick: () -> Unit,
    /** Picks a .torrent from the phone and hands its bytes to the engine. */
    onPickTorrent: () -> Unit = onAddClick,
    listState: LazyListState,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRemove: (String) -> Unit,
    onOpen: (String) -> Unit,
    onShowDetails: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onHistoryOpen: (DownloadRecord) -> Unit = {},
    onHistoryRetry: (DownloadRecord) -> Unit = {},
    onHistoryForget: (DownloadRecord) -> Unit = {},
    onHistoryDeleteFile: (DownloadRecord) -> Unit = {},
    onClearAllHistory: () -> Unit = {},
    /** Free space on the volume the downloads land on, for the header strip. Null when unknown. */
    freeBytes: Long? = null,
    /** Tapping the counter opens الملفات, where the saved files are. */
    onOpenFiles: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var selecting by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var confirmDelete by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(Filter.All) }
    var detailsRecord by remember { mutableStateOf<DownloadRecord?>(null) }
    var detailsArmed by remember { mutableStateOf(false) }
    var clearHistoryArmed by remember { mutableStateOf(false) }

    fun exitSelection() {
        selecting = false
        selected.clear()
    }

    detailsRecord?.let { record ->
        AlertDialog(
            onDismissRequest = { detailsRecord = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(Strings.get(R.string.home_details_title)) },
            text = {
                Column {
                    Text(Bidi.auto(record.name), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        Strings.get(R.string.home_details_url) + ": " + record.url.ifBlank { "—" },
                        fontSize = 11.sp,
                        color = DeebMute,
                    )
                    Text(
                        Strings.get(R.string.home_details_transport) + ": " + transportOf(record),
                        fontSize = 11.sp,
                        color = DeebMute,
                    )
                    Text(
                        Strings.get(R.string.home_details_size) + ": " + formatBytes(record.totalBytes) +
                            " · " + formatBytes(record.doneBytes),
                        fontSize = 11.sp,
                        color = DeebMute,
                    )
                    // A finished file with something to say: "saved as TS, the sound is
                    // AC-3". Not an error, so not in red.
                    record.note?.takeIf { it.isNotBlank() }?.let { note ->
                        Text(
                            note,
                            fontSize = 11.sp,
                            color = DeebWarn,
                        )
                    }
                    record.reason?.takeIf { it.isNotBlank() }?.let { reason ->
                        Text(
                            Strings.get(R.string.home_details_reason) + ": " + reason,
                            fontSize = 11.sp,
                            color = DeebDanger,
                        )
                    }
                    // The answer as it arrived, and the status when there was one. Older rows
                    // were written before these were kept, and say so instead of showing blank.
                    Text(
                        Strings.get(R.string.home_details_raw) + ": " +
                            (record.rawError?.takeIf { it.isNotBlank() } ?: Strings.get(R.string.det_not_recorded)),
                        fontSize = 11.sp,
                        color = DeebMuted,
                    )
                    // Only when the server gave one. "Status code: not recorded" is a line
                    // about our bookkeeping, not about his download, and it is noise.
                    record.httpStatus?.let { code ->
                        Text(
                            Strings.get(R.string.home_details_status) + ": " + code,
                            fontSize = 11.sp,
                            color = DeebMuted,
                        )
                    }
                }
            },
            confirmButton = {
                Column {
                    // The row can go, or the bytes can go: they are two different things and he
                    // asked for both.
                    TextButton(
                        onClick = {
                            val record = record
                            if (detailsArmed) {
                                detailsArmed = false
                                detailsRecord = null
                                onHistoryDeleteFile(record)
                            } else {
                                detailsArmed = true
                            }
                        },
                    ) {
                        Text(
                            text = Strings.get(
                                if (detailsArmed) R.string.det_delete_file_confirm else R.string.det_delete_file,
                            ),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                        )
                    }
                    TextButton(onClick = { detailsArmed = false; detailsRecord = null }) {
                        Text(Strings.get(R.string.home_cancel))
                    }
                }
            },
        )
    }

    if (clearHistoryArmed) {
        AlertDialog(
            onDismissRequest = { clearHistoryArmed = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(Strings.get(R.string.home_clear_all_history)) },
            text = { Text(Strings.get(R.string.home_clear_all_history_q)) },
            confirmButton = {
                TextButton(onClick = {
                    clearHistoryArmed = false
                    onClearAllHistory()
                }) { Text(Strings.get(R.string.home_clear_all_history), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { clearHistoryArmed = false }) {
                    Text(Strings.get(R.string.home_cancel))
                }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(Strings.get(R.string.home_delete_title)) },
            text = { Text(Strings.get(R.string.home_delete_many, selected.size)) },
            confirmButton = {
                TextButton(onClick = {
                    val gids = selected.toList()
                    confirmDelete = false
                    gids.forEach(onRemove)
                    exitSelection()
                }) { Text(Strings.get(R.string.home_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(Strings.get(R.string.home_cancel)) }
            },
        )
    }

    // aria2 keeps an ended row in its stopped list while the same gid is also written into
    // history, so the list drew one film twice and every count was doubled. A row belongs to
    // exactly one of the two places: if it is still in the live list, history leaves it out.
    // These used to be rebuilt on every engine tick (up to 500 history rows each time).
    val liveGids = remember(state.items) { state.items.mapTo(HashSet()) { it.gid } }
    val ended = remember(state.history, liveGids) { state.history.filter { it.id !in liveGids } }
    val historyRows = remember(ended, filter) {
        ended.filter { record ->
            when (filter) {
                Filter.All -> true
                Filter.Done -> record.outcome == DownloadRecord.Outcome.COMPLETE
                // A row he removed himself is not a failure; it is simply not a download any more.
                Filter.Failed -> record.outcome != DownloadRecord.Outcome.COMPLETE &&
                    record.outcome != DownloadRecord.Outcome.CANCELED
                Filter.Running, Filter.Paused -> false
            }
        }
    }
    // Keyed by the hour too, so "today" moves on after midnight.
    val hour = System.currentTimeMillis() / 3_600_000L
    val grouped = remember(historyRows, hour) { historyRows.groupBy { dayLabel(it.endedAt) } }

    val shown = state.items.filter { filter.accepts(it) }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Header(
                state = state,
                onSettings = onOpenSettings,
                freeBytes = freeBytes,
                onOpenFiles = onOpenFiles,
            )

            if (selecting) {
                SelectionBar(
                    count = selected.size,
                    onPause = { selected.toList().forEach(onPause); exitSelection() },
                    onResume = { selected.toList().forEach(onResume); exitSelection() },
                    onDelete = { confirmDelete = true },
                    onCancel = { exitSelection() },
                )
            }

            state.engineError?.let { ErrorCard(it) }
            if (state.waitingForWifi) {
                InfoCard(Strings.get(R.string.home_wifi_note))
            }
            // The app died at some point and the reason is in the log, which only helps if he
            // sends it. One line on the screen is the whole ask.
            val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
            val lastCrash = remember { com.mohamedsaad.eldeeb.Crash.lastFatal(appContext) }
            if (lastCrash != null) {
                InfoCard(Strings.get(R.string.home_crash_banner))
            }

            if (state.items.isEmpty() && state.history.isEmpty() && state.engineError == null) {
                EmptyState(
                    onAddClick = onAddClick,
                    onPickTorrent = onPickTorrent,
                    // The number the engine will actually open, read from the settings.
                    turbo = remember { com.mohamedsaad.eldeeb.settings.SettingsStore(context).settings.value.connectionsPerFile },
                    freeBytes = freeBytes,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    CtaButton(text = Strings.get(R.string.home_new_download), onClick = onAddClick)
                    Spacer(Modifier.height(12.dp))
                    FilterRow(
                        selected = filter,
                        // The list under the chips holds finished rows from history too, so a
                        // chip counts those as well, or every count reads zero.
                        items = state.items + remember(ended) { ended.map { record ->
                            DownloadItem(
                                gid = record.id,
                                name = record.name,
                                totalBytes = record.totalBytes,
                                doneBytes = record.doneBytes,
                                speedBps = 0L,
                                // A row he cancelled is neither done nor failed; counting it as
                                // failed is what made the red chip outnumber the real failures.
                                status = when (record.outcome) {
                                    DownloadRecord.Outcome.COMPLETE -> DownloadItem.Status.COMPLETE
                                    DownloadRecord.Outcome.CANCELED -> DownloadItem.Status.REMOVED
                                    DownloadRecord.Outcome.FAILED -> DownloadItem.Status.ERROR
                                },
                                connections = 0,
                                sources = 0,
                                dir = record.dir,
                                error = null,
                                isTorrent = record.isTorrent,
                                isSingleServer = true,
                                seeders = 0,
                            )
                        } },
                        onSelect = { filter = it },
                    )
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                ) {
                    items(shown, key = { it.gid }) { item ->
                        Box(Modifier.animateItem()) {
                        DownloadCard(
                            item = item,
                            notice = state.notices[item.gid],
                            publishedUri = state.publishedUris[item.gid],
                            publishing = state.publishing.contains(item.gid),
                            rejected = state.contentRejects[item.gid],
                            selecting = selecting,
                            selected = selected.contains(item.gid),
                            onLongPress = {
                                selecting = true
                                if (!selected.contains(item.gid)) selected.add(item.gid)
                            },
                            onToggle = {
                                if (selected.contains(item.gid)) selected.remove(item.gid)
                                else selected.add(item.gid)
                            },
                            onPause = { onPause(item.gid) },
                            onResume = { onResume(item.gid) },
                            onRemove = { onRemove(item.gid) },
                            onOpen = { onOpen(item.gid) },
                            onDetails = { onShowDetails(item.gid) },
                        )
                        }
                    }

                    // Everything that is over, newest first, under today's work. The live list
                    // above empties itself when a download ends; this is the record that does
                    // not, and it is what he scrolls when he wants something he fetched before.
                    if (historyRows.isNotEmpty()) {
                        item(key = "history-header") {
                            HistoryHeader(
                                count = historyRows.size,
                                onClearAll = { clearHistoryArmed = true },
                            )
                        }
                        grouped.forEach { (day, rows) ->
                            item(key = "day-$day") { DayHeader(day) }
                            items(rows, key = { "h-" + it.id }) { record ->
                                Box(Modifier.animateItem()) {
                                HistoryRow(
                                    record = record,
                                    onOpen = { onHistoryOpen(record) },
                                    onRetry = { onHistoryRetry(record) },
                                    onForget = { onHistoryForget(record) },
                                    onDetails = { detailsArmed = false; detailsRecord = record },
                                )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * «السجل والنشط»: everything the app has saved, whether the engine still holds it or has let it
 * go. The counter used to read the history alone, which said 0 while the screen in front of it
 * said "تم التحميل 1" - the two numbers disagreeing on the same screen is worse than no number.
 */
private fun savedFileCount(state: EngineState): Int =
    state.history.count { it.outcome == DownloadRecord.Outcome.COMPLETE } +
        state.items.count { it.status == DownloadItem.Status.COMPLETE }

/** Which slice of the list is on screen. */
private enum class Filter(@androidx.annotation.StringRes val labelRes: Int) {
    All(R.string.home_all),
    Running(R.string.home_active),
    Paused(R.string.home_paused_tab),
    Done(R.string.home_done),
    Failed(R.string.home_failed_tab);

    /** Read at the moment it is drawn: an enum keeps its value, a language does not. */
    val label: String get() = Strings.get(labelRes)

    /**
     * The colour of this state, as he asked for it: running is green, failed is red, paused is
     * yellow, and finished is the app's own turquoise.
     */
    val tint: Color
        get() = when (this) {
            All -> DeebMuted
            Running -> DeebOk
            Paused -> DeebWarn
            Done -> DeebAccent
            Failed -> DeebDanger
        }

    fun accepts(item: DownloadItem): Boolean = when (this) {
        All -> true
        Running -> item.status == DownloadItem.Status.ACTIVE ||
            item.status == DownloadItem.Status.WAITING ||
            item.status == DownloadItem.Status.VERIFYING ||
            item.status == DownloadItem.Status.SEEDING
        Paused -> item.status == DownloadItem.Status.PAUSED
        Done -> item.status == DownloadItem.Status.COMPLETE
        Failed -> item.status == DownloadItem.Status.ERROR
    }
}

@Composable
private fun FilterRow(
    selected: Filter,
    items: List<DownloadItem>,
    onSelect: (Filter) -> Unit,
) {
    // Each chip takes the width its label needs, and the row scrolls if they do not all fit.
    // Equal weights forced "تم التحميل" to wrap inside its chip, which made that chip twice as
    // tall as the others - one uneven row that reads as sloppy.
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Filter.entries.forEach { f ->
            PillChip(
                label = f.label,
                selected = selected == f,
                // The colour belongs to the state, not to the selection: he reads the row of
                // chips to know what is in the list before he taps anything.
                accent = f.tint,
                tintAlways = true,
                count = items.count { f.accepts(it) },
                onClick = { onSelect(f) },
            )
        }
    }
}

@Composable
private fun Header(
    state: EngineState,
    onSettings: () -> Unit,
    freeBytes: Long? = null,
    onOpenFiles: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WolfLogo(size = 30.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Strings.get(R.string.app_name),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(Modifier.weight(1f))
            RoundIconButton(Glyph.More, Strings.get(R.string.home_more), onSettings)
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Text(
                text = statusLine(state),
                fontSize = 12.sp,
                color = DeebMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        when {
                            state.engineError != null -> DeebDanger
                            // Green when the engine is up and waiting for a link, as his design has it.
                            state.running -> Color(0xFF35D07F)
                            else -> DeebWarn
                        },
                    ),
            )
        }

        // The header strip from his design: free space on one side, and a counter that opens
        // the files screen on the other. Both are numbers the app already knows, so neither
        // can drift from the truth behind it.
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (freeBytes != null) {
                PillChip(
                    label = Strings.get(R.string.home_free_space, Bidi.ltr(formatBytes(freeBytes))),
                    selected = false,
                    onClick = onOpenFiles,
                    accent = DeebAccent,
                    glyph = Glyph.Folder,
                )
            }
            PillChip(
                label = Strings.get(R.string.home_files_counter, Bidi.ltr(savedFileCount(state))),
                selected = false,
                onClick = onOpenFiles,
                accent = DeebAccent,
                glyph = Glyph.Download,
            )
        }

        if (state.items.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            GroupCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatColumn(
                        value = formatSpeed(state.totalSpeed),
                        label = Strings.get(R.string.home_speed_now),
                        modifier = Modifier.weight(1f),
                        tint = DeebAccent,
                    )
                    VerticalRule()
                    StatColumn(
                        value = Bidi.ltr(state.items.count { it.isRunning }),
                        label = Strings.get(R.string.home_running),
                        modifier = Modifier.weight(1f),
                    )
                    VerticalRule()
                    StatColumn(
                        value = Bidi.ltr(state.items.count { it.status == DownloadItem.Status.COMPLETE }),
                        label = Strings.get(R.string.home_done),
                        modifier = Modifier.weight(1f),
                    )
                }
                SpeedGraph(
                    series = state.speedSeries,
                    modifier = Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 12.dp),
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

private fun statusLine(state: EngineState): String = when {
    state.engineError != null -> Strings.get(R.string.home_engine_stopped)
    !state.running -> Strings.get(R.string.home_engine_starting)
    state.unlimitedNow -> Strings.get(R.string.home_engine_wifi_max)
    state.peakSpeed > 0 -> Strings.get(R.string.home_engine_top_speed, formatSpeed(state.peakSpeed))
    else -> Strings.get(R.string.home_engine_ready)
}

@Composable
private fun VerticalRule() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(34.dp)
            .background(DeebTrack),
    )
}

@Composable
private fun RoundIconButton(glyph: Glyph, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(DeebSurface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        DeebIcon(glyph, DeebText, size = 19.dp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadCard(
    item: DownloadItem,
    notice: String?,
    publishedUri: String?,
    publishing: Boolean,
    rejected: String?,
    selecting: Boolean,
    selected: Boolean,
    onLongPress: () -> Unit,
    onToggle: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    onOpen: () -> Unit,
    onDetails: () -> Unit,
) {
    val failed = item.status == DownloadItem.Status.ERROR
    val accent = statusColor(item)
    val problem = rejected ?: item.error

    GroupCard(
        color = if (failed) DeebDangerSurface else if (selected) DeebSurfaceAlt else DeebSurface,
        // The identity's edge: a lit hairline instead of a flat one, red when it broke.
        borderColor = if (failed) DeebDanger.copy(alpha = 0.5f) else accent.copy(alpha = 0.28f),
        modifier = Modifier.combinedClickable(
            onClick = { if (selecting) onToggle() else onDetails() },
            onLongClick = onLongPress,
        ),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                if (selecting) {
                    Checkbox(checked = selected, onCheckedChange = { onToggle() })
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    text = percentLabel(item, publishing),
                    style = TabularNumbers,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
                Spacer(Modifier.weight(1f))
                Column(modifier = Modifier.weight(3f), horizontalAlignment = Alignment.End) {
                    Text(
                        text = Bidi.auto(shortName(item.name)),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        // One line, always. Wrapped at the width, a name broke in the middle of
                        // its extension - "alnada-3.3.12-play.a" over "pk" - which reads as two
                        // files. The middle goes first, because the end is what says what the
                        // file is.
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = sizeLine(item),
                        style = TabularNumbers,
                        fontSize = 12.sp,
                        color = DeebMuted,
                    )
                }
                Spacer(Modifier.width(10.dp))
                IconTile(
                    glyph = glyphFor(item),
                    tint = accent,
                    size = 40.dp,
                )
            }

            Spacer(Modifier.height(8.dp))
            val shownProgress = animateFloatAsState(item.progress, tween(600), label = "progress")
            LinearProgressIndicator(
                progress = { shownProgress.value },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = accent,
                trackColor = DeebTrack,
            )

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!item.isTorrent) {
                    Badge(Strings.get(R.string.home_private), DeebOk)
                } else {
                    Badge(Strings.get(R.string.home_torrent), DeebWait)
                }
                if (publishedUri != null) {
                    Badge(Strings.get(R.string.home_ready_in_downloads), DeebAccent)
                }
                if (item.isSingleServer) {
                    Badge(Strings.get(R.string.home_direct_from_site), DeebWarn)
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (failed) {
                    DeebIcon(Glyph.Alert, DeebDanger, size = 15.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = Bidi.auto(statusText(item, problem)),
                    fontSize = 12.sp,
                    // The state carries its colour on the row as well: green while bytes arrive,
                    // yellow when it is stopped, red when it broke, turquoise when it is done.
                    color = statusColor(item),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButtonSmall(Glyph.More, onDetails)
            }

            if (notice != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = Bidi.auto(notice),
                    fontSize = 12.sp,
                    color = DeebWarn,
                )
            }

            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (failed) {
                    Text(
                        text = lastTryText(item),
                        style = TabularNumbers,
                        fontSize = 11.sp,
                        color = DeebMuted,
                        modifier = Modifier.weight(1f),
                    )
                    SmallAction(Strings.get(R.string.home_details), DeebMuted, onDetails)
                    // A blob died with the page that made it: there is no link left to try, so
                    // the button is not drawn at all instead of sitting there doing nothing.
                    if (!item.isBlob) {
                        Spacer(Modifier.width(8.dp))
                        SmallAction(Strings.get(R.string.home_try_again), DeebDanger, onResume, filled = true)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                    when (item.status) {
                        DownloadItem.Status.COMPLETE -> SmallAction(Strings.get(R.string.home_open), DeebAccent, onOpen)
                        DownloadItem.Status.PAUSED -> SmallAction(Strings.get(R.string.home_resume), DeebAccent, onResume, filled = true)
                        else -> SmallAction(
                            label = if (item.isBlob) Strings.get(R.string.home_saving) else Strings.get(R.string.home_pause),
                            color = DeebAccent,
                            onClick = onPause,
                            filled = true,
                            enabled = !item.isBlob,
                        )
                    }
                }
            }
        }
    }
}

/**
 * One colour per state, the way he asked for it: running is green, failed is red, paused is
 * yellow, and finished is the app's own turquoise.
 */
private fun statusColor(item: DownloadItem): Color = when (item.status) {
    DownloadItem.Status.ERROR -> DeebDanger
    DownloadItem.Status.PAUSED -> DeebWarn
    DownloadItem.Status.COMPLETE -> DeebAccent
    DownloadItem.Status.ACTIVE,
    DownloadItem.Status.WAITING,
    DownloadItem.Status.VERIFYING,
    DownloadItem.Status.SEEDING,
    -> DeebOk
    DownloadItem.Status.REMOVED -> DeebMuted
}

/** A small state chip on a card: what kind of file it is and where it ended up. */
@Composable
private fun Badge(text: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text = text, fontSize = 10.5.sp, color = tint, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun IconButtonSmall(glyph: Glyph, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        DeebIcon(glyph, DeebMuted, size = 17.dp)
    }
}

/** The row action: an outline pill, or a filled one when it is the main thing to do. */
@Composable
private fun SmallAction(
    label: String,
    color: Color,
    onClick: () -> Unit,
    filled: Boolean = false,
    enabled: Boolean = true,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (filled) color.copy(alpha = 0.12f) else Color.Transparent)
            .then(
                if (filled) Modifier
                else Modifier.background(Color.Transparent),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) color else DeebMuted,
        )
    }
}

/** «السجل» with the number of rows under it. */
@Composable
private fun HistoryHeader(count: Int, onClearAll: () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = Strings.get(R.string.home_history),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(DeebSurfaceAlt)
                .padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            Text(
                text = Bidi.ltr(count),
                style = TabularNumbers,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = DeebMuted,
            )
        }
        Spacer(Modifier.weight(1f))
        // Clear the whole list in one action, with a question first: the files stay, the record
        // goes, and there was no way to do this at all before.
        SmallAction(Strings.get(R.string.home_clear_all_history), onClearAll, danger = true)
    }
}

@Composable
private fun DayHeader(day: String) {
    Text(
        text = day,
        fontSize = 11.sp,
        letterSpacing = 0.4.sp,
        color = DeebMuted,
        modifier = Modifier.padding(top = 8.dp, bottom = 0.dp),
    )
}

/** One finished download: what it was, how it ended, and the three things he can do with it. */
@Composable
private fun HistoryRow(
    record: DownloadRecord,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    onForget: () -> Unit,
    onDetails: () -> Unit,
) {
    val (tint, label) = when (record.outcome) {
        DownloadRecord.Outcome.COMPLETE -> DeebOk to Strings.get(R.string.home_complete)
        DownloadRecord.Outcome.FAILED -> DeebDanger to Strings.get(R.string.home_failed)
        DownloadRecord.Outcome.CANCELED -> DeebMute to Strings.get(R.string.home_cancelled)
    }
    GroupCard(color = DeebSurface.copy(alpha = 0.55f)) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeebIcon(
                    if (record.isTorrent) Glyph.Link else Glyph.Download,
                    tint,
                    size = 16.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Bidi.auto(record.name),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(text = label, fontSize = 11.sp, color = tint)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = buildString {
                    if (record.totalBytes > 0) append(formatBytes(record.totalBytes)) else append(formatBytes(record.doneBytes))
                    append(" · ")
                    append(clockLabel(record.endedAt))
                    record.reason?.let { if (it.isNotBlank()) append(" · ").append(it) }
                },
                fontSize = 11.sp,
                color = DeebMute,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (record.outcome == DownloadRecord.Outcome.COMPLETE) {
                    SmallAction(Strings.get(R.string.home_open), onOpen)
                }
                if (record.url.isNotBlank()) {
                    SmallAction(Strings.get(R.string.home_retry), onRetry)
                }
                // Without this, a failure is a sentence he cannot check: no URL, no transport,
                // no raw text. It costs him a round trip every time.
                SmallAction(Strings.get(R.string.home_details), onDetails)
                SmallAction(Strings.get(R.string.home_clear_history), onForget, danger = true)
            }
        }
    }
}

/** Which engine fetched this row, read from the id its transport gave it. */
private fun transportOf(record: DownloadRecord): String = when {
    record.id.startsWith("http-") -> Strings.get(R.string.home_transport_platform)
    record.id.startsWith("hls-") -> Strings.get(R.string.home_transport_hls)
    record.isTorrent -> Strings.get(R.string.home_transport_torrent)
    else -> Strings.get(R.string.home_transport_aria2)
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit, danger: Boolean = false) {
    Text(
        text = label,
        fontSize = 11.5.sp,
        color = if (danger) DeebDanger else MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** «اليوم», «أمس», or the date, for grouping the history. */
private fun dayLabel(endedAt: Long): String {
    val zone = java.util.TimeZone.getDefault()
    val now = java.util.Calendar.getInstance(zone)
    val then = java.util.Calendar.getInstance(zone).apply { timeInMillis = endedAt }
    val sameDay = now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) &&
        now.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR)
    if (sameDay) return Strings.get(R.string.home_today)
    now.add(java.util.Calendar.DAY_OF_YEAR, -1)
    val yesterday = now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) &&
        now.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR)
    if (yesterday) return Strings.get(R.string.home_yesterday)
    val format = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale("ar", "EG"))
    return latinDigits(format.format(java.util.Date(endedAt)))
}

private fun clockLabel(endedAt: Long): String =
    latinDigits(
        java.text.SimpleDateFormat("h:mm a", java.util.Locale("ar", "EG")).format(java.util.Date(endedAt)),
    )

/**
 * The rest of the app writes numbers in Latin digits inside Arabic text, so the history does
 * the same: a row that said «٨:٠٠ ص» beside «52.8 ميجا» reads like two different apps.
 */
private fun latinDigits(text: String): String = buildString {
    for (char in text) {
        append(
            when (char) {
                in '\u0660'..'\u0669' -> ('0' + (char - '\u0660'))
                in '\u06F0'..'\u06F9' -> ('0' + (char - '\u06F0'))
                else -> char
            },
        )
    }
}

@Composable
private fun EmptyState(
    onAddClick: () -> Unit,
    onPickTorrent: () -> Unit = onAddClick,
    /** How many connections each file gets, as the settings have it: never a number of our own. */
    turbo: Int = 16,
    freeBytes: Long? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FireMark(size = 210.dp)
        Spacer(Modifier.height(16.dp))
        TurboChip(
            text = Strings.get(R.string.home_turbo_chip, Bidi.ltr(turbo.toString())),
            modifier = Modifier.fillMaxWidth(),
        )
        if (freeBytes != null) {
            Spacer(Modifier.height(8.dp))
            TurboChip(
                // The number on its own, then the unit in Arabic: «349.40 جيجا» reads in order,
                // where the whole string the other way round came out as «جيجا 349.40».
                text = Strings.get(
                    R.string.home_space_chip,
                    Bidi.ltr(String.format(java.util.Locale.US, "%.2f", freeBytes / 1_000_000_000.0)),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(22.dp))
        Text(
            text = Strings.get(R.string.home_empty_title),
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = Strings.get(R.string.home_empty_body),
            fontSize = 13.sp,
            color = DeebMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 21.sp,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = Strings.get(R.string.home_empty_formats),
            fontSize = 11.sp,
            color = DeebMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(DeebSurface)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(Glyph.Link, Strings.get(R.string.home_paste_link), onAddClick, Modifier.weight(1f))
            // The torrent tile opens the phone file picker; the first tile is a pasted link.
            QuickTile(Glyph.Archive, Strings.get(R.string.home_torrent_file), onPickTorrent, Modifier.weight(1f))
            QuickTile(Glyph.Globe, Strings.get(R.string.home_from_browser), onAddClick, Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        LaunchButton(onClick = onAddClick)
        Spacer(Modifier.height(12.dp))
        Text(
            text = Strings.get(R.string.home_empty_teach),
            fontSize = 10.sp,
            color = DeebMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 15.sp,
        )
    }
}

/**
 * The app's mark inside a ring of fire: the same logo the launcher and the status bar use, at full
 * strength, with the ring, the speed lines and the glow drawn around it. No new artwork.
 */
@Composable
private fun FireMark(size: Dp) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val middle = center
            val half = this.size.minDimension / 2f
            // The glow behind it.
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(DeebAccent.copy(alpha = 0.42f), DeebWarn.copy(alpha = 0.16f), Color.Transparent),
                    center = middle,
                    radius = half,
                ),
                radius = half,
                center = middle,
            )
            // Three rings, brighter inwards, like the reference.
            listOf(0.98f to (3f to 0.85f), 0.88f to (2f to 0.55f), 0.80f to (1.2f to 0.35f)).forEach { (scale, style) ->
                val (width, alpha) = style
                drawCircle(
                    color = DeebAccent.copy(alpha = alpha),
                    radius = half * scale,
                    center = middle,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = width.dp.toPx()),
                )
            }
            // Speed lines: short dashes running out from the ring, longer on the sides.
            val lines = 48
            for (i in 0 until lines) {
                val angle = (Math.PI * 2 * i / lines).toFloat()
                val out = kotlin.math.cos(angle)
                val length = (0.04f + 0.05f * kotlin.math.abs(out)) * half
                val from = half * 1.01f
                val start = Offset(middle.x + kotlin.math.cos(angle) * from, middle.y + kotlin.math.sin(angle) * from)
                val end = Offset(
                    middle.x + kotlin.math.cos(angle) * (from + length),
                    middle.y + kotlin.math.sin(angle) * (from + length),
                )
                drawLine(
                    color = if (i % 2 == 0) DeebAccent.copy(alpha = 0.75f) else DeebWarn.copy(alpha = 0.55f),
                    start = start,
                    end = end,
                    strokeWidth = 1.6.dp.toPx(),
                )
            }
        }
        WolfLogo(size = size * 0.56f)
    }
}

/** One of the two counters above the mark: the engine's connections, and the room left on the phone. */
@Composable
private fun TurboChip(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(DeebSurface)
            .border(1.dp, DeebAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
    )
}

/** The launch button, in the fire the design asked for: red into orange, left to right. */
@Composable
private fun LaunchButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(DeebAccent, DeebWarn)))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = Strings.get(R.string.home_cta_launch),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

@Composable
private fun QuickTile(glyph: Glyph, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(DeebSurface)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        DeebIcon(glyph, DeebMuted, size = 20.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            color = DeebMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
internal fun ErrorCard(message: String) {
    GroupCard(
        color = DeebDangerSurface,
        borderColor = DeebDanger.copy(alpha = 0.45f),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            DeebIcon(Glyph.Alert, DeebDanger, size = 18.dp)
            Spacer(Modifier.width(10.dp))
            Text(text = Bidi.auto(message), fontSize = 12.sp, color = DeebDanger)
        }
    }
}

@Composable
internal fun InfoCard(message: String) {
    GroupCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            DeebIcon(Glyph.Wifi, DeebWarn, size = 18.dp)
            Spacer(Modifier.width(10.dp))
            Text(text = Bidi.auto(message), fontSize = 12.sp, color = DeebWarn)
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    GroupCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = Strings.get(R.string.home_selected, Bidi.ltr(count)), fontSize = 13.sp, color = DeebText)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onPause) { Text(Strings.get(R.string.home_stop), fontSize = 12.sp) }
            TextButton(onClick = onResume) { Text(Strings.get(R.string.home_resume), fontSize = 12.sp) }
            TextButton(onClick = onDelete) { Text(Strings.get(R.string.home_delete), fontSize = 12.sp, color = DeebDanger) }
            TextButton(onClick = onCancel) { Text(Strings.get(R.string.home_cancel), fontSize = 12.sp, color = DeebMuted) }
        }
    }
}

private fun percentLabel(item: DownloadItem, publishing: Boolean): String = when {
    publishing -> "…"
    item.status == DownloadItem.Status.COMPLETE -> Bidi.ltr("100%")
    // A server that sends no total leaves the percentage unknowable. Printing "0%" next to a
    // moving file is a lie; the row says the size is unknown and shows the bytes instead.
    item.totalBytes <= 0L -> Strings.get(R.string.home_size_unknown_short)
    else -> Bidi.ltr((item.progress * 100).toInt().toString() + "%")
}

/**
 * A file name on one line, with the middle taken out when it is too long to show whole.
 *
 * The end of a name is the part that says what the file is (".mp4", ".apk"), so the middle is
 * what goes. A wrapped name split at the width looked like two different files.
 *
 * Sixteen characters, not twenty: the rendered card holds about nineteen at 15sp in its name
 * column, and a shortened name that is still too long gets a second ellipsis from the Text, so
 * "alnada…3.12-play.apk" came out as "alnada…3.12-play…". Sixteen leaves the room for the one
 * ellipsis this function writes. The full name is still in the details sheet.
 */
internal fun shortName(name: String, max: Int = 16): String {
    if (name.length <= max) return name
    // The end gets the larger half: ".apk" and ".mp4" are what say a file is a file.
    val tail = 8
    val head = max - 1 - tail
    return name.take(head) + "…" + name.takeLast(tail)
}

private fun sizeLine(item: DownloadItem): String = when {
    item.status == DownloadItem.Status.COMPLETE -> formatBytes(item.totalBytes.coerceAtLeast(item.doneBytes))
    item.totalBytes <= 0L && item.doneBytes > 0L ->
        Strings.get(R.string.home_size_unknown_received, formatBytes(item.doneBytes))
    item.totalBytes <= 0L -> Strings.get(R.string.home_starting)
    else -> Strings.get(R.string.size_of_two, formatBytes(item.doneBytes), formatBytes(item.totalBytes))
}

private fun statusText(item: DownloadItem, problem: String?): String {
    if (problem != null) return Strings.get(R.string.home_failed_with, problem)
    // A finished download can still have something to say; it is not a failure and must not
    // be dressed as one.
    item.note?.let { return it }
    return when (item.status) {
        DownloadItem.Status.ACTIVE -> buildString {
            if (item.speedBps > 0) append(formatSpeed(item.speedBps))
            if (item.etaSeconds > 0) {
                if (isNotEmpty()) append(" · ")
                append(formatEta(item.etaSeconds))
            }
            if (isNotEmpty()) append(" · ")
            append(
                if (item.isTorrent) {
                    Strings.get(R.string.home_sources, Bidi.ltr(item.seeders))
                } else {
                    Strings.get(R.string.home_connections, Bidi.ltr(item.connections))
                },
            )
        }

        DownloadItem.Status.WAITING -> Strings.get(R.string.home_waiting_turn)
        DownloadItem.Status.VERIFYING -> Strings.get(R.string.home_verifying)
        DownloadItem.Status.SEEDING -> Strings.get(R.string.home_seeding)
        DownloadItem.Status.PAUSED -> Strings.get(R.string.home_paused)
        DownloadItem.Status.COMPLETE -> Strings.get(R.string.home_complete_ready)
        DownloadItem.Status.ERROR -> Strings.get(R.string.home_failed)
        DownloadItem.Status.REMOVED -> Strings.get(R.string.home_removed)
    }
}

private fun lastTryText(item: DownloadItem): String {
    if (item.doneBytes <= 0L) return Strings.get(R.string.home_not_started)
    return Strings.get(R.string.home_received, formatBytes(item.doneBytes))
}

private fun glyphFor(item: DownloadItem): Glyph {
    if (item.isTorrent) return Glyph.Archive
    val name = item.name.lowercase()
    return when {
        name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".webm") ||
            name.endsWith(".mov") || name.endsWith(".avi") -> Glyph.Video
        name.endsWith(".mp3") || name.endsWith(".m4a") || name.endsWith(".aac") ||
            name.endsWith(".opus") || name.endsWith(".wav") -> Glyph.Audio
        name.endsWith(".zip") || name.endsWith(".rar") || name.endsWith(".7z") ||
            name.endsWith(".tar") || name.endsWith(".gz") -> Glyph.Archive
        else -> Glyph.Doc
    }
}
