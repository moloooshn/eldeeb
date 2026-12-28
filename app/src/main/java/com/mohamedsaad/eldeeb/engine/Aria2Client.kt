package com.mohamedsaad.eldeeb.engine

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class Aria2Exception(val code: Int, message: String) : Exception("aria2 $code: $message")

/**
 * Minimal JSON-RPC client for a local aria2c. Deliberately plain: java.net + org.json,
 * so the whole class runs unchanged in a JVM unit test.
 */
class Aria2Client(val port: Int, private val secret: String) {

    private var nextId = 1L

    @Synchronized
    fun call(method: String, vararg params: Any?): Any? {
        val arr = JSONArray()
        arr.put("token:$secret")
        for (p in params) arr.put(p)
        val payload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", "eldeeb-${nextId++}")
            .put("method", method)
            .put("params", arr)
            .toString()

        val conn = (URL("http://127.0.0.1:$port/jsonrpc").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 4000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val body = (if (status in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (body.isBlank()) throw Aria2Exception(-1, "empty response, HTTP $status")
            val json = JSONObject(body)
            if (json.has("error")) {
                val err = json.getJSONObject("error")
                throw Aria2Exception(err.optInt("code", -1), err.optString("message"))
            }
            return json.opt("result")
        } finally {
            conn.disconnect()
        }
    }

    fun version(): String = (call("aria2.getVersion") as JSONObject).optString("version")

    fun addUri(uris: List<String>, options: Map<String, String>): String {
        val uriArray = JSONArray()
        uris.forEach { uriArray.put(it) }
        val optionObject = JSONObject()
        options.forEach { (k, v) -> optionObject.put(k, v) }
        return call("aria2.addUri", uriArray, optionObject) as String
    }

    /** A .torrent file handed to the engine as base64, which is how aria2 takes one over RPC. */
    fun addTorrent(base64: String, options: Map<String, String>): String {
        val optionObject = JSONObject()
        options.forEach { (k, v) -> optionObject.put(k, v) }
        return call("aria2.addTorrent", base64, JSONArray(), optionObject) as String
    }

    /** Same as addUri, plus the HTTP headers a site handed yt-dlp for this exact file. */
    fun addUriWithHeaders(uris: List<String>, options: Map<String, String>, headers: List<String>): String {
        val uriArray = JSONArray()
        uris.forEach { uriArray.put(it) }
        val optionObject = JSONObject()
        options.forEach { (k, v) -> optionObject.put(k, v) }
        if (headers.isNotEmpty()) {
            val arr = JSONArray()
            headers.forEach { arr.put(it) }
            optionObject.put("header", arr)
        }
        return call("aria2.addUri", uriArray, optionObject) as String
    }

    fun tellStatus(gid: String, keys: List<String> = emptyList()): JSONObject =
        if (keys.isEmpty()) {
            call("aria2.tellStatus", gid) as JSONObject
        } else {
            call("aria2.tellStatus", gid, JSONArray(keys)) as JSONObject
        }

    fun tellActive(keys: List<String> = emptyList()): List<JSONObject> =
        objects(call("aria2.tellActive", JSONArray(keys)))

    fun tellWaiting(offset: Int, count: Int, keys: List<String> = emptyList()): List<JSONObject> =
        objects(call("aria2.tellWaiting", offset, count, JSONArray(keys)))

    fun tellStopped(offset: Int, count: Int, keys: List<String> = emptyList()): List<JSONObject> =
        objects(call("aria2.tellStopped", offset, count, JSONArray(keys)))

    fun globalStat(): JSONObject = call("aria2.getGlobalStat") as JSONObject

    fun globalOption(): JSONObject = call("aria2.getGlobalOption") as JSONObject

    fun getOption(gid: String): JSONObject = call("aria2.getOption", gid) as JSONObject

    fun pause(gid: String): String = call("aria2.pause", gid) as String
    fun unpause(gid: String): String = call("aria2.unpause", gid) as String
    fun remove(gid: String): String = call("aria2.remove", gid) as String

    /** Clears a finished or failed entry out of the stopped list. Returns "OK" when it worked. */
    fun removeResult(gid: String): String = call("aria2.removeDownloadResult", gid) as String
    fun pauseAll() { call("aria2.pauseAll") }
    fun unpauseAll() { call("aria2.unpauseAll") }

    fun changeOption(gid: String, options: Map<String, String>) {
        call("aria2.changeOption", gid, JSONObject(options))
    }

    fun changeGlobalOption(options: Map<String, String>) {
        call("aria2.changeGlobalOption", JSONObject(options))
    }

    private fun objects(result: Any?): List<JSONObject> {
        if (result !is JSONArray) return emptyList()
        val out = ArrayList<JSONObject>(result.length())
        for (i in 0 until result.length()) {
            result.optJSONObject(i)?.let { out.add(it) }
        }
        return out
    }
}
