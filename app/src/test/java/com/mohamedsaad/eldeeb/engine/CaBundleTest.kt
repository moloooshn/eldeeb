package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The file the engine is handed is the file every HTTPS download depends on. When it is not
 * readable by aria2's OpenSSL the engine carries on with an empty trust store and every
 * download fails at the handshake - which is exactly what happened on the phone:
 *
 *     Failed to load trusted CA certificates from .../cacert.pem.
 *     Cause: error:0B084009:x509 certificate routines:X509_load_cert_crl_file:PEM lib
 *
 * These tests run the real asset through the same code that writes it, and check the result
 * the way a parser would: the bytes on disk are the bytes that shipped, every certificate in
 * them parses, and the PEM armour is closed. The CI job runs `openssl crl2pkcs7` on the same
 * file, which is the parser aria2 uses.
 */
class CaBundleTest {

    /** The asset, wherever the test runner's working directory happens to be. */
    private fun asset(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        val candidates = listOf(
            File(cwd, "src/main/assets/cacert.pem"),
            File(cwd, "app/src/main/assets/cacert.pem"),
            File("src/main/assets/cacert.pem"),
            File("app/src/main/assets/cacert.pem"),
        )
        return candidates.firstOrNull { it.isFile && it.length() > 0L }
            ?: throw AssertionError("cacert.pem not found from " + cwd.absolutePath)
    }

    @Test
    fun theShippedBundleIsAWholePemBundle() {
        val bytes = asset().readBytes()

        assertTrue("the asset is missing", bytes.isNotEmpty())
        assertTrue("the bundle is not PEM armoured", CaBundle.beginsAndEndsAsPem(bytes))
        val certificates = CaBundle.countCertificates(bytes)
        assertTrue("only $certificates certificates parsed out of the bundle", certificates >= 100)
    }

    @Test
    fun theFileHandedToTheEngineIsTheBundleItself() {
        val bytes = asset().readBytes()
        val target = File.createTempFile("cacert", ".pem").apply { delete() }

        val file = CaBundle.prepare(bytes, target)

        assertNotNull("the bundle was refused: " + CaBundle.lastProblem, file)
        val onDisk = target.readBytes()
        assertEquals("the file on disk is not the shipped bundle", bytes.size, onDisk.size)
        assertTrue("the bytes changed on the way to disk", bytes.contentEquals(onDisk))
        assertEquals(
            CaBundle.countCertificates(bytes),
            CaBundle.countCertificates(onDisk),
        )
        assertTrue(CaBundle.beginsAndEndsAsPem(onDisk))
        target.delete()
    }

    /** A file that is not a trust store must never be handed to the engine. */
    @Test
    fun aBundleThatIsNotCertificatesIsRefused() {
        val target = File.createTempFile("cacert", ".pem").apply { delete() }
        val noise = ByteArray(200_000) { 'x'.code.toByte() }

        val file = CaBundle.prepare(noise, target)

        assertNull("a file of noise was handed to the engine", file)
        assertTrue("the reason is missing", !CaBundle.lastProblem.isNullOrBlank())
        target.delete()
    }

    /** Size alone is not enough: a bundle cut in half parses as a handful of certificates. */
    @Test
    fun aBundleWithTooFewCertificatesIsRefused() {
        val whole = asset().readBytes()
        val cut = whole.copyOfRange(0, whole.size / 3)
        val target = File.createTempFile("cacert", ".pem").apply { delete() }

        val file = CaBundle.prepare(cut, target)

        assertNull("a third of a bundle was handed to the engine", file)
        target.delete()
    }

    /** The write replaces the old file whole: no reader ever sees a half-written bundle. */
    @Test
    fun writingOverAnOldBundleLeavesNoTempFileAndNoShortFile() {
        val bytes = asset().readBytes()
        val target = File.createTempFile("cacert", ".pem").apply {
            writeBytes(ByteArray(10))
        }

        val file = CaBundle.prepare(bytes, target)

        assertNotNull("the bundle was refused: " + CaBundle.lastProblem, file)
        assertEquals(bytes.size, target.readBytes().size)
        assertTrue(!File(target.parentFile, target.name + ".tmp").exists())
        target.delete()
    }
}
