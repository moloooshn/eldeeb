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

    fun ensure(context: Context): File? = runCatching {
        val bundled = context.assets.open(ASSET_NAME).use { it.readBytes() }
        check(bundled.size >= MIN_BYTES) { "CA bundle is only ${bundled.size} bytes" }
        // The Mozilla bundle is not the same list Android trusts. A server whose chain the
        // WebView accepts must be accepted here too, so the platform store is appended: the
        // verification stays on, and it covers exactly what the phone already trusts.
        val bundle = bundled + platformRoots()

        val target = File(context.filesDir, ASSET_NAME)
        val current = if (target.exists()) target.readBytes() else null
        if (current == null || !current.contentEquals(bundle)) {
            val temp = File(target.parentFile, "$ASSET_NAME.tmp")
            temp.writeBytes(bundle)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                target.writeBytes(bundle)
                temp.delete()
            }
        }
        target.setReadable(true, true)
        target
    }.getOrNull()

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
