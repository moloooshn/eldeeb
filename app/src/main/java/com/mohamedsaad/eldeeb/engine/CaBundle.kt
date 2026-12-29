package com.mohamedsaad.eldeeb.engine

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * The trust store the engine verifies HTTPS against.
 *
 * aria2 ships its own TLS stack and looks for a CA store at a desktop path
 * (/etc/ssl/certs/ca-certificates.crt and friends) that does not exist on Android, so without
 * one every HTTPS download dies with "unable to get local issuer certificate".
 *
 * The file aria2 is handed is now the file that ships in the APK, byte for byte. It used to be
 * assembled at runtime out of the shipped bundle plus every certificate in Android's own trust
 * store, and that is what broke it: our own check counted the certificates with Java's parser,
 * which accepts the result, while aria2's OpenSSL refused the whole file with
 *
 *     Failed to load trusted CA certificates from .../cacert.pem.
 *     Cause: error:0B084009:x509 certificate routines:X509_load_cert_crl_file:PEM lib
 *
 * and then went on with an empty trust store, which fails every HTTPS download in the app. A
 * file the engine depends on must be a file we can verify, so nothing is generated at runtime
 * any more: the shipped bundle is copied, read back, compared byte for byte, and its
 * certificates counted. If any of that does not hold, the bundle is not handed over at all and
 * [lastProblem] says why.
 */
object CaBundle {

    const val ASSET_NAME = "cacert.pem"

    /** Refuses anything that is obviously not a full bundle, so a bad build fails loudly. */
    private const val MIN_BYTES = 100_000

    /** Mozilla's bundle carries ~140 roots; a file with a handful is not a trust store. */
    private const val MIN_CERTIFICATES = 100

    /** Why the last attempt failed, for the row that has to explain it. */
    @Volatile
    var lastProblem: String? = null
        private set

    /** What the last successful attempt handed over, for the log line at every engine start. */
    @Volatile
    var lastSummary: String? = null
        private set

    fun ensure(context: Context): File? {
        lastProblem = null
        lastSummary = null
        val bundled = runCatching {
            context.assets.open(ASSET_NAME).use { it.readBytes() }
        }.getOrElse { error ->
            lastProblem = "asset read failed: " + (error.message ?: "?")
            return null
        }
        return prepare(bundled, File(context.filesDir, ASSET_NAME))
    }

    /**
     * Writes [bundled] to [target] and proves it landed.
     *
     * Free of Android types on purpose: the file the engine depends on is the one thing here
     * that has to be checked off the phone as well, in a test that hands in the real asset.
     */
    fun prepare(bundled: ByteArray, target: File): File? {
        val certificates = countCertificates(bundled)
        if (bundled.size < MIN_BYTES || certificates < MIN_CERTIFICATES) {
            lastProblem = "the shipped bundle has $certificates certificates in ${bundled.size} bytes"
            return null
        }
        if (!write(target, bundled)) return null
        // Read it back the way the engine will: the bytes on disk, not the bytes in memory.
        val onDisk = runCatching { target.readBytes() }.getOrNull()
        if (onDisk == null || !onDisk.contentEquals(bundled)) {
            lastProblem = "the file on disk is not the bundle that was written"
            return null
        }
        val onDiskCount = countCertificates(onDisk)
        if (onDiskCount != certificates) {
            lastProblem = "the file on disk reads as $onDiskCount certificates, not $certificates"
            return null
        }
        lastSummary = "$onDiskCount certificates, ${onDisk.size} bytes"
        return target
    }

    /** Temp file, flush, rename: a reader sees the old bundle or the new one, never half. */
    private fun write(target: File, bytes: ByteArray): Boolean {
        val temp = File(target.parentFile, "$ASSET_NAME.tmp")
        val written = runCatching {
            FileOutputStream(temp).use { out ->
                out.write(bytes)
                out.flush()
                runCatching { out.fd.sync() }
            }
        }.isSuccess
        if (!written) {
            lastProblem = "could not write " + temp.absolutePath
            temp.delete()
            return false
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            val copied = runCatching { target.writeBytes(bytes) }.isSuccess
            temp.delete()
            if (!copied) {
                lastProblem = "could not replace " + target.absolutePath
                return false
            }
        }
        target.setReadable(true, true)
        return true
    }

    /**
     * How many certificates actually parse out of these bytes. Zero means unusable.
     *
     * Each block is decoded and parsed on its own rather than by walking one stream: a
     * CertificateFactory's tolerance for the text between blocks (Mozilla's bundle is full of
     * comments) differs between the phone's provider and the one on a build machine, and a
     * count that changes with the JDK is not a count.
     */
    fun countCertificates(bytes: ByteArray): Int {
        val text = String(bytes, Charsets.ISO_8859_1)
        val blocks = Regex("-----BEGIN CERTIFICATE-----([\\s\\S]*?)-----END CERTIFICATE-----").findAll(text)
        var count = 0
        for (block in blocks) {
            val base64 = block.groupValues[1].replace(Regex("\\s"), "")
            if (base64.isEmpty()) continue
            val der = runCatching { java.util.Base64.getDecoder().decode(base64) }.getOrNull() ?: continue
            val parsed = runCatching {
                java.security.cert.CertificateFactory.getInstance("X.509")
                    .generateCertificate(java.io.ByteArrayInputStream(der))
            }.isSuccess
            if (parsed) count++
        }
        return count
    }

    /** The PEM armour every certificate in the bundle must carry, for the tests to check. */
    fun beginsAndEndsAsPem(bytes: ByteArray): Boolean {
        val text = String(bytes, Charsets.ISO_8859_1)
        val begins = Regex("-----BEGIN CERTIFICATE-----").findAll(text).count()
        val ends = Regex("-----END CERTIFICATE-----").findAll(text).count()
        return begins > 0 && begins == ends
    }
}
