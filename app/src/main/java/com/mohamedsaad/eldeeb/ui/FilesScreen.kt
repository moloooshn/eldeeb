package com.mohamedsaad.eldeeb.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.files.FileKind
import com.mohamedsaad.eldeeb.files.FileSummary
import com.mohamedsaad.eldeeb.files.StorageInfo
import com.mohamedsaad.eldeeb.files.filesNewestFirst
import com.mohamedsaad.eldeeb.files.summarizeFiles
import com.mohamedsaad.eldeeb.history.DownloadRecord
import java.text.DateFormat
import java.util.Date

/**
 * الملفات: what is on the phone, in the shape of Mo's design.
 *
 * Everything here comes from records the app already keeps and from the volume's own free-space
 * number. Nothing scans the device and nothing asks for a storage permission: a screen that
 * lists the files eldeeb downloaded is honest about what it knows, and it cannot miss a file it
 * was never told about.
 */
@Composable
fun FilesScreen(
    history: List<DownloadRecord>,
    storage: StorageInfo?,
    torrentsOnly: Boolean,
    onToggleTorrents: () -> Unit,
    onOpen: (DownloadRecord) -> Unit,
) {
    var details by remember { mutableStateOf<DownloadRecord?>(null) }
    val summary: FileSummary = remember(history) { summarizeFiles(history) }
    val files = remember(history, torrentsOnly) { filesNewestFirst(history, torrentsOnly) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Strings.get(R.string.files_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = Strings.get(R.string.files_count, Bidi.ltr(summary.totalCount)),
                    fontSize = 12.sp,
                    color = DeebMuted,
                )
            }
        }

        item { StorageCard(storage = storage, downloaded = summary.totalBytes) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KindCard(FileKind.VIDEO, summary, Modifier.weight(1f))
                KindCard(FileKind.AUDIO, summary, Modifier.weight(1f))
                KindCard(FileKind.ARCHIVE, summary, Modifier.weight(1f))
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillChip(
                    label = Strings.get(R.string.files_all),
                    selected = !torrentsOnly,
                    accent = DeebAccent,
                    count = summary.totalCount,
                    onClick = { if (torrentsOnly) onToggleTorrents() },
                )
                PillChip(
                    label = Strings.get(R.string.files_torrents),
                    selected = torrentsOnly,
                    accent = DeebWait,
                    count = summary.torrentCount,
                    onClick = { if (!torrentsOnly) onToggleTorrents() },
                )
            }
        }

        if (files.isEmpty()) {
            item {
                GroupCard {
                    Text(
                        text = Strings.get(
                            if (torrentsOnly) R.string.files_empty_torrents else R.string.files_empty,
                        ),
                        fontSize = 13.sp,
                        color = DeebMuted,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        items(files, key = { it.id }) { record ->
            FileRow(record = record, onOpen = { onOpen(record) }, onDetails = { details = record })
        }
    }

    val shown = details
    if (shown != null) {
        AlertDialog(
            onDismissRequest = { details = null },
            title = { Text(shown.name, fontSize = 15.sp) },
            text = {
                Text(
                    text = Strings.get(
                        R.string.files_details_body,
                        Bidi.ltr(formatBytes(if (shown.totalBytes > 0) shown.totalBytes else shown.doneBytes)),
                        Bidi.ltr(dateOf(shown.endedAt)),
                        shown.dir,
                    ),
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { details = null }) { Text(Strings.get(R.string.files_close)) }
            },
        )
    }
}

@Composable
private fun StorageCard(storage: StorageInfo?, downloaded: Long) {
    GroupCard {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeebIcon(Glyph.Folder, DeebAccent, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Strings.get(R.string.files_storage),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(10.dp))
            if (storage == null) {
                Text(Strings.get(R.string.files_storage_unknown), fontSize = 12.sp, color = DeebMuted)
                return@Column
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(DeebTrack),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(storage.usedFraction)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(DeebAccent),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = Strings.get(
                    R.string.files_storage_line,
                    Bidi.ltr(formatBytes(downloaded)),
                    Bidi.ltr(formatBytes(storage.freeBytes)),
                ),
                fontSize = 12.sp,
                color = DeebMuted,
            )
        }
    }
}

@Composable
private fun KindCard(kind: FileKind, summary: FileSummary, modifier: Modifier = Modifier) {
    val group = summary.of(kind)
    val glyph = when (kind) {
        FileKind.VIDEO -> Glyph.Video
        FileKind.AUDIO -> Glyph.Audio
        FileKind.ARCHIVE -> Glyph.Archive
        FileKind.OTHER -> Glyph.Folder
    }
    GroupCard(modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
            IconTile(glyph = glyph, tint = DeebAccent, size = 30.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                text = Strings.get(
                    when (kind) {
                        FileKind.VIDEO -> R.string.files_videos
                        FileKind.AUDIO -> R.string.files_audio
                        FileKind.ARCHIVE -> R.string.files_archives
                        FileKind.OTHER -> R.string.files_other
                    },
                ),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Two lines, not one: "2 ملف • 667 ميجا" in a third of the width ellipsised the
            // size to "667....", which reads as a broken number rather than a small one.
            Text(
                text = if (group.count == 0) Strings.get(R.string.files_none)
                else Strings.get(R.string.files_kind_count, Bidi.ltr(group.count)),
                fontSize = 11.sp,
                color = DeebMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (group.count > 0) {
                Text(
                    text = Bidi.ltr(formatBytes(group.bytes)),
                    fontSize = 11.sp,
                    color = DeebMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FileRow(record: DownloadRecord, onOpen: () -> Unit, onDetails: () -> Unit) {
    val glyph = when (com.mohamedsaad.eldeeb.files.kindOf(record.name)) {
        FileKind.VIDEO -> Glyph.Video
        FileKind.AUDIO -> Glyph.Audio
        FileKind.ARCHIVE -> Glyph.Archive
        FileKind.OTHER -> Glyph.Folder
    }
    GroupCard(modifier = Modifier.clickable(onClick = onOpen)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(glyph = glyph, tint = DeebAccent, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = Bidi.ltr(
                        formatBytes(if (record.totalBytes > 0) record.totalBytes else record.doneBytes),
                    ),
                    fontSize = 11.sp,
                    color = DeebMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(DeebSurface)
                    .clickable(onClick = onDetails),
                contentAlignment = Alignment.Center,
            ) { DeebIcon(Glyph.Info, DeebMuted, size = 16.dp) }
        }
    }
}

/** `30 ديسمبر 2026` - the phone's own date format, not a format the app invents. */
private fun dateOf(millis: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
