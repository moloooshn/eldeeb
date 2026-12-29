package com.mohamedsaad.eldeeb.ui

import com.mohamedsaad.eldeeb.R
import java.io.File
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.engine.DownloadItem

/**
 * Everything about one download that is too much for the row: the full name, where the file
 * is going, the numbers, and the actions. One tap on a row opens this instead of doing
 * something irreversible by accident.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadDetailsSheet(
    item: DownloadItem,
    publishedUri: String?,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    onExportLog: () -> Unit = {},
    url: String? = null,
    transport: String? = null,
    onDeleteFile: (() -> Unit)? = null,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        DownloadDetailsContent(
            item, publishedUri, onOpen, onPause, onResume, onRemove, onDismiss, onExportLog,
            url = url, transport = transport, onDeleteFile = onDeleteFile,
        )
    }
}

/** The sheet's body, also drawn on its own by the screenshot harness. */
@Composable
fun DownloadDetailsContent(
    item: DownloadItem,
    publishedUri: String?,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    onExportLog: () -> Unit = {},
    url: String? = null,
    transport: String? = null,
    onDeleteFile: (() -> Unit)? = null,
) {
    var armed by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Text(
                text = Bidi.auto(item.name),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))

            // The row's own numbers can be zero while the file sits on the phone: the engine
            // failed before it learned a total, and the row it left behind says 0 · 0. The file
            // is the fact, so the file is asked.
            val onDisk = remember(item.gid, item.name, item.doneBytes) {
                runCatching { File(item.dir, item.name).takeIf { it.exists() }?.length() }.getOrNull()
            }
            val shownDone = if (item.doneBytes > 0L) item.doneBytes else (onDisk ?: 0L)
            val shownTotal = if (item.totalBytes > 0L) item.totalBytes else shownDone
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (shownTotal > 0L) formatPercent(shownDone.toFloat() / shownTotal.toFloat()) else "—",
                    style = TabularNumbers,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = Strings.get(R.string.det_size_of, formatBytes(shownDone), formatBytes(shownTotal)),
                        style = TabularNumbers,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when (item.status) {
                            DownloadItem.Status.ACTIVE -> formatSpeed(item.speedBps) + " · " + formatEta(item.etaSeconds)
                            DownloadItem.Status.COMPLETE -> Strings.get(R.string.det_done)
                            DownloadItem.Status.PAUSED -> Strings.get(R.string.det_paused)
                            DownloadItem.Status.WAITING -> Strings.get(R.string.det_waiting)
                            DownloadItem.Status.ERROR -> Strings.get(R.string.det_failed)
                            DownloadItem.Status.VERIFYING -> Strings.get(R.string.det_verifying)
                            DownloadItem.Status.SEEDING -> Strings.get(R.string.det_seeding)
                            DownloadItem.Status.REMOVED -> Strings.get(R.string.det_removed)
                        },
                        style = TabularNumbers,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            DetailRow(Strings.get(R.string.det_place), item.dir)
            // What it actually asked for and what fetched it: without these two lines the
            // sentence above is all he has, and there is nothing to check.
            DetailRow(Strings.get(R.string.det_url), url?.takeIf { it.isNotBlank() } ?: Strings.get(R.string.det_not_recorded))
            // He asked to be able to take the address with him: a link he cannot copy is a link
            // he has to retype from a screenshot.
            if (!url.isNullOrBlank()) {
                val clipboard = LocalClipboardManager.current
                TextButton(
                    onClick = { clipboard.setText(AnnotatedString(url)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(Strings.get(R.string.home_copy_url), fontSize = 12.sp, color = DeebAccent)
                }
            }
            DetailRow(
                Strings.get(R.string.det_transport),
                transport ?: when {
                    item.isHls -> Strings.get(R.string.det_transport_hls)
                    item.isBlob -> Strings.get(R.string.det_transport_blob)
                    item.isTorrent -> Strings.get(R.string.det_transport_torrent)
                    item.gid.startsWith("http-") -> Strings.get(R.string.det_transport_platform)
                    else -> Strings.get(R.string.det_transport_aria2)
                },
            )
            if (item.status == DownloadItem.Status.ACTIVE) {
                DetailRow(
                    Strings.get(R.string.det_connections),
                    if (item.isTorrent) Strings.get(R.string.det_sources, Bidi.ltr(item.seeders)) else Strings.get(R.string.det_conn_count, Bidi.ltr(item.connections)),
                )
            }
            item.error?.let { DetailRow(Strings.get(R.string.det_error), it) }
            // aria2's own words, kept exactly as it printed them and pinned LTR: this is the
            // line that says which failure it really was, and the one worth a screenshot.
            if (!item.errorRaw.isNullOrBlank()) {
                Text(
                    text = Strings.get(R.string.det_technical),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = item.errorRaw.orEmpty(),
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
                }
            }

            if (onDeleteFile != null &&
                (item.status == DownloadItem.Status.ERROR || item.status == DownloadItem.Status.COMPLETE)
            ) {
                Spacer(Modifier.height(10.dp))
                // Two taps, because this one cannot be undone and the file is the whole point.
                TextButton(
                    onClick = { if (armed) onDeleteFile() else armed = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = Strings.get(
                            if (armed) R.string.det_delete_file_confirm else R.string.det_delete_file,
                        ),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (item.status == DownloadItem.Status.COMPLETE && publishedUri != null) {
                Button(onClick = onOpen, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    Text(Strings.get(R.string.det_open_file), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                when (item.status) {
                    DownloadItem.Status.ACTIVE, DownloadItem.Status.WAITING,
                    DownloadItem.Status.VERIFYING, DownloadItem.Status.SEEDING ->
                        OutlinedButton(
                            onClick = { onPause(); onDismiss() },
                            enabled = !item.isBlob,
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) {
                            Text(Strings.get(R.string.det_pause))
                        }
                    DownloadItem.Status.PAUSED, DownloadItem.Status.ERROR ->
                        OutlinedButton(onClick = { onResume(); onDismiss() }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text(Strings.get(R.string.det_resume))
                        }
                    else -> Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.width(10.dp))
                TextButton(
                    onClick = { onRemove(); onDismiss() },
                    modifier = Modifier.weight(1f).height(48.dp),
                ) { Text(Strings.get(R.string.det_delete), color = MaterialTheme.colorScheme.error) }
            }
            if (item.status == DownloadItem.Status.ERROR) {
                TextButton(
                    onClick = { onExportLog() },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) { Text(Strings.get(R.string.det_export_log), fontSize = 13.sp) }
            }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(86.dp),
        )
        Text(
            text = Bidi.auto(value),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
