package com.mohamedsaad.eldeeb.history

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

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
    /**
     * What the app had to say about a finished file: "saved as TS, the sound is AC-3".
     *
     * This lived only on the row in memory, so it was gone after a restart - the file was
     * still a .ts he could not play, with nothing left to explain why. It is part of the
     * record now, and the details of a finished download show it.
     */
    val note: String? = null,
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
class DownloadHistory(private val file: File) {

    /** Set when the file on disk could not be read at all: it is backed up before any write. */
    private var unreadable = false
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

    /**
     * The file is read row by row, and a row that cannot be read is skipped rather than taking
     * the whole list with it.
     *
     * The old version parsed the file as one array: a crash in the middle of a write left it
     * truncated, the parse threw, and load() answered with an empty list. The next download
     * then wrote that empty list back over the file, so one bad write lost every download he
     * had ever finished. A file that was cut short still holds whole rows, so they are taken.
     */
    private fun read(): List<DownloadRecord> {
        if (!file.exists()) return emptyList()
        val text = file.readText()
        if (text.isBlank()) return emptyList()
        val rows = runCatching { parse(text) }.getOrElse { recover(text) }
        if (rows.isEmpty()) unreadable = true
        return rows
    }

    private fun parse(text: String): List<DownloadRecord> {
        val array = JSONArray(text)
        return (0 until array.length()).mapNotNull { index -> record(array.optJSONObject(index)) }
    }

    /** Whole records out of a file that was cut short by a crash. */
    private fun recover(text: String): List<DownloadRecord> {
        val out = ArrayList<DownloadRecord>()
        var depth = 0
        var start = -1
        var inString = false
        var escaped = false
        for (index in text.indices) {
            val c = text[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) start = index
                    depth++
                }
                '}' -> {
                    if (depth > 0) depth--
                    if (depth == 0 && start >= 0) {
                        runCatching { JSONObject(text.substring(start, index + 1)) }
                            .getOrNull()
                            ?.let { record(it) }
                            ?.let { out += it }
                        start = -1
                    }
                }
            }
        }
        return out
    }

    private fun record(row: JSONObject?): DownloadRecord? {
        if (row == null) return null
        val id = row.optString("id")
        if (id.isBlank()) return null
        return runCatching {
            DownloadRecord(
                id = id,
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
                note = row.optString("note").takeIf { it.isNotBlank() },
            )
        }.getOrNull()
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
                    put("note", record.note.orEmpty())
                },
            )
        }
        // Written to a temp file and renamed over the real one: a crash in the middle of this
        // leaves the previous list intact instead of half a file that cannot be read.
        if (unreadable && file.exists()) {
            runCatching { file.copyTo(File(file.parentFile, file.name + ".broken"), overwrite = true) }
            unreadable = false
        }
        val temp = File(file.parentFile, file.name + ".tmp")
        runCatching {
            FileOutputStream(temp).use { out ->
                out.write(array.toString().toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
        }.onFailure { return }
        if (temp.renameTo(file)) return
        runCatching { file.writeText(array.toString()) }
        temp.delete()
    }

    companion object {
        /** Enough to scroll back through months of use without the file growing forever. */
        const val MAX_RECORDS = 500
    }
}
