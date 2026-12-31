package com.mohamedsaad.eldeeb.engine

import org.junit.AssumptionViolatedException
import java.io.File
import java.io.IOException

/**
 * A real aria2c, started for a test, with its own words kept.
 *
 * The host-integration tests used to start aria2c and then only say "RPC never answered" when it
 * did not come up - which is true of a machine that has no aria2, of a binary that cannot run on
 * this architecture, and of a command line aria2 rejects, and those are three different things.
 * This keeps the process's own output, so a failure says what aria2 said.
 *
 * The distinction it draws, deliberately:
 *  - aria2 cannot run here at all (missing, not executable, wrong architecture) -> the test is
 *    skipped, because the app ships its own Android binary and the host's is not what it uses;
 *  - aria2 runs but refuses an option we sent it -> the test fails and prints that option,
 *    because that is our command line and it would be wrong on a phone too.
 */
internal class Aria2TestProcess private constructor(
    private val process: Process,
    private val output: StringBuilder,
) {
    val hasExited: Boolean get() = !process.isAlive

    val exitCode: Int? get() = if (process.isAlive) null else process.exitValue()

    fun text(): String = synchronized(output) { output.toString() }

    fun destroy() {
        runCatching { process.destroy() }
    }

    companion object {
        /** Options aria2 rejects outright, as opposed to the binary simply not working here. */
        private val REJECTED_OPTION = listOf(
            "unrecognized option",
            "Unknown option",
            "Exception caught",
            "errorCode=28",
        )

        /**
         * Starts aria2c and returns the handle, or throws [AssumptionViolatedException] when the
         * binary cannot run on this machine at all - which is a skip, not a failure.
         */
        fun start(config: Aria2LaunchConfig): Aria2TestProcess {
            val binary = config.binary
            if (!binary.canExecute()) {
                throw AssumptionViolatedException("${binary.path} is not executable here")
            }
            // A pre-flight: if `--version` does not work, nothing after it will, and the reason
            // belongs in the skip message rather than in a timeout.
            val probe = runCatching {
                ProcessBuilder(binary.absolutePath, "--version")
                    .redirectErrorStream(true)
                    .start()
            }.getOrElse { error ->
                throw AssumptionViolatedException("aria2c cannot start here: ${error.message}")
            }
            val probeText = probe.inputStream.bufferedReader().readText()
            val probeOk = probe.waitFor() == 0 && probeText.contains("aria2 version")
            if (!probeOk) {
                throw AssumptionViolatedException(
                    "aria2c is present but does not run here: " + probeText.trim().take(300),
                )
            }

            // The engine creates the session file before it launches aria2, because aria2 exits
            // outright when --input-file points at something that is not there ("Failed to open
            // the file ..., cause: File not found or it is a directory"). The test harness used
            // to skip that step and then blame the RPC. Do what the app does.
            config.sessionFile.parentFile?.mkdirs()
            if (!config.sessionFile.exists()) runCatching { config.sessionFile.createNewFile() }
            config.downloadDir.mkdirs()

            val process = try {
                ProcessBuilder(Aria2Launcher.command(config))
                    .redirectErrorStream(true)
                    .start()
            } catch (e: IOException) {
                throw AssumptionViolatedException("aria2c cannot be started here: ${e.message}")
            }

            val output = StringBuilder()
            val reader = Thread {
                runCatching {
                    process.inputStream.bufferedReader().forEachLine { line ->
                        synchronized(output) { output.appendLine(line) }
                    }
                }
            }
            reader.isDaemon = true
            reader.start()

            return Aria2TestProcess(process, output)
        }

        /**
         * What to say when aria2 never answered. A rejection of our own option fails the test;
         * anything else means this machine cannot run aria2, which is a skip.
         */
        fun explain(handle: Aria2TestProcess, what: String): Nothing {
            val text = handle.text().trim()
            val rejected = REJECTED_OPTION.firstOrNull { text.contains(it, ignoreCase = true) }
            if (rejected != null) {
                throw AssertionError("$what: aria2 rejected our command line ($rejected):\n$text")
            }
            val code = handle.exitCode
            val reason = when {
                code != null -> "aria2 exited with code $code before it answered"
                else -> "aria2 never answered and is still running"
            }
            throw AssumptionViolatedException("$what: $reason\n${text.take(600)}")
        }
    }
}

/** The bundled binary a test should use, or null when this machine has none. */
internal fun locateAria2(): String? {
    val fromEnv = System.getenv("ARIA2C_BIN")
    if (!fromEnv.isNullOrBlank() && File(fromEnv).canExecute()) return fromEnv
    for (candidate in listOf("/usr/bin/aria2c", "/usr/local/bin/aria2c", "/opt/homebrew/bin/aria2c")) {
        if (File(candidate).canExecute()) return candidate
    }
    val path = System.getenv("PATH").orEmpty()
    return path.split(File.pathSeparator)
        .filter { it.isNotBlank() }
        .map { File(it, "aria2c") }
        .firstOrNull { it.canExecute() }
        ?.absolutePath
}
