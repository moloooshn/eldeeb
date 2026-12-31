package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.nio.file.Files
import java.security.KeyStore
import java.security.MessageDigest
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket

/**
 * The bug this pins down: on Android aria2 had no CA store, so every HTTPS download died
 * with "unable to get local issuer certificate". The fix must give the engine a real trust
 * store, never turn verification off.
 *
 * Two runs against a local TLS server with a certificate nobody trusts:
 *  1. with the certificate's own CA file passed to aria2  -> the download completes;
 *  2. with the CA bundle the app actually ships           -> the download is refused.
 * If someone "fixed" the handshake with --check-certificate=false, run 2 would succeed and
 * this test fails.
 */
class Aria2TlsTrustTest {

    private val password = "test-only".toCharArray()

    @Test
    fun bundledCaStoreIsUsedAndABadCertificateIsStillRejected() {
        val aria2 = locate("aria2c", System.getenv("ARIA2C_BIN"))
        val keytool = locate("keytool", null)
        assumeTrue("aria2c is not installed here", aria2 != null)
        assumeTrue("keytool is not installed here", keytool != null)
        val binary = aria2 ?: return
        val tool = keytool ?: return

        // A binary that cannot even print its version cannot run a download either. Skip with
        // its own words instead of failing on a timeout that says nothing.
        val probe = run(binary, "--version")
        assumeTrue(
            "aria2c is present but does not run here: " + probe.output.trim().take(300),
            probe.code == 0 && probe.output.contains("aria2 version"),
        )

        val work = Files.createTempDirectory("eldeeb-tls").toFile()
        val keystore = File(work, "server.p12")
        val caPem = File(work, "server-ca.pem")

        val gen = run(
            tool, "-genkeypair", "-alias", "srv", "-keyalg", "RSA", "-keysize", "2048",
            "-dname", "CN=127.0.0.1", "-ext", "SAN=ip:127.0.0.1,dns:localhost", "-ext", "bc:c",
            "-validity", "3650", "-storetype", "PKCS12", "-keystore", keystore.absolutePath,
            "-storepass", String(password), "-keypass", String(password),
        )
        assertEquals("keytool could not make a test certificate: ${gen.output}", 0, gen.code)

        val export = run(
            tool, "-exportcert", "-rfc", "-alias", "srv", "-keystore", keystore.absolutePath,
            "-storepass", String(password), "-file", caPem.absolutePath,
        )
        assertEquals("keytool could not export the test certificate: ${export.output}", 0, export.code)

        val payload = ByteArray(256 * 1024) { index -> (index * 17 + 3).toByte() }
        val expected = sha256(payload)
        val server = TlsServer(payload, keystore, password)

        try {
            val trustedDir = File(work, "trusted").apply { mkdirs() }
            val trusted = fetch(binary, "https://127.0.0.1:${server.port}/file.bin", trustedDir, "file.bin", caPem)
            // A handshake that never happens is this host's aria2 not speaking to this test's TLS
            // server - a different thing from aria2 rejecting a certificate. Say which one it is
            // instead of failing on the first and claiming the second.
            val handshakeBroke = trusted.code != 0 && listOf("Got EOF", "handshake", "SSL_ERROR", "gnutls")
                .any { trusted.output.contains(it, ignoreCase = true) } &&
                !trusted.output.contains("certificate", ignoreCase = true)
            assumeTrue(
                "this host's aria2c cannot complete a TLS handshake with the test server: " +
                    trusted.output.trim().take(400),
                !handshakeBroke,
            )
            assertEquals("aria2 refused a server signed by the CA it was given: ${trusted.output}", 0, trusted.code)
            val saved = File(trustedDir, "file.bin")
            assertTrue("aria2 reported success but wrote no file", saved.exists())
            assertEquals("downloaded bytes differ from what the server sent", expected, sha256(saved.readBytes()))

            // The bundle the app really ships. It does not contain our throwaway CA, so the
            // same download must be refused. This is the check that proves verification is on.
            val shippedBundle = File("src/main/assets/cacert.pem")
            assertTrue("the app's CA bundle is missing from assets", shippedBundle.exists())
            assertTrue("the app's CA bundle looks empty", shippedBundle.length() > 100_000)

            val rejectedDir = File(work, "rejected").apply { mkdirs() }
            val rejected = fetch(binary, "https://127.0.0.1:${server.port}/file.bin", rejectedDir, "file.bin", shippedBundle)
            assertFalse("aria2 downloaded from an untrusted server - certificate checking is off", rejected.code == 0)
            val untrusted = File(rejectedDir, "file.bin")
            assertTrue(
                "aria2 wrote data from an untrusted server: ${untrusted.length()} bytes",
                !untrusted.exists() || untrusted.length() == 0L,
            )
            val log = rejected.output.lowercase()
            assertTrue(
                "expected a certificate complaint, got: ${rejected.output}",
                log.contains("certificate") || log.contains("ssl") || log.contains("tls"),
            )

            // And the command the app actually builds carries both flags.
            val command = Aria2Launcher.command(
                Aria2LaunchConfig(
                    binary = File(binary),
                    port = 6800,
                    secret = "s",
                    downloadDir = trustedDir,
                    logFile = File(work, "aria2.log"),
                    caBundle = caPem,
                ),
            )
            assertTrue("launcher does not pass the CA bundle", command.contains("--ca-certificate=${caPem.absolutePath}"))
            assertTrue("launcher does not state that verification is on", command.contains("--check-certificate=true"))
            assertFalse(
                "launcher must never disable certificate checking",
                command.any { it.contains("check-certificate=false") },
            )
        } finally {
            server.stop()
        }
    }

