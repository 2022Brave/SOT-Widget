package com.personal.sotwidget

import android.app.DownloadManager
import android.content.Context
import android.content.ClipData
import android.content.pm.PackageManager
import java.io.File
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
    val totalBytes: Long,
    val reason: Int = 0
) {
    val hasKnownTotal: Boolean get() = totalBytes > 0L
    val boundedProgress: Int get() = progress.coerceIn(0, 100)
    val activeTitle: String get() = when (status) {
        DownloadManager.STATUS_PENDING -> "Update queued"
        DownloadManager.STATUS_PAUSED -> when (reason) {
            DownloadManager.PAUSED_WAITING_TO_RETRY -> "Download paused · retrying"
            DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Download paused · waiting for network"
            DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Download paused · waiting for Wi-Fi"
            else -> "Download paused"
        }
        DownloadManager.STATUS_RUNNING -> if (hasKnownTotal) "Downloading update · $boundedProgress%" else "Downloading update"
        else -> "Download status unavailable"
    }
}

object UpdateManager {
    private const val RELEASE_URL = "https://api.github.com/repos/2022Brave/SOT-Widget/releases/latest"
    private const val PREFS = "sot_widget_app_updates"
    private const val KEY_DOWNLOAD_ID = "download_id"
    private const val KEY_SHA256 = "download_sha256"
    private const val KEY_TARGET_VERSION_CODE = "download_target_version_code"
    private const val KEY_DOWNLOAD_FILE_NAME = "download_file_name"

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
                    if (candidate.optString("name") == "app-release.apk") {
                        apk = candidate
                        break
                    }
                }
                val asset = apk ?: throw IllegalStateException("The latest release does not contain an APK.")
                val digest = asset.optString("digest")
                if (!Regex("^sha256:[0-9a-f]{64}$", RegexOption.IGNORE_CASE).matches(digest)) {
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
        val fileName = "sot-widget-${release.versionName}-${System.currentTimeMillis()}.apk"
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
                fileName
            )
        }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = manager.enqueue(request)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_DOWNLOAD_ID, id)
            .putString(KEY_SHA256, release.sha256)
            .putInt(KEY_TARGET_VERSION_CODE, release.versionCode)
            .putString(KEY_DOWNLOAD_FILE_NAME, fileName)
            .apply()
        return id
    }

    fun savedDownloadId(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_DOWNLOAD_ID, -1L)

    fun savedTargetVersionCode(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_TARGET_VERSION_CODE, 0)

    internal fun isActiveDownload(status: Int?): Boolean = status == DownloadManager.STATUS_PENDING ||
        status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PAUSED

    fun downloadState(context: Context, id: Long): UpdateDownloadState? {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = manager.query(DownloadManager.Query().setFilterById(id)) ?: return null
        cursor.use {
            if (!it.moveToFirst()) return null
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val downloaded = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            val progress = if (total > 0L) ((downloaded.coerceIn(0L, total).toDouble() / total) * 100.0).toInt().coerceIn(0, 100) else 0
            return UpdateDownloadState(status, progress, downloaded, total, reason)
        }
    }

    fun verifyDownloadedApk(context: Context, id: Long): Boolean {
        if (id != savedDownloadId(context)) return false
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

    /**
     * Confirms the downloaded archive is an update for this exact installed app,
     * has the expected version code, and is signed by the currently installed key.
     */
    fun verifyDownloadedApkMetadata(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val fileName = prefs.getString(KEY_DOWNLOAD_FILE_NAME, null)
            ?: return "The downloaded APK file name is missing."
        val expectedVersion = prefs.getInt(KEY_TARGET_VERSION_CODE, 0)
        if (expectedVersion <= BuildConfig.VERSION_CODE) return "The downloaded APK is not newer than the installed version."
        val apkFile = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
        if (!apkFile.isFile || apkFile.length() <= 0L) return "The downloaded APK file cannot be found."

        return try {
            val archive = context.packageManager.getPackageArchiveInfo(
                apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES
            ) ?: return "Android could not read the downloaded APK."
            if (archive.packageName != context.packageName) {
                return "This APK belongs to a different application. Installation was blocked."
            }
            if (archive.longVersionCode != expectedVersion.toLong()) {
                return "The APK version does not match the release metadata. Installation was blocked."
            }
            val installed = context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
            )
            val archiveSigners = archive.signingInfo?.apkContentsSigners
                ?: return "The APK signing certificate could not be read."
            val installedSigners = installed.signingInfo?.apkContentsSigners
                ?: return "The installed app signing certificate could not be read."
            val archiveDigests = archiveSigners.map { signer ->
                MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }.toSet()
            val installedDigests = installedSigners.map { signer ->
                MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }.toSet()
            if (archiveDigests.isEmpty() || installedDigests.isEmpty() || archiveDigests != installedDigests) {
                return "The APK signing identity does not match the installed app. Installation was blocked."
            }
            null
        } catch (error: Exception) {
            error.message ?: "Unable to validate the APK package metadata."
        }
    }

    fun launchInstaller(context: Context, id: Long) {
        require(id == savedDownloadId(context)) { "The selected update is no longer current." }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val apkUri = manager.getUriForDownloadedFile(id)
            ?: throw IllegalStateException("The downloaded APK is no longer available.")
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("SOT Widget update", apkUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun clearDownload(context: Context) {
        val id = savedDownloadId(context)
        if (id > 0L) {
            try { (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(id) }
            catch (_: Exception) { /* A missing download is already cleared. */ }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_DOWNLOAD_ID)
            .remove(KEY_SHA256)
            .remove(KEY_TARGET_VERSION_CODE)
            .remove(KEY_DOWNLOAD_FILE_NAME)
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
