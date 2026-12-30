package com.mohamedsaad.eldeeb.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.hls.HlsInspect
import com.mohamedsaad.eldeeb.hls.StreamSummary
import com.mohamedsaad.eldeeb.hls.renditionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What this page is playing, as a list he ticks and then confirms once.
 *
 * Every row carries a size, a length and, when the page offers a master playlist, a quality -
 * because a name like `index-v1-a1.m3u8` says nothing about any of them. Adverts are kept out,
 * a clip that looks like a preview is labelled rather than hidden, and nothing starts until he
 * presses the one button at the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageMediaSheet(
    media: List<CaughtMedia>,
    headersFor: (String) -> Map<String, String>,
    onDismiss: () -> Unit,
    onPick: (List<MediaPick>) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        PageMediaContent(media = media, headersFor = headersFor, onPick = onPick)
    }
}

/** Answers the two questions a row asks: what a stream holds, and how big a plain file is. */
internal interface MediaSheetResolver {
    fun stream(row: MediaRow): List<SheetRow>?
    fun fileSize(row: MediaRow): Long
}

private class NetworkResolver(
    private val headersFor: (String) -> Map<String, String>,
    private val closed: () -> Boolean,
) : MediaSheetResolver {
    override fun stream(row: MediaRow): List<SheetRow>? =
        HlsInspect.inspect(row.url, headersFor, closed)?.let { streamRows(row, it) }

    override fun fileSize(row: MediaRow): Long = HlsInspect.headSize(row.url, headersFor(row.url))
}