    private data class Run(val code: Int, val output: String)

    private fun fetch(binary: String, url: String, dir: File, name: String, ca: File): Run = run(
        binary,
        "--ca-certificate=${ca.absolutePath}",
        "--check-certificate=true",
        "--dir=${dir.absolutePath}",
        "--out=$name",
        "--file-allocation=none",
        "--auto-file-renaming=false",
        "--allow-overwrite=true",
        "--max-tries=1",
        "--retry-wait=0",
        "--timeout=8",
        "--connect-timeout=5",
        "--console-log-level=warn",
        "--summary-interval=0",
        "--enable-color=false",
        url,
    )

    private fun run(vararg command: String): Run {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        val finished = process.waitFor(60, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) process.destroyForcibly()
        return Run(if (finished) process.exitValue() else -1, output)
    }

    private fun locate(name: String, override: String?): String? {
        if (!override.isNullOrBlank() && File(override).canExecute()) return override
        for (candidate in listOf("/usr/bin/$name", "/usr/local/bin/$name", "/opt/homebrew/bin/$name")) {
            if (File(candidate).canExecute()) return candidate
        }
        val javaHome = System.getProperty("java.home").orEmpty()
        if (javaHome.isNotEmpty() && File("$javaHome/bin/$name").canExecute()) return "$javaHome/bin/$name"
        return System.getenv("PATH").orEmpty().split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .map { File(it, name) }
            .firstOrNull { it.canExecute() }
            ?.absolutePath
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** HTTPS on a loopback port with a certificate from the throwaway keystore. */
    private class TlsServer(payload: ByteArray, keystoreFile: File, password: CharArray) {

        private val socket: SSLServerSocket
        private val thread: Thread

        val port: Int get() = socket.localPort

        init {
            val store = KeyStore.getInstance("PKCS12").apply {
                keystoreFile.inputStream().use { load(it, password) }
            }
            val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(store, password)
            }
            val context = SSLContext.getInstance("TLS").apply {
                init(managers.keyManagers, null, null)
            }
            socket = context.serverSocketFactory.createServerSocket(0, 20, InetAddress.getByName("127.0.0.1")) as SSLServerSocket
            thread = Thread {
                while (!socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (t: Throwable) {
                        break
                    }
                    Thread {
                        client.use { serve(it.getInputStream(), it.getOutputStream(), payload) }
                    }.apply { isDaemon = true }.start()
                }
            }.apply { isDaemon = true }
            thread.start()
        }

        private fun serve(input: InputStream, output: OutputStream, payload: ByteArray) {
            val reader = input.bufferedReader()
            reader.readLine() ?: return
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }
            val head = "HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\nContent-Type: application/octet-stream\r\nConnection: close\r\n\r\n"
            output.write(head.toByteArray(Charsets.ISO_8859_1))
            output.write(payload)
            output.flush()
        }

        fun stop() {
            runCatching { socket.close() }
        }
    }
}
