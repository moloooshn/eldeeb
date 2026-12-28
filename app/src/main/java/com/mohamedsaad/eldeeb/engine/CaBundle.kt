package com.mohamedsaad.eldeeb.engine

import android.content.Context
import java.io.File

/**
 * aria2 ships its own TLS stack and looks for a CA store at a desktop path
 * (/etc/ssl/certs/ca-certificates.crt and friends) that does not exist on Android. That is
 * why every HTTPS download failed with "unable to get local issuer certificate": the engine
 * had nothing to verify the server against.
 *
 * The fix is to give it something real to verify against, not to stop verifying. A current
 * Mozilla CA bundle is packaged in assets; on start we copy it into the app's own files
 * directory (readable by the engine process) and pass its path to aria2 as --ca-certificate.
 * Verification stays on.
 */
object CaBundle {

    const val ASSET_NAME = "cacert.pem"

    /** Refuses anything that is obviously not a full bundle, so a bad build fails loudly. */
    private const val MIN_BYTES = 100_000

    /** Why the last attempt failed, for the row that has to explain it. */
    @Volatile
    var lastProblem: String? = null
        private set

    fun ensure(context: Context): File? {
        lastProblem = null
        val target = File(context.filesDir, ASSET_NAME)
        // Candidates in order of preference: everything, then what the phone trusts, then what
        // shipped in the APK. The first one that actually parses as certificates is the one the
        // engine gets. A bundle that cannot be parsed is not handed over at all, because aria2
        // answers that with "Failed to load trusted CA certificates" and refuses every HTTPS
        // connection afterwards.
        val bundled = runCatching {
            context.assets.open(ASSET_NAME).use { it.readBytes() }
        }.getOrElse { error ->
            lastProblem = "asset read failed: " + (error.message ?: "?")
            ByteArray(0)
        }
        val candidates = listOf(
            join(bundled, platformRoots()),
            platformRoots(),
            bundled,
        )
        for (candidate in candidates) {
            if (candidate.isEmpty()) continue
            if (countCertificates(candidate) == 0) continue
            runCatching {
                val temp = File(target.parentFile, "$ASSET_NAME.tmp")
                temp.writeBytes(candidate)
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    target.writeBytes(candidate)
                    temp.delete()
                }
                target.setReadable(true, true)
            }.onFailure { lastProblem = "write failed: " + (it.message ?: "?") }
            if (target.exists() && countCertificates(target.readBytes()) > 0) return target
        }
        lastProblem = lastProblem ?: "no usable CA bundle"
        return null
    }

    /**
     * Two bundles joined so the last certificate of one cannot run into the first of the next:
     * a missing newline there is enough to make the whole file unparseable.
     */
    private fun join(first: ByteArray, second: ByteArray): ByteArray {
        if (first.isEmpty()) return second
        if (second.isEmpty()) return first
        val out = java.io.ByteArrayOutputStream()
        out.write(first)
        if (first.last() != '\n'.code.toByte()) out.write('\n'.code)
        out.write(second)
        return out.toByteArray()
    }

    /** How many certificates actually parse out of these bytes. Zero means unusable. */
    fun countCertificates(bytes: ByteArray): Int = runCatching {
        val factory = java.security.cert.CertificateFactory.getInstance("X.509")
        val input = java.io.ByteArrayInputStream(bytes)
        var count = 0
        while (true) {
            val certificate = runCatching { factory.generateCertificate(input) }.getOrNull() ?: break
            if (certificate == null) break
            count++
        }
        count
    }.getOrDefault(0)

    /** Every certificate in Android's own trust store, as PEM, one after another. */
    private fun platformRoots(): ByteArray = runCatching {
        val out = java.io.ByteArrayOutputStream()
        val store = java.security.KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        for (alias in store.aliases()) {
            val certificate = store.getCertificate(alias) ?: continue
            val pem = "-----BEGIN CERTIFICATE-----\n" +
                android.util.Base64.encodeToString(certificate.encoded, android.util.Base64.NO_WRAP) +
                "\n-----END CERTIFICATE-----\n"
            out.write(pem.toByteArray(Charsets.US_ASCII))
        }
        out.toByteArray()
    }.getOrDefault(ByteArray(0))
}
