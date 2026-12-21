package com.personal.sotwidget

import androidx.core.content.FileProvider
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal data class PendingUpdate(val id: Long, val digest: String, val versionCode: Int, val bytes: Long?) {
    fun isValid(installedCode: Int) = id > 0L && versionCode > installedCode &&
        UpdateReleasePolicy.validDigest(digest) && (bytes == null || bytes in 1L..UpdateReleasePolicy.MAX_APK_BYTES)
}

/** Invalidated by leaving the Activity, losing focus or replacing its Settings page. */
internal data class UpdateInstallRequest(val epoch: Long, val page: Int) {
    fun canPresent(currentEpoch: Long, currentPage: Int, resumedSettings: Boolean, focused: Boolean, currentDownload: Boolean) =
        epoch == currentEpoch && page == currentPage && resumedSettings && focused && currentDownload
}

/** This capability refers only to the private, checksum-verified copy. */
internal data class VerifiedUpdate(val pending: PendingUpdate, val file: File, val bytes: Long)

internal class InvalidUpdateException(message: String) : IllegalStateException(message)
internal class StaleUpdateException : IllegalStateException("The selected update is no longer current.")

/** Copy and hash the same bytes Android will later read. A legacy pending record
 * may lack an expected size, but still needs its original SHA-256 and version. */
internal object UpdateStaging {
    fun copyVerified(input: InputStream, output: OutputStream, expected: PendingUpdate): Long {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32 * 1024)
        val limit = expected.bytes ?: UpdateReleasePolicy.MAX_APK_BYTES
        var count = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            count += read
            if (count > limit) throw InvalidUpdateException("Downloaded APK is larger than expected.")
            digest.update(buffer, 0, read)
            output.write(buffer, 0, read)
        }
        if (count == 0L || (expected.bytes != null && count != expected.bytes)) {
            throw InvalidUpdateException("Downloaded APK size does not match the release.")
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(expected.digest, ignoreCase = true)) {
            throw InvalidUpdateException("The APK checksum did not match. The package was not installed.")
        }
        return count
    }
}

/** Non-exported, read-only URI grants for the single verified package directory. */
class UpdateFileProvider : FileProvider()
