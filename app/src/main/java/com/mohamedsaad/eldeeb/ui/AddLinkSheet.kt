package com.mohamedsaad.eldeeb.ui

import com.mohamedsaad.eldeeb.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions

/**
 * Adding a link is the one thing this app has to make effortless: a big field, a paste button
 * that does the work for you, and one clear button at the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddLinkSheet(
    link: String,
    busy: Boolean = false,
    error: String?,
    onLinkChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onStart: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val focus = remember { FocusRequester() }
    // A paste button that answers nothing reads as broken: with an empty clipboard it says so.
    var pasteEmpty by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(
                text = Strings.get(R.string.sheet_new_download),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = Strings.get(R.string.sheet_add_hint),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = link,
                onValueChange = {
                    pasteEmpty = false
                    onLinkChange(it)
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                singleLine = true,
                label = { Text(Strings.get(R.string.sheet_link)) },
                placeholder = { Text("https://…", style = TextStyle(textDirection = TextDirection.Ltr)) },
                trailingIcon = {
                    TextButton(onClick = {
                        val text = clipboard.getText()?.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            pasteEmpty = false
                            onLinkChange(text)
                        } else {
                            pasteEmpty = true
                        }
                    }) { Text(Strings.get(R.string.sheet_paste), fontSize = 13.sp) }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                isError = error != null,
                supportingText = {
                    val message = error ?: if (pasteEmpty) Strings.get(R.string.sheet_clipboard_empty) else null
                    if (message != null) Text(message, fontSize = 12.sp)
                },
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                enabled = link.isNotBlank() && !busy,
            ) {
                Text(
                    text = if (busy) Strings.get(R.string.sheet_finding_qualities) else Strings.get(R.string.sheet_start),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(Strings.get(R.string.sheet_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.height(16.dp))
        }
    }
}
