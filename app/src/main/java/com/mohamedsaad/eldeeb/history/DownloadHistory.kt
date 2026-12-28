package com.mohamedsaad.eldeeb.history

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One download that is over, as it stays in the list after the engine forgets it. */
data class DownloadRecord(
    val id: String,
    val name: String,
    val url: String,
    val dir: String,
    val totalBytes: Long,
    val doneBytes: Long,
    val outcome: Outcome,
    /** When it ended, in milliseconds since the epoch. */
    val endedAt: Long,
    val isTorrent: Boolean = false,
    val reason: String? = null,
    /**
     * The failure exactly as the transport printed it: aria2's own message, or "HTTP 404" when
     * the app's own engine was refused. Kept for the details sheet, never shown on the row.
     */
    val rawError: String? = null,
    /** The status code when there was one. Null when the failure never got an answer. */
    val httpStatus: Int? = null,
) {
    enum class Outcome { COMPLETE, FAILED, CANCELED }
}

/**
 * Every download he has finished, failed or cancelled, kept on disk so the list does not empty
 * itself when the engine forgets a gid. aria2's own stopped list is capped and dies with the
 * process; this is the record that survives a restart.
 *
 * It is a plain JSON file in the app's files directory: a few hundred rows, written only when
 * a download ends, so there is nothing here worth a database.
 */
class DownloadHistory(private val context: Context) {

    private val file = File(context.filesDir, "download-history.json")
    private val _records = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val records: StateFlow<List<DownloadRecord>> = _records.asStateFlow()

    private val lock = Any()

    fun load() {
        synchronized(lock) {
            _records.value = runCatching { read() }.getOrDefault(emptyList())
        }
    }

    fun add(record: DownloadRecord) {
        synchronized(lock) {
            val current = _records.value.filterNot { it.id == record.id }
            val next = (listOf(record) + current).take(MAX_RECORDS)
            _records.value = next
            runCatching { write(next) }
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val next = _records.value.filterNot { it.id == id }
            _records.value = next
            runCatching { write(next) }
        }
    }

    fun clear() {
        synchronized(lock) {
            _records.value = emptyList()
            runCatching { file.delete() }
        }
    }

    private fun read(): List<DownloadRecord> {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        return (0 until array.length()).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            DownloadRecord(
                id = row.optString("id"),
                name = row.optString("name"),
                url = row.optString("url"),
                dir = row.optString("dir"),
                totalBytes = row.optLong("total"),
                doneBytes = row.optLong("done"),
                outcome = runCatching {
                    DownloadRecord.Outcome.valueOf(row.optString("outcome"))
                }.getOrDefault(DownloadRecord.Outcome.COMPLETE),
                endedAt = row.optLong("endedAt"),
                isTorrent = row.optBoolean("torrent"),
                reason = row.optString("reason").takeIf { it.isNotBlank() },
                rawError = row.optString("rawError").takeIf { it.isNotBlank() },
                httpStatus = row.optInt("httpStatus", 0).takeIf { it > 0 },
            )
        }
    }

    private fun write(records: List<DownloadRecord>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject().apply {
                    put("id", record.id)
                    put("name", record.name)
                    put("url", record.url)
                    put("dir", record.dir)
                    put("total", record.totalBytes)
                    put("done", record.doneBytes)
                    put("outcome", record.outcome.name)
                    put("endedAt", record.endedAt)
                    put("torrent", record.isTorrent)
                    put("reason", record.reason.orEmpty())
                    put("rawError", record.rawError.orEmpty())
                    put("httpStatus", record.httpStatus ?: 0)
                },
            )
        }
        file.writeText(array.toString())
    }

    companion object {
        /** Enough to scroll back through months of use without the file growing forever. */
        const val MAX_RECORDS = 500
    }
}
