package com.subhashh.lumen.ai

import android.util.Half
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * The automatic folders a search model ships with (categories.bin), in the same container as
 * [VocabularyFile] ("LUMV"): magic, version, count, dimensions, then one row per entry with a
 * modified-UTF string and its fp16 vector. Here the string is not one word but the category's
 * fields, separated by tabs: id, the name shown in the app, then its phrasings joined by "|".
 *
 * The vector is the category's phrasings averaged and normalized, made by the text half of that
 * same model, so a category sits in the space the photos are indexed in. Several phrasings per
 * category, not one, is worth about 15 points of accuracy (0.767 to 0.933 on a 30-photo run).
 */
@LumenAiEngine
object CategoryFile {
    private const val Magic = 0x4C554D43 // "LUMC"
    private const val Version = 1

    /** One automatic folder: what it is called, and the vector photos are compared with. */
    class Entry(val id: String, val name: String, val prompts: List<String>, val vector: FloatArray)

    fun write(file: File, entries: List<Entry>) {
        file.parentFile?.mkdirs()
        val dim = entries.firstOrNull()?.vector?.size ?: 0
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(Magic)
            out.writeInt(Version)
            out.writeInt(entries.size)
            out.writeInt(dim)
            for (e in entries) {
                require(e.vector.size == dim) { "${e.id} has ${e.vector.size} values, the first has $dim" }
                out.writeUTF(e.id + "\t" + e.name + "\t" + e.prompts.joinToString("|"))
                for (x in e.vector) out.writeShort(Half.toHalf(x).toInt())
            }
        }
    }

    /** The categories, or null when the file isn't there, isn't one of these, or is damaged. */
    fun read(file: File): List<Entry>? = try {
        DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readInt() != Magic || input.readInt() != Version) return null
            val count = input.readInt()
            val dim = input.readInt()
            if (count !in 0..4096 || dim !in 1..8192) return null
            List(count) {
                val fields = input.readUTF().split('\t')
                val vector = FloatArray(dim) { Half.toFloat(input.readShort()) }
                Entry(
                    id = fields.getOrElse(0) { "" },
                    name = fields.getOrElse(1) { fields.getOrElse(0) { "" } },
                    prompts = fields.getOrElse(2) { "" }.split('|').filter { it.isNotBlank() },
                    vector = vector,
                )
            }
        }
    } catch (_: java.io.IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
