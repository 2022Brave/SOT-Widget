package com.personal.sotwidget

import android.content.Context
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31,35])
class UpdateReleasePolicyTest {
    private val digest = "a".repeat(64)
    private fun release(tag: String = "v2.6.2", url: String =
        "https://github.com/2022Brave/SOT-Widget/releases/download/$tag/app-release.apk",
        size: Long = 6_850_000L, hash: String = "sha256:$digest"): JSONObject =
        JSONObject().put("tag_name", tag).put("draft", false).put("prerelease", false)
            .put("assets", JSONArray().put(JSONObject().put("name", "app-release.apk")
                .put("browser_download_url", url).put("size", size).put("digest", hash)))

    @Test fun exactReleaseContractAndVersionIncrement() {
        val result = UpdateReleasePolicy.parse(release(), 20601)!!
        assertEquals("2.6.2", result.versionName)
        assertEquals(20602, result.versionCode)
        assertEquals(digest, result.sha256)
        assertNull(UpdateReleasePolicy.parse(release(), 20602))
        assertEquals(1010000, UpdateReleasePolicy.versionCode("101.0.0"))
    }

    @Test fun malformedNonStableOverlappingOrQuarantinedTagsAreNotUpdates() {
        for (tag in listOf("v2.6.2-beta", "v2.06.2", "v2.6.100", "v2.100.0", "2.6.2", "v10000.0.0", "v2.0.4")) {
            assertThrows(Exception::class.java) { UpdateReleasePolicy.parse(release(tag), 1) }
        }
        assertThrows(Exception::class.java) { UpdateReleasePolicy.parse(release().put("prerelease", true), 1) }
        assertThrows(Exception::class.java) { UpdateReleasePolicy.parse(release().put("draft", true), 1) }
    }

    @Test fun assetMustMatchExactRepoTagDigestSizeAndUniqueName() {
        val invalid = listOf(release(url = "https://example.org/app-release.apk"),
            release(url = "http://github.com/2022Brave/SOT-Widget/releases/download/v2.6.2/app-release.apk"),
            release(url = "https://github.com/2022Brave/SOT-Widget/releases/download/v2.6.1/app-release.apk"),
            release(size = 0L), release(size = UpdateReleasePolicy.MAX_APK_BYTES + 1),
            release(hash = "sha256:abc"), release(hash = "md5:$digest"))
        invalid.forEach { json -> assertThrows(Exception::class.java) { UpdateReleasePolicy.parse(json, 20601) } }
        val duplicate = release()
        duplicate.getJSONArray("assets").put(duplicate.getJSONArray("assets").getJSONObject(0))
        assertThrows(Exception::class.java) { UpdateReleasePolicy.parse(duplicate, 20601) }
    }

    @Test fun staleCancellationAndInstallerResultCannotReplaceOrDeleteNewDownload() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("sot_widget_app_updates", Context.MODE_PRIVATE)
        prefs.edit().putLong("download_id", 22L).putInt("download_target_version_code", 20602)
            .putString("download_sha256", digest).apply()
        assertFalse(UpdateManager.clearDownload(context, 21L))
        assertEquals(22L, UpdateManager.savedDownloadId(context))
        assertEquals(20602, UpdateManager.savedTargetVersionCode(context))
        assertThrows(StaleUpdateException::class.java) {
            UpdateManager.verifyForInstall(context, 21L)
        }
        assertThrows(StaleUpdateException::class.java) {
            UpdateManager.launchInstaller(context, VerifiedUpdate(PendingUpdate(21L, digest, 20602, null),
                File(context.cacheDir, "missing.apk"), 1L))
        }
        assertEquals(22L, UpdateManager.savedDownloadId(context))
    }

    @Test fun androidProviderOnlyMapsPrivateUpdateDirectory() {
        val context = RuntimeEnvironment.getApplication()
        val authority = context.packageName + ".update-files"
        val provider = context.packageManager.resolveContentProvider(authority, 0)!!
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)
        val directory = File(context.cacheDir, "verified-updates").apply { mkdirs() }
        val candidate = File(directory, "update-22-test.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val otherFile = File(context.cacheDir, "outside.apk").apply { writeBytes(byteArrayOf(4)) }
        try {
            val uri = FileProvider.getUriForFile(context, authority, candidate)
            assertEquals("content", uri.scheme)
            assertEquals(authority, uri.authority)
            assertArrayEquals(byteArrayOf(1, 2, 3), context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
            assertThrows(IllegalArgumentException::class.java) { FileProvider.getUriForFile(context, authority, otherFile) }
        } finally {
            candidate.delete()
            otherFile.delete()
        }
    }
}
