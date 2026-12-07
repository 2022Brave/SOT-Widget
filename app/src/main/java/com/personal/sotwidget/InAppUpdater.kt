package com.personal.sotwidget

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONObject

data class AppRelease(
    val versionName: String,
    val versionCode: Int,
    val downloadUrl: String,
    val sizeBytes: Long,
    val notes: String,
    val sha256: String
)

data class UpdateDownloadState(
    val status: Int,
    val progress: Int,
    val downloadedBytes: Long,
    val totalBytes: Long
)

object UpdateManager {
    private const val RELEASE_URL = "https://api.github.com/repos/2022Brave/SOT-Widget/releases/latest"
    private const val PREFS = "sot_widget_app_updates"
    private const val KEY_DOWNLOAD_ID = "download_id"
    private const val KEY_SHA256 = "download_sha256"
    private const val KEY_TARGET_VERSION_CODE = "download_target_version_code"

    fun checkLatest(context: Context, callback: (AppRelease?, String?) -> Unit) {
        Thread {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(RELEASE_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                    setRequestProperty("User-Agent", "SOT-Widget-Android")
                }
                if (connection.responseCode !in 200..299) {
                    throw IllegalStateException("GitHub returned HTTP ${connection.responseCode}.")
                }
                val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                val tag = json.optString("tag_name")
                val version = tag.removePrefix("v").removePrefix("V")
                val code = versionCode(version)
                if (code <= BuildConfig.VERSION_CODE) {
                    callback(null, null)
                    return@Thread
                }
                val assets = json.optJSONArray("assets") ?: throw IllegalStateException("This release has no APK asset.")
                var apk: JSONObject? = null
                for (index in 0 until assets.length()) {
                    val candidate = assets.optJSONObject(index) ?: continue
                    if (candidate.optString("name").endsWith(".apk", ignoreCase = true)) {
                        apk = candidate
                        break
                    }
                }
                val asset = apk ?: throw IllegalStateException("The latest release does not contain an APK.")
                val digest = asset.optString("digest")
                if (!digest.startsWith("sha256:", ignoreCase = true)) {
                    throw IllegalStateException("The release APK has no SHA-256 digest. Installation is blocked for safety.")
                }
                val result = AppRelease(
                    versionName = version,
                    versionCode = code,
                    downloadUrl = asset.getString("browser_download_url"),
                    sizeBytes = asset.optLong("size", 0L),
                    notes = json.optString("body", ""),
                    sha256 = digest.substringAfter(":").lowercase()
                )
                callback(result, null)
            } catch (error: Exception) {
                callback(null, error.message ?: "Unable to reach GitHub Releases.")
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    fun enqueueDownload(context: Context, release: AppRelease): Long {
        val request = DownloadManager.Request(Uri.parse(release.downloadUrl)).apply {
            setTitle("SOT Widget ${release.versionName}")
            setDescription("Downloading app update")
            setMimeType("application/vnd.android.package-archive")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(false)
            setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                "sot-widget-${release.versionName}.apk"
            )
        }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = manager.enqueue(request)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_DOWNLOAD_ID, id)
            .putString(KEY_SHA256, release.sha256)
            .putInt(KEY_TARGET_VERSION_CODE, release.versionCode)
            .apply()
        return id
    }

    fun savedDownloadId(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_DOWNLOAD_ID, -1L)

    fun savedTargetVersionCode(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_TARGET_VERSION_CODE, 0)

    fun downloadState(context: Context, id: Long): UpdateDownloadState? {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = manager.query(DownloadManager.Query().setFilterById(id)) ?: return null
        cursor.use {
            if (!it.moveToFirst()) return null
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val downloaded = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val progress = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
            return UpdateDownloadState(status, progress, downloaded, total)
        }
    }

    fun verifyDownloadedApk(context: Context, id: Long): Boolean {
        val expected = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SHA256, null) ?: return false
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return try {
            val descriptor = manager.openDownloadedFile(id)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun launchInstaller(context: Context, id: Long) {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val apkUri = manager.getUriForDownloadedFile(id)
            ?: throw IllegalStateException("The downloaded APK is no longer available.")
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun clearDownload(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_DOWNLOAD_ID)
            .remove(KEY_SHA256)
            .remove(KEY_TARGET_VERSION_CODE)
            .apply()
    }

    private fun versionCode(version: String): Int {
        val match = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)").find(version)
            ?: throw IllegalStateException("Release tag must use semantic versioning, for example v1.2.0.")
        val major = match.groupValues[1].toInt()
        val minor = match.groupValues[2].toInt()
        val patch = match.groupValues[3].toInt()
        return major * 10_000 + minor * 100 + patch
    }
}