@Composable
internal fun PageMediaContent(
    media: List<CaughtMedia>,
    headersFor: (String) -> Map<String, String>,
    onPick: (List<MediaPick>) -> Unit,
    resolver: MediaSheetResolver? = null,
) {
    val all = remember(media) { dedupeMedia(media) }
    val base = remember(media) {
        all.filterNot { looksLikeAd(it.url, it.title) }.sortedWith(
            compareBy<MediaRow> { it.isStream }.thenByDescending { it.sizeBytes },
        )
    }
    val hiddenAds = all.size - base.size
    var resolved by remember(base) { mutableStateOf<Map<String, List<SheetRow>>>(emptyMap()) }
    var closed by remember(base) { mutableStateOf(false) }
    var selected by remember(base) { mutableStateOf<Set<String>>(emptySet()) }
    // All / video / audio / images. A page that plays a film also carries its poster,
    // its thumbnails and its soundtrack; this keeps only one kind on screen.
    var family by remember(base) { mutableStateOf(MediaFamily.All) }
    DisposableEffect(base) { onDispose { closed = true } }

    LaunchedEffect(base) {
        val work = resolver ?: NetworkResolver(headersFor) { closed }
        for (row in base) {
            if (closed) break
            val done = withContext(Dispatchers.IO) {
                if (row.isStream) {
                    work.stream(row)
                } else if (row.sizeBytes <= 0L) {
                    listOf(measuredFileRow(row, work.fileSize(row)))
                } else {
                    null
                }
            }
            if (done != null && !closed) resolved = resolved + (row.url to done)
        }
    }

    // Two playlists can resolve to the same variant: draw it once, so one tap is one choice.
    val shown = uniqueRows(
        base.flatMap { row -> resolved[row.url] ?: listOf(pendingRow(row)) },
    ).map { row -> row.copy(reason = previewReason(row, shownOf(base, resolved))) }
    val repeats = base.sumOf { it.duplicates - 1 }
    val chosen = shown.filter { it.url in selected && it.enabled }
    val chosenBytes = chosen.sumOf { it.sizeBytes }
    val warned = chosen.any { it.reason != null }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = Strings.get(R.string.browser_media_title),
            fontSize = 18.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = Strings.get(R.string.browser_media_hint),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
        )
        if (repeats > 0) {
            Text(
                text = Strings.get(R.string.browser_media_dupes, Bidi.ltr(repeats)),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        if (hiddenAds > 0) {
            Text(
                text = Strings.get(R.string.browser_media_ads_hidden, Bidi.ltr(hiddenAds)),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MediaFamily.entries.forEach { kind ->
                PillChip(
                    label = kind.label,
                    selected = family == kind,
                    count = shown.count { kind.accepts(it.kind) },
                    onClick = { family = kind },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        val visible = shown.filter { family.accepts(it.kind) }
        visible.forEach { row ->
            SheetRowView(
                row = row,
                checked = row.url in selected,
                onToggle = {
                    selected = if (row.url in selected) selected - row.url else selected + row.url
                },
            )
        }
        if (visible.isEmpty()) {
            Text(
                text = Strings.get(R.string.media_family_empty),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        if (warned) {
            Text(
                text = Strings.get(R.string.browser_media_preview_warn),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Button(
            onClick = { onPick(chosen.map { MediaPick(it.url, it.durationSeconds, it.segmentCount) }) },
            enabled = chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (chosen.isEmpty()) {
                    Strings.get(R.string.browser_media_confirm_empty)
                } else {
                    Strings.get(
                        R.string.browser_media_confirm,
                        Bidi.ltr(chosen.size),
                        Bidi.ltr(formatBytes(chosenBytes)),
                    )
                },
            )
        }
        Spacer(Modifier.height(22.dp))
    }
}

/** The rows as they will be drawn, before the preview labels are worked out. */
private fun shownOf(base: List<MediaRow>, resolved: Map<String, List<SheetRow>>): List<SheetRow> =
    base.flatMap { row -> resolved[row.url] ?: listOf(pendingRow(row)) }

@Composable
private fun SheetRowView(row: SheetRow, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (checked) MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.surface,
            )
            .clickable(enabled = row.enabled, onClick = onToggle)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The row is the one click target: a checkbox with its own listener would fire twice.
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            enabled = row.enabled,
        )
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = Bidi.auto(row.title),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (row.enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = metaLine(row),
                style = TabularNumbers,
                fontSize = 11.sp,
                color = if (row.enabled) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.tertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.pending) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier.size(14.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** `M3U8 · بث مباشر · المدة 1:39:00 · 1080p · 5.2 ميجا/ث · حوالي 1.32 جيجا` — only what is true. */
private fun metaLine(row: SheetRow): String = buildString {
    append(Bidi.ltr(row.kind.uppercase()))
    if (row.isStream) append(Strings.get(R.string.browser_live_badge))
    if (row.durationSeconds > 0) {
        append(" · ").append(Strings.get(R.string.browser_media_len, durationText(row.durationSeconds)))
    }
    val quality = row.quality
    if (!quality.isNullOrBlank()) append(" · ").append(Bidi.ltr(quality))
    if (row.bitrateBps > 0L) {
        append(" · ").append(Bidi.ltr(megabits(row.bitrateBps))).append(" ")
        append(Strings.get(R.string.browser_media_mbps))
    }
    when {
        row.pending -> append(" · ").append(Strings.get(R.string.browser_media_calc))
        row.live -> append(" · ").append(Strings.get(R.string.browser_media_live))
        row.sizeBytes > 0L -> {
            val size = formatBytes(row.sizeBytes)
            append(" · ")
            append(
                if (row.estimated) Strings.get(R.string.browser_media_about, Bidi.ltr("~" + size))
                else Bidi.ltr(size),
            )
        }
        else -> append(" · ").append(Strings.get(R.string.sheet_size_unknown))
    }
    if (row.duplicates > 1) {
        append(" · ").append(Strings.get(R.string.browser_media_dup_mark, Bidi.ltr(row.duplicates)))
    }
    row.reason?.let { append(" · ").append(it) }
}

/** Under a minute with no end tag, a playlist is a live window rather than a film. */
private const val LIVE_MIN_SECONDS = 60

/** `1:42` / `1:02:03` for the length line. */
private fun durationText(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) {
        h.toString() + ":" + m.toString().padStart(2, '0') + ":" + s.toString().padStart(2, '0')
    } else {
        m.toString() + ":" + s.toString().padStart(2, '0')
    }
}

/** One row per rendition of a master playlist, and the file name kept for a single rendition. */
private fun streamRows(row: MediaRow, summary: StreamSummary): List<SheetRow> {
    val variants = summary.renditions
    val multi = variants.size > 1
    return variants.mapIndexed { index, rendition ->
        val quality = renditionLabel(rendition.resolution)
        val name = if (multi) {
            quality ?: Strings.get(R.string.browser_media_variant, Bidi.ltr(index + 1))
        } else {
            row.title
        }
        val live = !summary.ended
        // A list that never ends and holds less than a minute is a live window or a preview:
        // saving it would hand back a fragment, so the row says why instead of pretending.
        val blocked = live && summary.durationSeconds < LIVE_MIN_SECONDS
        SheetRow(
            url = rendition.url,
            title = name,
            kind = row.kind,
            isStream = true,
            poster = row.poster,
            sizeBytes = rendition.sizeBytes,
            estimated = rendition.estimated,
            quality = if (multi) quality else null,
            bitrateBps = rendition.bandwidth,
            live = live,
            duplicates = row.duplicates,
            pending = false,
            durationSeconds = summary.durationSeconds,
            resolution = rendition.resolution,
            segmentCount = summary.segmentCount,
            enabled = !blocked,
            reason = if (blocked) Strings.get(R.string.browser_media_live_blocked) else null,
        )
    }
}
