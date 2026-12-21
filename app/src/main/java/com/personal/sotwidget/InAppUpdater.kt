package com.personal.sotwidget

import android.app.DownloadManager
import android.content.Context
import android.content.ClipData
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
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
    val failureDescription: String get() = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage for the APK. Free space and retry."
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Download storage is not available. Reconnect it and retry."
        DownloadManager.ERROR_CANNOT_RESUME -> "Android could not resume the interrupted download. Download it again."
        DownloadManager.ERROR_FILE_ERROR -> "Android could not write the update file. Check storage and retry."
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "The transfer was interrupted. Check your connection and retry."
        else -> if (reason in 400..599) "The download server returned HTTP $reason. Retry later." else "Check your connection and retry. No update was installed."
    }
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
    private const val KEY_DOWNLOAD_SIZE = "download_expected_size"
    private const val STAGING_DIRECTORY = "verified-updates"
    internal const val STATUS_QUERY_UNAVAILABLE = -1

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
                callback(UpdateReleasePolicy.parse(json, BuildConfig.VERSION_CODE), null)
            } catch (error: Exception) {
                callback(null, error.message ?: "Unable to reach GitHub Releases.")
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    @Synchronized
    fun enqueueDownload(context: Context, release: AppRelease): Long {
        UpdateReleasePolicy.validate(release)
        require(release.versionCode > BuildConfig.VERSION_CODE) { "The release is not newer than the installed app." }
        val existing = savedDownloadId(context)
        if (existing > 0L) {
            // Do not orphan a download after Activity recreation or a second tap.
            val state = downloadState(context, existing)
            if (isActiveDownload(state?.status) || state?.status == DownloadManager.STATUS_SUCCESSFUL ||
                state?.status == STATUS_QUERY_UNAVAILABLE) return existing
            check(clearDownload(context, existing, requireRemoval = true)) { "Android could not clear the previous download. Try again." }
        }
        val fileName = "sot-widget-${release.versionName}-${System.currentTimeMillis()}.apk"
        val request = DownloadManager.Request(Uri.parse(release.downloadUrl)).apply {
            setTitle("SOT Widget ${release.versionName}")
            setDescription("Downloading app update")
            setMimeType("application/vnd.android.package-archive")
            // Keep progress visible; completed packages must be opened through
            // our checksum/signature gate, not a system download-complete shortcut.
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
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
            .putLong(KEY_DOWNLOAD_SIZE, release.sizeBytes)
            .apply()
        return id
    }

    fun savedDownloadId(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_DOWNLOAD_ID, -1L)

    fun savedTargetVersionCode(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_TARGET_VERSION_CODE, 0)

    internal fun isActiveDownload(status: Int?): Boolean = status == DownloadManager.STATUS_PENDING ||
        status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PAUSED

    fun downloadState(context: Context, id: Long): UpdateDownloadState? = try {
        queryDownloadState(context, id)
    } catch (_: Exception) {
        // A temporary provider failure is not proof that the download vanished.
        UpdateDownloadState(STATUS_QUERY_UNAVAILABLE, 0, 0L, -1L)
    }

    private fun queryDownloadState(context: Context, id: Long): UpdateDownloadState? {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = manager.query(DownloadManager.Query().setFilterById(id))
            ?: return UpdateDownloadState(STATUS_QUERY_UNAVAILABLE, 0, 0L, -1L)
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

    private fun pending(context: Context): PendingUpdate {
        // SharedPreferences.all is one snapshot, rather than independent reads
        // that could combine two download identities across a cancellation.
        val values = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
        return PendingUpdate(values[KEY_DOWNLOAD_ID] as? Long ?: -1L,
            values[KEY_SHA256] as? String ?: "", values[KEY_TARGET_VERSION_CODE] as? Int ?: 0,
            values[KEY_DOWNLOAD_SIZE] as? Long)
    }

    private fun stagingDirectory(context: Context): File = File(context.cacheDir, STAGING_DIRECTORY)

    internal fun verifyForInstall(context: Context, id: Long): VerifiedUpdate {
        val selected = pending(context)
        if (selected.id != id) throw StaleUpdateException()
        if (!selected.isValid(BuildConfig.VERSION_CODE)) throw InvalidUpdateException("The downloaded update metadata is missing or invalid.")
        if (downloadState(context, id)?.status != DownloadManager.STATUS_SUCCESSFUL) error("The download is not ready.")
        val directory = stagingDirectory(context)
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) error("Could not prepare private APK storage.")
        // Files left after an installer was dismissed or the process died are
        // bounded by normal cache eviction and this conservative age cleanup.
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        directory.listFiles()?.filter { it.name.startsWith("update-") && it.lastModified() in 1L until cutoff }
            ?.forEach { it.delete() }
        val file = File.createTempFile("update-${id}-", ".apk", directory)
        try {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val bytes = android.os.ParcelFileDescriptor.AutoCloseInputStream(manager.openDownloadedFile(id)).use { input ->
                file.outputStream().use { output -> UpdateStaging.copyVerified(input, output, selected) }
            }
            verifyMetadata(context, file, selected.versionCode)
            if (pending(context) != selected) throw StaleUpdateException()
            return VerifiedUpdate(selected, file, bytes)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    private fun verifyMetadata(context: Context, apkFile: File, expectedVersion: Int) {
        check(apkFile.isFile && apkFile.length() > 0L) { "The verified APK file cannot be found." }
        val archive = context.packageManager.getPackageArchiveInfo(
            apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES
        ) ?: throw InvalidUpdateException("Android could not read the downloaded APK.")
        if (archive.packageName != context.packageName) {
            throw InvalidUpdateException("This APK belongs to a different application. Installation was blocked.")
        }
        if (archive.longVersionCode != expectedVersion.toLong()) {
            throw InvalidUpdateException("The APK version does not match the release metadata. Installation was blocked.")
        }
        val installed = context.packageManager.getPackageInfo(
            context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
        )
        val archiveSigners = archive.signingInfo?.apkContentsSigners
            ?: throw InvalidUpdateException("The APK signing certificate could not be read.")
        val installedSigners = installed.signingInfo?.apkContentsSigners
            ?: error("The installed app signing certificate could not be read.")
        val archiveDigests = archiveSigners.map { signer ->
            MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
        val installedDigests = installedSigners.map { signer ->
            MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
        check(installedDigests.isNotEmpty()) { "The installed app signing certificate could not be read." }
        if (archiveDigests.isEmpty() || archiveDigests != installedDigests) {
            throw InvalidUpdateException("The APK signing identity does not match the installed app. Installation was blocked.")
        }
    }

    @Synchronized
    internal fun launchInstaller(context: Context, verified: VerifiedUpdate) {
        if (pending(context) != verified.pending) throw StaleUpdateException()
        check(verified.file.canonicalFile.parentFile == stagingDirectory(context).canonicalFile &&
            verified.file.isFile && verified.file.length() == verified.bytes) { "The verified APK is no longer available." }
        check(context.packageManager.canRequestPackageInstalls()) { "Installation permission is not enabled." }
        val apkUri = FileProvider.getUriForFile(context, context.packageName + ".update-files", verified.file)
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("SOT Widget update", apkUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    internal fun discardVerified(verified: VerifiedUpdate) { verified.file.delete() }

    @Synchronized
    fun clearInstalledDownload(context: Context) {
        val selected = pending(context)
        if (selected.id > 0L && selected.versionCode in 1..BuildConfig.VERSION_CODE) clearDownload(context, selected.id)
    }

    @Synchronized
    fun clearDownload(context: Context, expectedId: Long = savedDownloadId(context), requireRemoval: Boolean = false): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = prefs.getLong(KEY_DOWNLOAD_ID, -1L)
        // Late results for a canceled/replaced download must not delete its successor.
        if (expectedId != id) return false
        if (id > 0L) {
            try { (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(id) }
            catch (_: Exception) {
                // For a user cancellation/replacement, keep the ID if Android
                // could not confirm removal so the transfer is never orphaned.
                if (requireRemoval) return false
            }
            stagingDirectory(context).listFiles()?.filter { it.name.startsWith("update-${id}-") }
                ?.forEach { it.delete() }
        }
        prefs.edit()
            .remove(KEY_DOWNLOAD_ID)
            .remove(KEY_SHA256)
            .remove(KEY_TARGET_VERSION_CODE)
            .remove(KEY_DOWNLOAD_FILE_NAME)
            .remove(KEY_DOWNLOAD_SIZE)
            .apply()
        return true
    }
}
