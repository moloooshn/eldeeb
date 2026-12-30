package com.mohamedsaad.eldeeb.ui

import com.mohamedsaad.eldeeb.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.media.MediaChoice
import com.mohamedsaad.eldeeb.media.MediaResult

/**
 * The choose-audio-or-video sheet. Every row shows what it costs before anything starts, and
 * a row that cannot be produced without ffmpeg is shown, disabled, with the reason on it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaSheet(
    result: MediaResult,
    onDismiss: () -> Unit,
    onStart: (MediaChoice) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        MediaChoicesContent(result = result, onStart = onStart, onCancel = onDismiss)
    }
}

/**
 * The same rows, with no window of their own. The share overlay is already a sheet drawn over
 * the app he shared from, so it borrows this content instead of opening a second one.
 */
@Composable
internal fun MediaChoicesContent(
    result: MediaResult,
    onStart: (MediaChoice) -> Unit,
    onCancel: () -> Unit,
) {
    var selected by remember(result) { mutableStateOf(result.choices.firstOrNull { it.enabled }) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = Strings.get(R.string.sheet_what_download),
            fontSize = 18.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = Bidi.auto(result.title),
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (result.durationSeconds > 0) {
            Text(
                text = Strings.get(R.string.sheet_duration, formatDuration(result.durationSeconds)),
                style = TabularNumbers,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (result.note != null) {
            Text(
                text = result.note,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(10.dp))

        result.choices.forEach { choice ->
            val picked = selected?.formatId == choice.formatId && selected?.kind == choice.kind
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = choice.enabled) { selected = choice }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = picked,
                    onClick = { if (choice.enabled) selected = choice },
                    enabled = choice.enabled,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = Bidi.auto(choice.label),
                        fontSize = 15.sp,
                        color = if (choice.enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    // A measured size is stated; an estimate says so; a number the app does not
                    // have is not invented - the line simply does not appear.
                    val detail = buildString {
                        if (choice.sizeBytes > 0) {
                            append(
                                if (choice.sizeApprox) {
                                    Strings.get(R.string.sheet_about, formatBytes(choice.sizeBytes))
                                } else {
                                    formatBytes(choice.sizeBytes)
                                },
                            )
                        }
                        if (!choice.enabled && choice.reason != null) {
                            if (isNotEmpty()) append(" · ")
                            append(choice.reason)
                        }
                    }
                    if (detail.isNotEmpty()) {
                        Text(
                            text = detail,
                            style = TabularNumbers,
                            fontSize = 11.sp,
                            color = if (choice.enabled) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { selected?.let(onStart) },
                enabled = selected != null,
            ) { Text(Strings.get(R.string.sheet_start)) }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onCancel) { Text(Strings.get(R.string.sheet_cancel)) }
        }
        Spacer(Modifier.height(22.dp))
    }
}

private fun formatDuration(seconds: Int): String {
    val minutes = seconds / 60
    val rest = seconds % 60
    return when {
        minutes >= 60 -> Strings.get(R.string.sheet_dur_hour_min, Bidi.ltr(minutes / 60), Bidi.ltr(minutes % 60))
        minutes > 0 -> Strings.get(R.string.sheet_dur_min, Bidi.ltr("$minutes:" + rest.toString().padStart(2, '0')))
        else -> Strings.get(R.string.sheet_dur_sec, Bidi.ltr(rest))
    }
}
