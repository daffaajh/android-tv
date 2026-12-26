package com.anyfilm.app

import com.anyfilm.app.data.mediaHeaders
import com.anyfilm.app.data.backend.defaultDeviceName
import com.anyfilm.app.data.backend.devicePlatform
import com.anyfilm.app.data.download.downloadExtension
import com.anyfilm.app.data.download.isHlsUrl
import com.anyfilm.app.data.download.isHttpsUrl
import com.anyfilm.app.data.download.isSafeDocumentName
import com.anyfilm.app.data.download.sanitizeDownloadTitle
import com.anyfilm.app.data.network.DohProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Offline checks for the Android port that run on the local JVM
 * (`testDebugUnitTest`) without a device or network.
 */
class AndroidPortTest {
    @Test
    fun deviceIdentityIsAndroid() {
        assertEquals("android", devicePlatform())
        assertTrue(defaultDeviceName().isNotBlank())
    }

    @Test
    fun mediaHeadersKeepEdgeCdnFreeOfBrowserReferer() {
        val headers = mediaHeaders(
            "Referer=https://movieboxhd.net/;Origin=https://movieboxhd.net;Edge-Cache-Cookie=abc=1",
            "https://bcdnt.hakunaymatata.com/bt/clip.mp4?sign=a",
        )
        assertNull(headers["Referer"])
        assertNull(headers["Origin"])
        assertEquals("Edge-Cache-Cookie=abc=1", headers["Cookie"])
        assertTrue(headers["User-Agent"]!!.isNotBlank())
    }

    @Test
    fun playbackSourcesAreClassified() {
        assertTrue(isHlsUrl("https://cdn.example/master.m3u8?token=1"))
        assertFalse(isHlsUrl("https://cdn.example/video.mp4?token=1"))
    }

    @Test
    fun downloadNamingIsFilesystemSafe() {
        assertEquals("_con", sanitizeDownloadTitle("con"))
        assertEquals("Film.2026", sanitizeDownloadTitle("Film.2026"))
        assertEquals(".mp4", downloadExtension("https://cdn.example/play.php?id=1"))
        assertEquals(".webm", downloadExtension("https://cdn.example/clip.WEBM?token=1"))
    }

    @Test
    fun documentNamesCannotEscapeTheDocumentsDirectory() {
        assertTrue(isSafeDocumentName("Film.2026-1a2b3c4d.mp4"))
        assertTrue(isSafeDocumentName("downloads-jobs.json"))
        assertFalse(isSafeDocumentName(""))
        assertFalse(isSafeDocumentName("."))
        assertFalse(isSafeDocumentName(".."))
        assertFalse(isSafeDocumentName("../anyfilm_secure.xml"))
        assertFalse(isSafeDocumentName("sub/dir.mp4"))
        assertFalse(isSafeDocumentName("sub\\dir.mp4"))
        assertFalse(isSafeDocumentName("film.mp4\u0000.part"))
        assertFalse(isSafeDocumentName("/data/data/com.anyfilm.app/files/documents/x.mp4"))
    }

    @Test
    fun backgroundTransfersAreHttpsOnly() {
        assertTrue(isHttpsUrl("https://cdn.example/video.mp4?token=1"))
        assertTrue(isHttpsUrl("HTTPS://cdn.example/video.mp4"))
        assertFalse(isHttpsUrl("http://cdn.example/video.mp4"))
        assertFalse(isHttpsUrl("https://"))
        assertFalse(isHttpsUrl("file:///data/local/tmp/x.mp4"))
        assertFalse(isHttpsUrl(" https://cdn.example/video.mp4"))
    }

    @Test
    fun dohProviderNamesParseCaseInsensitively() {
        assertEquals(DohProvider.Cloudflare, DohProvider.fromName("cloudflare"))
        assertEquals(DohProvider.Off, DohProvider.fromName("OFF"))
        assertNull(DohProvider.fromName("unknown"))
        assertFalse(DohProvider.Off.enabled)
    }
}
