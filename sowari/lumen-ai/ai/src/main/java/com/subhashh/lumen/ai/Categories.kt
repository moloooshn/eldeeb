package com.subhashh.lumen.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

/** A folder as the Collections page shows it: how many photos, and one to use as the cover. */
data class CategoryCount(val id: String, val name: String, val count: Int, val coverId: Long)

/**
 * The automatic folders: every indexed photo is compared with a handful of category vectors
 * that came with the search model ([CategoryFile]) and the closest one wins, unless the runner-up
 * is nearly as close; then the photo waits in "not sure" instead of going to a wrong folder.
 *
 * Nothing here is trained and nothing is downloaded: the vectors are text, made by the same model
 * that indexed the photos, and the comparison is one dot product per category per photo, about
 * 0.01 ms, which is noise next to the 190 ms an image takes to encode.
 *
 * The result is a small file, rewritten when the index has moved, so the Collections page can
 * show counts without touching the vectors.
 */
@LumenAiEngine
object Categories {
    private const val Version = "v1"

    /**
     * How close the runner-up may come before a photo counts as unsure. Measured on 30 real
     * photos across 10 categories: at 0.016 the folders held 23 photos with no mistake among them
     * (95.8% of what it filed) and 6 ambiguous ones went to "not sure" instead.
     */
    const val Margin = 0.016f

    private fun categoriesFile(context: Context, model: AiModel) = File(model.dir(context), "categories.bin")
    private fun resultFile(context: Context, model: AiModel) = File(context.noBackupFilesDir, "search/categories-${model.id}.json")

    /**
     * The folders this model ships with; empty when its files aren't downloaded. The file travels
     * in the app's assets, not in the model download, so it costs the user nothing extra: it is
     * copied next to the model the first time it's asked for.
     */
    fun entries(context: Context, model: AiModel): List<CategoryFile.Entry> {
        val file = categoriesFile(context, model)
        if (!file.isFile) {
            val asset = "categories-${model.id}.bin"
            runCatching {
                file.parentFile?.mkdirs()
                context.assets.open(asset).use { input -> file.outputStream().use { input.copyTo(it) } }
            }
        }
        return CategoryFile.read(file).orEmpty()
    }

    private fun stamp(context: Context, model: AiModel): String {
        val file = categoriesFile(context, model)
        return Version + ";" + model.id + ";" + (if (file.isFile) file.length() else 0L)
    }

    /** Works them out again when the index has grown noticeably, or the categories changed. */
    fun refreshIfStale(context: Context, model: AiModel) {
        val store = EmbeddingStore.of(context, model)
        val indexed = store.count()
        if (indexed == 0) return
        val previous = runCatching { JSONObject(resultFile(context, model).readText()) }
            .getOrNull()
            ?.takeIf { it.optString("stamp") == stamp(context, model) }
            ?.optInt("indexed") ?: -1
        if (previous >= 0 && abs(indexed - previous) < maxOf(50, previous / 50)) return
        refresh(context, model, indexed)
    }

