package com.mohamedsaad.eldeeb.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mohamedsaad.eldeeb.DeebApp
import com.mohamedsaad.eldeeb.PlainError
import com.mohamedsaad.eldeeb.engine.EngineState
import com.mohamedsaad.eldeeb.media.DownloadName
import com.mohamedsaad.eldeeb.media.MediaChoice
import com.mohamedsaad.eldeeb.media.MediaResult
import com.mohamedsaad.eldeeb.service.DownloadService
import com.mohamedsaad.eldeeb.settings.SpeedSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DownloadsViewModel(app: Application) : AndroidViewModel(app) {

    private val wolf = app as DeebApp

    val engineState: StateFlow<EngineState> = wolf.engine.state
    val settings: StateFlow<SpeedSettings> = wolf.settingsStore.settings

    fun isBlockedHost(host: String): Boolean = wolf.adBlock.isBlocked(host)

    /** The whole request, not just its host: a listed host or an ad-shaped path. */
    fun isBlockedUrl(url: String): Boolean = wolf.adBlock.shouldBlockUrl(url)

    /**
     * The same question with what the page told us about the request: the page it came from,
     * and what kind of thing it is. A rule that says `$script` or `$third-party` needs both,
     * and without them it would either never fire or fire on the wrong request.
     */
    fun isBlockedRequest(url: String, pageUrl: String?, type: com.mohamedsaad.eldeeb.net.AdBlock.RequestType): Boolean =
        wolf.adBlock.shouldBlockUrl(url, pageUrl, type)

    fun allowHost(host: String) {
        if (host.isBlank()) return
        wolf.settingsStore.update { current ->
            current.copy(adBlockAllowedHosts = (current.adBlockAllowedHosts + host).distinct())
        }
    }

    fun setAdBlock(enabled: Boolean) {
        wolf.settingsStore.update { it.copy(adBlockEnabled = enabled) }
    }

    /** Asks yt-dlp what this page can give. Falls back to a plain download when it cannot tell. */
    fun resolveMedia(url: String, onResult: (Result<MediaResult>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { wolf.media.resolve(url) }
            onResult(result)
        }
    }

    /**
     * Starts whatever the picked row means: one file, or a post's whole gallery.
     *
     * The decision lives in [com.mohamedsaad.eldeeb.media.MediaStart], shared with the share
     * sheet, so the two paths cannot disagree about a photo post again.
     */
    fun startMedia(choice: MediaChoice, title: String? = null, onResult: (String?) -> Unit) {
        DownloadService.ensureStarted(getApplication())
        viewModelScope.launch {
            val outcome = com.mohamedsaad.eldeeb.media.MediaStart.start(
                context = getApplication(),
                engine = wolf.engine,
                choice = choice,
                title = title,
            )
            onResult(outcome.getOrElse { PlainError.forThrowable(it) })
        }
    }

    fun updateYtDlp(onResult: (String, Boolean) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { wolf.media.update() }
            val raw = result.getOrNull()
            if (raw == null) {
                onResult(com.mohamedsaad.eldeeb.media.UpdateText.forFailure(result.exceptionOrNull()), false)
            } else {
                onResult(
                    com.mohamedsaad.eldeeb.media.UpdateText.forResult(raw, ytDlpVersion()),
                    com.mohamedsaad.eldeeb.media.UpdateText.isCurrent(raw),
                )
            }
        }
    }

    fun ytDlpVersion(): String = wolf.media.label()

    // A file a page built in memory: no URL, so it goes straight into the engine as its own
    // download row instead of through aria2.
    fun startBlob(name: String, totalBytes: Long, chunkSize: Int): String {
        DownloadService.ensureStarted(getApplication())
        return wolf.engine.startBlob(name, totalBytes, chunkSize)
    }

    fun blobChunk(gid: String, index: Int, base64: String) {
        wolf.engine.blobChunk(gid, index, base64)
    }

    fun blobFinish(gid: String) = wolf.engine.blobFinish(gid)

    fun blobFail(gid: String, message: String) = wolf.engine.blobFail(gid, message)

    fun addTorrent(bytes: ByteArray, onResult: (String?) -> Unit) {
        DownloadService.ensureStarted(getApplication())
        viewModelScope.launch {
            val result = wolf.engine.addTorrentFile(bytes)
            onResult(result.exceptionOrNull()?.let { PlainError.forThrowable(it) })
        }
    }

    /**
     * [unique] is false only when a retry is meant to continue the file that is already
     * there. A fresh link always gets a free name, so the same file downloaded twice is two
     * files, not a 100% row with nothing behind it.
     */
    fun addLink(
        url: String,
        dir: String? = null,
        out: String? = null,
        unique: Boolean = true,
        onResult: (String?) -> Unit,
    ) {
        DownloadService.ensureStarted(getApplication())
        viewModelScope.launch {
            val result = wolf.engine.add(url, dir, out, unique = unique)
            if (result.isSuccess) {
                com.mohamedsaad.eldeeb.stats.Stats.downloadStarted(getApplication())
            }
            onResult(result.exceptionOrNull()?.let { PlainError.forThrowable(it) })
        }
    }

    fun updateSettings(next: SpeedSettings) = wolf.settingsStore.save(next)

    fun pause(gid: String) = wolf.engine.pause(gid)
    fun resume(gid: String) = wolf.engine.resume(gid)
    fun remove(gid: String) = wolf.engine.remove(gid)

    /** Drops one row from the history. The file on disk is untouched. */
    fun forget(id: String) = wolf.engine.forget(id)
    fun clearHistory() = wolf.engine.clearHistory()
    fun deleteFile(gid: String) = wolf.engine.deleteFile(gid)
    fun deleteFile(record: com.mohamedsaad.eldeeb.history.DownloadRecord) =
        wolf.engine.deleteFileForRecord(record)

    /**
     * Starts the same link again from its history row, into the same file it left behind, so
     * aria2 continues from the byte it stopped at instead of starting a second copy.
     */
    fun retry(record: com.mohamedsaad.eldeeb.history.DownloadRecord, onResult: (String?) -> Unit) {
        if (record.url.isBlank()) {
            onResult(null)
            return
        }
        // Same transport that tried it: a link the app's own engine fetched is not handed back
        // to aria2, which is the one that could not open it.
        if (record.id.startsWith("http-")) {
            wolf.engine.retryPlatform(record)
            onResult(null)
        } else {
            addLink(record.url, record.dir, record.name, unique = false, onResult = onResult)
        }
    }
    fun dismissNotice(gid: String) = wolf.engine.dismissNotice(gid)
    fun startEngine() = wolf.engine.startIfNeeded()
}
