package com.mohamedsaad.eldeeb.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.mohamedsaad.eldeeb.R
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.DeebApp
import com.mohamedsaad.eldeeb.PlainError
import com.mohamedsaad.eldeeb.media.Diagnose
import com.mohamedsaad.eldeeb.media.DownloadName
import com.mohamedsaad.eldeeb.media.MediaChoice
import com.mohamedsaad.eldeeb.media.MediaStart
import com.mohamedsaad.eldeeb.media.MediaResult
import com.mohamedsaad.eldeeb.media.Mp3Job
import com.mohamedsaad.eldeeb.media.ResolveError
import com.mohamedsaad.eldeeb.media.ResolveFailure
import com.mohamedsaad.eldeeb.notifications.Notify
import com.mohamedsaad.eldeeb.service.DownloadService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface OverlayState {
    data object Resolving : OverlayState
    data class Ready(val result: MediaResult) : OverlayState
    data class Failed(val message: String, val detail: String? = null) : OverlayState
    data class Converting(val percent: Int) : OverlayState

    /** A post's pictures are being saved one by one; [total] is 0 for a single file. */
    data class Starting(val done: Int, val total: Int) : OverlayState
}

/**
 * The whole share flow, on one sheet: it resolves while the sheet says it is resolving, then
 * either shows the rows, or says in Arabic why there are none. Nothing is ever offered that
 * cannot be delivered, and nothing here takes over the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareOverlay(url: String, onClose: () -> Unit, onAllowNotifications: () -> Unit = {}) {
    val context = LocalContext.current
    val app = context.applicationContext as DeebApp
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<OverlayState>(OverlayState.Resolving) }

    LaunchedEffect(url) {
        DownloadService.ensureStarted(context)
        app.engine.startIfNeeded()
        state = withContext(Dispatchers.IO) {
            app.media.resolve(url).fold(
                onSuccess = { OverlayState.Ready(it) },
                onFailure = { error ->
                    val failure = error as? ResolveFailure
                    OverlayState.Failed(
                        message = ResolveError.message(failure?.primary ?: error),
                        detail = failure?.detail ?: Diagnose.describe(error),
                    )
                },
            )
        }
    }

    var cancelled by remember { mutableStateOf(false) }
    var notificationsOn by remember { mutableStateOf(Notify.enabled(context)) }
    LaunchedEffect(state) {
        // The answer to the permission dialog arrives after it closes, so the flag is read
        // again whenever the sheet's state changes.
        notificationsOn = Notify.enabled(context)
    }

    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        when (val current = state) {
            OverlayState.Resolving -> ResolvingBlock(url)
            is OverlayState.Ready -> Column {
                if (!notificationsOn) {
                    NotificationsOff(onAllowNotifications)
                }
                MediaChoicesContent(
                result = current.result,
                onStart = { choice ->
                    if (choice.mp3) {
                        // The mp3 row is the same audio, re-encoded here: fetch, decode, encode.
                        state = OverlayState.Converting(0)
                        scope.launch {
                            val outcome = runCatching {
                                Mp3Job.run(
                                    context = context,
                                    url = choice.url,
                                    headers = choice.headers,
                                    name = DownloadName.forChoice(current.result.title, "mp3", audioOnly = true),
                                    onProgress = { p -> state = OverlayState.Converting(p.percent) },
                                    isCancelled = { cancelled },
                                )
                            }
                            outcome.fold(
                                onSuccess = { onClose() },
                                onFailure = { error ->
                                    if (error is Mp3Job.Cancelled) onClose()
                                    else state = OverlayState.Failed(mp3Failure(error))
                                },
                            )
                        }
                        return@MediaChoicesContent
                    }
                    scope.launch {
                        // The same decision the paste sheet makes: a row that carries a gallery
                        // is every picture in it, not its first one. Handing the engine the
                        // row's single url here is what saved one picture out of twenty.
                        state = OverlayState.Starting(0, choice.gallery.size.takeIf { it > 1 } ?: 0)
                        val started = MediaStart.start(
                            context = context,
                            engine = app.engine,
                            choice = choice,
                            title = current.result.title,
                        ) { done, total ->
                            // Pictures are saved on a worker thread; the sheet's state belongs
                            // to the main one.
                            scope.launch { state = OverlayState.Starting(done, total) }
                        }
                        started.fold(
                            // Back to his app; the download is watched in the notification.
                            onSuccess = { warning ->
                                if (warning == null) onClose()
                                else state = OverlayState.Failed(message = warning, detail = null)
                            },
                            onFailure = {
                                state = OverlayState.Failed(
                                    message = PlainError.forThrowable(it),
                                    detail = Diagnose.describe(it),
                                )
                            },
                        )
                    }
                },
                    onCancel = onClose,
                )
            }
            is OverlayState.Failed -> FailedBlock(current.message, current.detail, onClose)
            is OverlayState.Starting -> StartingBlock(current.done, current.total)
            is OverlayState.Converting -> ConvertingBlock(current.percent, onCancel = {
                cancelled = true
                onClose()
            })
        }
    }
}

/** The wait, on the sheet itself: it is the only place this flow has to show anything. */
@Composable
internal fun ConvertingBlock(percent: Int, onCancel: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Text(
            text = Strings.get(R.string.so_mp3_converting, Bidi.ltr(percent)),
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.LinearProgressIndicator(
            progress = { percent / 100f },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = Strings.get(R.string.so_mp3_note),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onCancel) { Text(Strings.get(R.string.set_cancel)) }
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * The wait while a post's pictures are saved. The count is the real one the downloader reports,
 * so a post of twenty says twenty and not "some".
 */
@Composable
internal fun StartingBlock(done: Int, total: Int) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Text(
            text = if (total > 1) {
                Strings.get(R.string.so_images_progress, Bidi.ltr(done), Bidi.ltr(total))
            } else {
                Strings.get(R.string.so_images_starting)
            },
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (total > 1) {
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.LinearProgressIndicator(
                progress = { (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** A conversion failure in Arabic, with the original still his to download. */
internal fun mp3Failure(error: Throwable): String {
    val text = (error.message ?: "").lowercase()
    return when {
        text.contains(Strings.get(R.string.media_area)) || text.contains("space") -> Strings.get(R.string.so_mp3_no_space)
        text.contains("http") -> Strings.get(R.string.so_mp3_no_audio)
        else -> Strings.get(R.string.so_mp3_failed)
    }
}

/**
 * Said on the sheet, before he picks, when the notification cannot be shown: otherwise the
 * download starts and disappears, and he has no way to know it is running.
 */
@Composable
internal fun NotificationsOff(onAllow: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = Strings.get(R.string.so_notif_off),
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.tertiary,
        )
        TextButton(onClick = onAllow) { Text(Strings.get(R.string.so_allow), fontSize = 13.sp) }
    }
}

@Composable
internal fun ResolvingBlock(url: String, spinner: Boolean = true) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // An indeterminate spinner never lets the renderer go idle, so the screenshot test
            // asks for the layout without it; on a phone it is always there.
            if (spinner) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = Strings.get(R.string.browser_fetching_formats),
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = Bidi.auto(url),
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
internal fun FailedBlock(
    message: String,
    detail: String?,
    onClose: () -> Unit,
    initialDetailOpen: Boolean = false,
) {
    var showDetail by remember { mutableStateOf(initialDetailOpen) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Text(
            text = Strings.get(R.string.so_failed_title),
            fontSize = 17.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!detail.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { showDetail = !showDetail }) {
                Text(if (showDetail) Strings.get(R.string.so_hide_details) else Strings.get(R.string.so_details), fontSize = 12.sp)
            }
            if (showDetail) {
                Text(
                    text = detail,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = TextStyle(
                        textDirection = TextDirection.Ltr,
                        textAlign = TextAlign.Start,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onClose) { Text(Strings.get(R.string.so_ok)) }
        Spacer(Modifier.height(16.dp))
    }
}
