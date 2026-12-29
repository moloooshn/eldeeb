package com.mohamedsaad.eldeeb

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Why the app died, written where he can send it.
 *
 * 0.18.11 installed a handler that saved the download list before the process went, and that
 * was the wrong half of the job: the list survived and the reason did not. A crash that leaves
 * no trace cannot be fixed - only guessed at - and every guess costs him a build and a few
 * megabytes of his data.
 *
 * So the trace goes into the engine's own log, `cacheDir/aria2.log`, which is the file the
 * settings screen already offers to send («إرسال السجل»). He does not need logcat, a cable, or
 * developer options: one tap sends the stack trace, the build number and the lines around it.
 *
 * Android also remembers how the previous runs ended, and that is read here too: a crash from
 * before this build - the one he reported - comes back with its own stack trace, so the cause
 * can be named instead of narrowed.
 */
object Crash {

    /** Past this the log is rotated: a phone with a full disk has worse problems than a log. */
    private const val MAX_LOG_BYTES = 512L * 1024L

    /** A trace longer than this is cut: the top frames are the ones that name the cause. */
    private const val MAX_TRACE_CHARS = 6_000

    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    /**
     * Hooks the process's last breath.
     *
     * [beforeDeath] runs first and must be quick: whatever it does has to finish before the
     * system takes the process away, which is why the download list is written there.
     */
    fun install(context: Context, beforeDeath: () -> Unit) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { beforeDeath() }
            runCatching { write(app, "thread " + thread.name, error, fatal = true) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** A failure that was caught: the app lived, but the reason still has to be on the record. */
    fun note(context: Context, where: String, error: Throwable) {
        runCatching { write(context.applicationContext, where, error, fatal = false) }
    }

    /** The same for a line that has no exception behind it. */
    fun line(context: Context, text: String) {
        runCatching {
            val app = context.applicationContext
            // Written clean: a file name or a link in a log line is his business, not ours.
            val entry = Redact.text(stamp.format(Date()) + " note " + text) + "\n"
            append(File(app.cacheDir, "aria2.log"), entry)
            append(File(app.filesDir, "crash-log.txt"), entry)
        }
    }

    private fun write(app: Context, where: String, error: Throwable, fatal: Boolean) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val entry = buildString {
            append(stamp.format(Date()))
            append(if (fatal) " FATAL " else " error ")
            append(where)
            append(": ")
            append(error.javaClass.name)
            append(": ")
            append(error.message.orEmpty())
            append('\n')
            append(trace.take(MAX_TRACE_CHARS))
            append('\n')
        }
        // The names and the links come out before the line is written, not when it is read: a
        // log that leaves the phone by any route is already clean.
        val clean = Redact.text(entry)
        append(File(app.cacheDir, "aria2.log"), clean)
        append(File(app.filesDir, "crash-log.txt"), clean)
    }

    private fun append(file: File, text: String) {
        if (file.length() > MAX_LOG_BYTES) file.delete()
        file.appendText(text)
    }

    /** The last fatal entry, one line, or null when there is nothing recorded. */
    fun lastFatal(context: Context): String? {
        val file = File(context.applicationContext.filesDir, "crash-log.txt")
        if (!file.exists()) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        val index = text.lastIndexOf(" FATAL ")
        if (index < 0) return null
        val start = text.lastIndexOf('\n', index).let { if (it < 0) 0 else it + 1 }
        val end = text.indexOf('\n', index).let { if (it < 0) text.length else it }
        return text.substring(start, end).trim()
    }

    /** Called once the log has been sent: the banner has done its job. */
    fun clear(context: Context) {
        runCatching { File(context.applicationContext.filesDir, "crash-log.txt").delete() }
    }

    /**
     * How the last runs ended, straight from Android.
     *
     * `getHistoricalProcessExitReasons` keeps the reason for each death - a Java crash, a native
     * crash, an ANR, the system reclaiming memory, the user swiping it away - and for a crash it
     * keeps the trace as well. Reading it at launch means the crashes that happened before this
     * build are on the record, not only the ones after it.
     */
    fun recordPreviousExits(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val manager = runCatching {
            context.getSystemService(ActivityManager::class.java)
        }.getOrNull() ?: return
        val exits = runCatching {
            manager.getHistoricalProcessExitReasons(context.packageName, 0, 8)
        }.getOrNull() ?: return
        if (exits.isEmpty()) return
        val app = context.applicationContext
        val log = File(app.cacheDir, "aria2.log")
        val head = "---- previous runs, as Android recorded them ----\n"
        append(log, head)
        append(File(app.filesDir, "crash-log.txt"), head)
        for (info in exits) {
            val reason = reasonName(info.reason)
            val line = Redact.text(
                stamp.format(Date(info.timestamp)) + " " + reason +
                    " importance=" + info.importance +
                    (info.description?.takeIf { it.isNotBlank() }?.let { " " + it } ?: ""),
            ) + "\n"
            append(log, line)
            append(File(app.filesDir, "crash-log.txt"), line)
            if (info.reason == ApplicationExitInfo.REASON_CRASH ||
                info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                info.reason == ApplicationExitInfo.REASON_ANR
            ) {
                val trace = runCatching {
                    info.traceInputStream?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (!trace.isNullOrBlank()) {
                    val cut = Redact.text(trace.take(MAX_TRACE_CHARS)) + "\n"
                    append(log, cut)
                    append(File(app.filesDir, "crash-log.txt"), cut)
                }
            }
        }
    }

    /** The numbers Android uses, spelled out so the log reads without a lookup. */
    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "exit-self"
        ApplicationExitInfo.REASON_SIGNALED -> "signaled"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low-memory"
        ApplicationExitInfo.REASON_CRASH -> "crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash-native"
        ApplicationExitInfo.REASON_ANR -> "anr"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "init-failure"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission-change"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive-resource-usage"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "user-requested"
        ApplicationExitInfo.REASON_USER_STOPPED -> "user-stopped"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependency-died"
        ApplicationExitInfo.REASON_OTHER -> "other"
        else -> "reason-" + reason
    }
}
