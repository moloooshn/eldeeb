package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import android.content.Context
import java.io.File
import java.util.zip.ZipInputStream

/**
 * The extractor's own files on disk, and whether they are actually there.
 *
 * The library unpacks into noBackupFilesDir/youtubedl-android, which survives an app update and a
 * cache clear. What goes wrong is that it trusts a SharedPreferences flag instead of the disk: if
 * the python folder disappears while the flag still says it is current, init reports success,
 * marks itself initialized, and every extraction fails until the app's data is cleared. Its
 * version() reads a preference only a successful GitHub update writes, so a working bundled
 * extractor shows no version at all - which is why the settings row said «لسه» for a payload that
 * was in the APK the whole time.
 */
object Extractor {

    private const val MIN_BINARY_BYTES = 1024L

    data class State(
        val ready: Boolean,
        val version: String?,
        val python: Boolean,
        val binary: Boolean,
        val binaryBytes: Long,
        val repaired: Boolean,
        val problem: String?,
    ) {
        val label: String
            get() = when {
                ready -> version?.takeIf { it.isNotBlank() } ?: Strings.get(R.string.msg_extractor_ready)
                else -> "فشل" + (problem?.let { " — $it" } ?: "")
            }
    }

    fun dir(context: Context) = File(context.noBackupFilesDir, "youtubedl-android")

    fun pythonDir(context: Context) = File(dir(context), "packages/python")

    fun binary(context: Context) = File(dir(context), "yt-dlp/yt-dlp")

    fun repair(context: Context): Boolean {
        var repaired = false
        val python = pythonDir(context)
        if (!File(python, "usr").exists()) {
            repaired = runCatching {
                python.deleteRecursively()
                python.mkdirs()
                val payload = File(context.applicationInfo.nativeLibraryDir, "libpython.zip.so")
                check(payload.exists() && payload.length() > 0) { "libpython.zip.so missing" }
                unzip(payload, python)
                true
            }.getOrElse {
                Diagnose.note(context, "extractor-repair-python", it)
                python.deleteRecursively()
                false
            } || repaired
        }
        val binary = binary(context)
        if (!binary.exists() || binary.length() < MIN_BINARY_BYTES) {
            repaired = runCatching {
                binary.parentFile?.mkdirs()
                val id = context.resources.getIdentifier("ytdlp", "raw", context.packageName)
                check(id != 0) { "raw/ytdlp missing from the package" }
                context.resources.openRawResource(id).use { input ->
                    binary.outputStream().use { out -> input.copyTo(out) }
                }
                check(binary.length() >= MIN_BINARY_BYTES) { "payload copy is empty" }
                true
            }.getOrElse {
                Diagnose.note(context, "extractor-repair-binary", it)
                false
            } || repaired
        }
        return repaired
    }

    fun state(context: Context, version: String?, repaired: Boolean = false): State {
        val python = File(pythonDir(context), "usr").exists()
        val binary = binary(context)
        val binaryOk = binary.exists() && binary.length() >= MIN_BINARY_BYTES
        val problem = when {
            !python && !binaryOk -> Strings.get(R.string.err_extractor_files_missing)
            !python -> Strings.get(R.string.err_python_files_missing)
            !binaryOk -> Strings.get(R.string.err_extractor_file_missing)
            else -> null
        }
        return State(
            ready = python && binaryOk,
            version = version,
            python = python,
            binary = binaryOk,
            binaryBytes = if (binary.exists()) binary.length() else 0L,
            repaired = repaired,
            problem = problem,
        )
    }

    private fun unzip(zip: File, into: File) {
        val root = into.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { stream ->
            var entry = stream.nextEntry
            while (entry != null) {
                val target = File(into, entry.name)
                if (target.canonicalPath.startsWith(root)) {
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { out -> stream.copyTo(out) }
                    }
                }
                stream.closeEntry()
                entry = stream.nextEntry
            }
        }
    }
}