    private fun refresh(context: Context, model: AiModel, indexed: Int) {
        val entries = entries(context, model)
        if (entries.isEmpty()) return
        val all = EmbeddingStore.of(context, model).recent()
        val rows = all.size
        // Which item each row belongs to: a photo has one row, a video one per kept frame.
        val index = HashMap<Long, Int>()
        val itemIds = ArrayList<Long>()
        val itemOf = IntArray(rows) { i ->
            val id = all.mediaId(i)
            if (id == Embeddings.Dead) -1 else index.getOrPut(id) { itemIds.add(id); itemIds.size - 1 }
        }
        if (itemIds.isEmpty()) return
        val n = entries.size
        val best = Array(itemIds.size) { FloatArray(n) { Float.NEGATIVE_INFINITY } }
        val rowScores = FloatArray(rows)
        for (c in 0 until n) {
            val q = normalize(entries[c].vector)
            all.scores(q, rowScores, rows)
            for (i in 0 until rows) {
                val item = itemOf[i]
                if (item >= 0 && rowScores[i] > best[item][c]) best[item][c] = rowScores[i]
            }
        }
        val items = JSONArray()
        for (i in itemIds.indices) {
            var top = -1
            var topScore = Float.NEGATIVE_INFINITY
            var second = Float.NEGATIVE_INFINITY
            for (c in 0 until n) {
                val s = best[i][c]
                if (s > topScore) { second = topScore; topScore = s; top = c } else if (s > second) second = s
            }
            if (top < 0) continue
            items.put(JSONObject().put("id", itemIds[i]).put("c", top).put("m", (topScore - second).toDouble()))
        }
        val out = JSONObject()
            .put("stamp", stamp(context, model))
            .put("indexed", indexed)
            .put("margin", Margin.toDouble())
            .put("labels", JSONArray(entries.map { it.name }))
            .put("items", items)
        val file = resultFile(context, model)
        file.parentFile?.mkdirs()
        file.writeText(out.toString())
    }

    private fun read(context: Context): JSONObject? =
        runCatching { JSONObject(resultFile(context, ModelDownloads.installed(context) ?: return null).readText()) }.getOrNull()

    /** The folders that have something in them, fullest first, each with a photo for its cover. */
    fun counts(context: Context): List<CategoryCount> {
        val model = ModelDownloads.installed(context) ?: return emptyList()
        val json = read(context) ?: return emptyList()
        val labels = json.optJSONArray("labels") ?: return emptyList()
        val items = json.optJSONArray("items") ?: return emptyList()
        val names = List(labels.length()) { labels.optString(it) }
        val count = IntArray(names.size)
        val cover = LongArray(names.size) { -1 }
        val margin = json.optDouble("margin", Margin.toDouble()).toFloat()
        for (i in 0 until items.length()) {
            val row = items.optJSONObject(i) ?: continue
            val m = row.optDouble("m", 0.0).toFloat()
            val c = row.optInt("c", -1)
            if (c < 0 || c >= names.size) continue
            if (m < margin) continue // not sure: counted apart, not in a folder
            count[c]++
            if (cover[c] < 0) cover[c] = row.optLong("id")
        }
        return names.indices
            .filter { count[it] > 0 }
            .sortedByDescending { count[it] }
            .map { CategoryCount(entries(context, model).getOrNull(it)?.id ?: it.toString(), names[it], count[it], cover[it]) }
    }

    /** How many photos are waiting in "not sure". */
    fun unsureCount(context: Context): Int {
        val json = read(context) ?: return 0
        val items = json.optJSONArray("items") ?: return 0
        val margin = json.optDouble("margin", Margin.toDouble()).toFloat()
        var unsure = 0
        for (i in 0 until items.length()) {
            val row = items.optJSONObject(i) ?: continue
            if (row.optDouble("m", 0.0).toFloat() < margin) unsure++
        }
        return unsure
    }

    /** The photos in one folder, newest first; [id] is the category id, or "unsure". */
    fun mediaIn(context: Context, id: String): List<Long> {
        val model = ModelDownloads.installed(context) ?: return emptyList()
        val json = read(context) ?: return emptyList()
        val entries = entries(context, model)
        val items = json.optJSONArray("items") ?: return emptyList()
        val margin = json.optDouble("margin", Margin.toDouble()).toFloat()
        val wanted = entries.indexOfFirst { it.id == id }
        val ids = ArrayList<Long>()
        for (i in 0 until items.length()) {
            val row = items.optJSONObject(i) ?: continue
            val m = row.optDouble("m", 0.0).toFloat()
            val c = row.optInt("c", -1)
            val hit = if (id == "unsure") m < margin else c == wanted && m >= margin
            if (hit) ids.add(row.optLong("id"))
        }
        return ids.sortedDescending()
    }
}
