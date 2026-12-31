package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The name a download is saved under. A GitHub release link ends in a UUID, so the file used to be
 * saved as "release-assets.githubusercontent" with no extension at all - and Android refused to
 * install the APK he had just downloaded.
 */
class DownloadNamingTest {

    private val release =
        "https://release-assets.githubusercontent.com/github-production-release-asset/1518631210/" +
            "ab6217e8-524c-4b6d-9885-ac6cf483d143?sp=r&sv=2018-11-09&sr=b"

    @Test
    fun aReleaseLinkGetsItsExtensionFromTheServersType() {
        val name = DownloadNaming.nameFor(release, null, pageTitle = null, mime = "application/vnd.android.package-archive")
        assertTrue("an APK is saved as .apk: $name", name.endsWith(".apk"))
        assertFalse("and not left without one", name.substringAfterLast('/').contains('.') && !name.contains('.'))
    }

    @Test
    fun theServersOwnFileNameWins() {
        val name = DownloadNaming.nameFor(release, "app-release.apk", pageTitle = null, mime = "application/octet-stream")
        assertEquals("app-release.apk", name)
    }

    @Test
    fun aNamedLinkIsLeftAlone() {
        assertEquals("clip.mp4", DownloadNaming.nameFor("https://cdn.test/clip.mp4", null, pageTitle = null))
    }

    @Test
    fun theAndroidPackageTypeIsAnApk() {
        assertEquals(".apk", DownloadNaming.extensionFor("application/vnd.android.package-archive"))
        assertEquals(".mp4", DownloadNaming.extensionFor("video/mp4"))
        assertEquals(".jpg", DownloadNaming.extensionFor("image/jpeg"))
        assertEquals(".pdf", DownloadNaming.extensionFor("application/pdf"))
        assertEquals("", DownloadNaming.extensionFor("application/octet-stream"))
        assertEquals("", DownloadNaming.extensionFor(null))
    }

    @Test
    fun aBareIdIsNotAName() {
        assertFalse(DownloadNaming.looksNamed(release))
        assertTrue(DownloadNaming.looksNamed("https://cdn.test/app-release.apk"))
        assertFalse(DownloadNaming.looksNamed("https://cdn.test/index-v1-a1"))
    }
}
