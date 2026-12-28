package com.mohamedsaad.eldeeb.stats

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * The anonymous counters: how many phones have the app, how many times it was opened, and how
 * many downloads it made.
 *
 * Nothing here is personal: one random id made on this phone, kept in the app's own storage,
 * and a count. No name, no number, no link. Every call is fire-and-forget on a background
 * thread - a dead network, a refused request or a server that is down changes nothing in the
 * app and is never shown to the person.
 */
object Stats {

    private const val APP = "eldeeb"
    private const val ENDPOINT = "https://app-stats-xi.vercel.app/api/ping"
    private const val PREFS = "eldeeb_stats"
    private const val KEY_DEVICE = "device_id"
    private const val KEY_OPENS = "opens"
    private const val KEY_DOWNLOADS = "downloads"

    private val inFlight = AtomicBoolean(false)

    /** Called once when the app is opened: one request, whatever the person does next. */
    fun appOpened(context: Context) {
        val version = versionName(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // 32 hex characters, no dashes: the service accepts letters, digits, "_" and "-",
        // between 8 and 64 of them, and rejects an empty id with 400.
        val device = prefs.getString(KEY_DEVICE, null) ?: UUID.randomUUID().toString().replace("-", "").also {
            prefs.edit().putString(KEY_DEVICE, it).apply()
        }
        val opens = prefs.getInt(KEY_OPENS, 0) + 1
        val downloads = prefs.getInt(KEY_DOWNLOADS, 0)
        prefs.edit().putInt(KEY_OPENS, opens).apply()
        send(device, version, opens, downloads)
    }

    /** The version the phone is running, as the store would show it. */
    internal fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    /** One more download started on this phone. The number goes out with the next open. */
    fun downloadStarted(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_DOWNLOADS, prefs.getInt(KEY_DOWNLOADS, 0) + 1).apply()
    }

    private fun send(device: String, version: String, opens: Int, downloads: Int) {
        if (!inFlight.compareAndSet(false, true)) return
        thread(name = "eldeeb-stats", isDaemon = true) {
            try {
                val body = body(device, version, opens, downloads)
                val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("User-Agent", "eldeeb-android")
                }
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                // 204 with an empty body is the success answer; anything else is simply
                // dropped, never retried in a loop and never shown.
                conn.responseCode
                conn.inputStream?.close()
                conn.disconnect()
            } catch (_: Throwable) {
                // Silent on purpose: numbers are never worth a message on his screen.
            } finally {
                inFlight.set(false)
            }
        }
    }

    /** The request body, in one place: the wire format is the one the stats service defines. */
    internal fun body(device: String, version: String, opens: Int, downloads: Int): String =
        buildString {
            append("{\"app\":\"").append(APP).append("\",")
            append("\"device\":\"").append(device).append("\",")
            append("\"version\":\"").append(version).append("\",")
            append("\"sessions\":").append(opens).append(",")
            append("\"downloads\":").append(downloads)
            append("}")
        }
}
