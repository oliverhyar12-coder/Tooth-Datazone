package com.datazone.tooth.update

import java.io.ByteArrayOutputStream
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ReleaseMetadataTest {
    private val apk = "fictional APK bytes".toByteArray()
    private val sha = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val json = """{"schema":1,"channel":"stable","versionCode":17,"versionName":"1.0.1",
       "packageName":"com.datazone.tooth","sha256":"$sha","size":${apk.size},"changelog":"A fix."}"""

    @Test fun onlyANewerStablePackageIsEligible() {
        val release = ReleaseMetadata.parse(json)
        assertTrue(release.available(16, "com.datazone.tooth"))
        assertFalse(release.available(17, "com.datazone.tooth"))
        assertFalse(release.available(18, "com.datazone.tooth"))
        assertFalse(release.available(16, "com.datazone.tooth.evaluation"))
        assertEquals("tooth-data-zone-1.0.1.apk", release.asset)
    }

    @Test fun malformedAndPrereleaseMetadataAreRejected() {
        for (invalid in listOf(json.replace("stable", "beta"), json.replace("1.0.1", "1.0.1-rc.1"),
            json.replace("17", "\"17\""), json.replace(sha, "not-a-checksum"),
            json.replace("\"size\":${apk.size}", "\"size\":209715201"), json + " ".repeat(MAX_METADATA_BYTES))) {
            assertTrue(runCatching { ReleaseMetadata.parse(invalid) }.isFailure)
        }
    }

    @Test fun releaseUrlsStayOnTheConfiguredDistributionChannel() {
        val github = ReleaseUrls("https://github.com/example/tooth/releases/latest/download/tdz-update.json")
        val mirror = ReleaseUrls("https://updates.example.org/clinic/tdz-update.json")
        val release = ReleaseMetadata.parse(json)
        assertEquals("https://github.com/example/tooth/releases/download/v1.0.1/tooth-data-zone-1.0.1.apk",
            github.apk(release).toString())
        assertTrue(github.permits(URI("https://release-assets.githubusercontent.com/assets/123")))
        assertFalse(github.permits(URI("https://github.com/another/repo/releases/download/v1/other.apk")))
        assertFalse(github.permits(URI("http://github.com/example/tooth/releases/latest")))
        assertFalse(github.permits(URI("https://github.com@attacker.example/source")))
        assertEquals("https://updates.example.org/clinic/tooth-data-zone-1.0.1.apk", mirror.apk(release).toString())
        assertFalse(mirror.permits(URI("https://external.example/clinic/app.apk")))
    }

    @Test fun detectsTruncatedOversizedAndModifiedDownloads() = runBlocking {
        val release = ReleaseMetadata.parse(json)
        val output = ByteArrayOutputStream()
        copyVerifiedApk(apk.inputStream(), output, release)
        assertArrayEquals(apk, output.toByteArray())
        val modified = apk.copyOf().apply { this[0] = 0 }
        for (invalid in listOf(modified, apk.copyOf(apk.size - 1), apk.copyOf(apk.size + 1))) {
            assertTrue(runCatching { copyVerifiedApk(invalid.inputStream(), ByteArrayOutputStream(), release) }.isFailure)
        }
    }
}
