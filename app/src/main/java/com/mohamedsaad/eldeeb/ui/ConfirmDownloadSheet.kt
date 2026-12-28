package com.mohamedsaad.eldeeb.ui

import com.mohamedsaad.eldeeb.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * What the browser shows before a download starts, so nothing lands in the list by surprise.
 * The name, the size when the server actually gives one, and the folder. Strings.get(R.string.sheet_unknown) is a real
 * answer - a fake 0 or a made-up number would be worse than admitting it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmDownloadSheet(
    name: String,
    sizeBytes: Long,
    folder: String,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Text(
                text = Strings.get(R.string.sheet_confirm_title),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = Bidi.auto(name.ifBlank { Strings.get(R.string.sheet_file) }),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            InfoRow(Strings.get(R.string.sheet_size), if (sizeBytes > 0L) formatBytes(sizeBytes) else Strings.get(R.string.sheet_unknown))
            InfoRow(Strings.get(R.string.sheet_place), folder)
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) { Text(Strings.get(R.string.sheet_start), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text(Strings.get(R.string.sheet_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(70.dp),
        )
        Text(
            text = Bidi.auto(value),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
