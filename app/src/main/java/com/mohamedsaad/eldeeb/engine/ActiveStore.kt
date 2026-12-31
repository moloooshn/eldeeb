package com.mohamedsaad.eldeeb.engine

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** One download that has not finished, as it has to survive the process that started it. */
data class ActiveRow(
    val id: String,
    val url: String,
    val name: String,
    val dir: String,
    val kind: Kind,
    val doneBytes: Long,
    val totalBytes: Long,
    val headers: Map<String, String> = emptyMap(),
    val updatedAt: Long = 0L,
) {
    enum class Kind { ARIA2, HLS, BLOB }
}

/**
 * The downloads that are still running, written where a crash cannot take them.
 *
 * aria2 keeps its own session file, but the app's own work - a stream it assembles from
 * pieces, a file a page made in memory - lived only in memory. A crash therefore left a row
 * with thirty megabytes behind it in no list at all, and nothing on the phone pointed at the
 * bytes. This file is that list.
 *
 * Two properties matter and both are tested:
 *
 *  - the write is atomic. The bytes go to a temp file beside it, are flushed to the disk, and
 *    the temp file is renamed over the real one. A rename either happened or it did not, so a
 *    reader sees the old list or the new one, never half of either - which is what a plain
 *    writeText leaves behind when the process dies in the middle of it.
 *  - the read is tolerant. A file that was cut short still holds whole rows, so they are taken
 *    and the rest is dropped. Losing the whole list to one bad row is the failure this exists
 *    to stop.
 */
class ActiveStore(private val file: File) {

    fun load(): List<ActiveRow> {
        if (!file.exists()) return emptyList()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        if (text.isBlank()) return emptyList()
        return runCatching { parseArray(text) }.getOrElse { recover(text) }
    }

    fun save(rows: List<ActiveRow>) {
        val array = JSONArray()
        rows.forEach { array.put(json(it)) }
        val text = array.toString()
        val parent = file.parentFile
        parent?.mkdirs()
        val temp = File(parent, file.name + ".tmp")
        runCatching {
            FileOutputStream(temp).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
                // The rename below only orders the directory entry. Without this the phone can
                // come back from a power cut with the new name on an empty file.
                runCatching { out.fd.sync() }
            }
        }.onFailure { return }
        if (temp.renameTo(file)) return
        // Some file systems refuse to replace on rename: fall back to a plain write, which is
        // still better than no list at all.
        runCatching { file.writeText(text) }
        temp.delete()
    }

    private fun parseArray(text: String): List<ActiveRow> {
        val array = JSONArray(text)
        val out = ArrayList<ActiveRow>(array.length())
        for (index in 0 until array.length()) {
            row(array.optJSONObject(index))?.let { out += it }
        }
        return out
    }

    /** Whole objects out of a file that was cut short: every complete row, and nothing else. */
    private fun recover(text: String): List<ActiveRow> {
        val out = ArrayList<ActiveRow>()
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
                            ?.let { row(it) }
                            ?.let { out += it }
                        start = -1
                    }
                }
            }
        }
        return out
    }

    private fun row(json: JSONObject?): ActiveRow? {
        if (json == null) return null
        val id = json.optString("id")
        if (id.isBlank()) return null
        val kind = runCatching { ActiveRow.Kind.valueOf(json.optString("kind")) }
            .getOrDefault(ActiveRow.Kind.ARIA2)
        val headers = LinkedHashMap<String, String>()
        json.optJSONObject("headers")?.let { map ->
            map.keys().forEach { key -> headers[key] = map.optString(key) }
        }
        return ActiveRow(
            id = id,
            url = json.optString("url"),
            name = json.optString("name"),
            dir = json.optString("dir"),
            kind = kind,
            doneBytes = json.optLong("done"),
            totalBytes = json.optLong("total"),
            headers = headers,
            updatedAt = json.optLong("at"),
        )
    }

    private fun json(row: ActiveRow): JSONObject = JSONObject().apply {
        put("id", row.id)
        put("url", row.url)
        put("name", row.name)
        put("dir", row.dir)
        put("kind", row.kind.name)
        put("done", row.doneBytes)
        put("total", row.totalBytes)
        put("at", row.updatedAt)
        if (row.headers.isNotEmpty()) {
            put("headers", JSONObject().apply { row.headers.forEach { (k, v) -> put(k, v) } })
        }
    }
}
