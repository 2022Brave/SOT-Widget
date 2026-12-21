package com.personal.sotwidget

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

class UpdateVerificationTest {
    private val payload = byteArrayOf(1, 3, 5, 7, 9)
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val pending = PendingUpdate(41L, sha(payload), 20602, payload.size.toLong())

    @Test fun copyAndHashTheSameBytesIncludingLegacyPendingDownloads() {
        for (record in listOf(pending, pending.copy(bytes = null))) {
            val output = ByteArrayOutputStream()
            assertEquals(payload.size.toLong(), UpdateStaging.copyVerified(payload.inputStream(), output, record))
            assertArrayEquals(payload, output.toByteArray())
            assertTrue(record.isValid(20601))
        }
    }

    @Test fun truncatedOversizedAndSameLengthTamperedFilesAreRejected() {
        for (bytes in listOf(payload.copyOf(4), payload.copyOf(6), payload.reversedArray(), byteArrayOf())) {
            assertThrows(InvalidUpdateException::class.java) {
                UpdateStaging.copyVerified(bytes.inputStream(), ByteArrayOutputStream(), pending)
            }
        }
        assertThrows(InvalidUpdateException::class.java) {
            UpdateStaging.copyVerified(payload.reversedArray().inputStream(), ByteArrayOutputStream(), pending.copy(bytes = null))
        }
    }

    @Test fun invalidOrObsoletePendingMetadataIsRejected() {
        assertFalse(pending.isValid(20602))
        assertFalse(pending.copy(id = -1L).isValid(20601))
        assertFalse(pending.copy(digest = "invalid").isValid(20601))
        assertFalse(pending.copy(bytes = 0L).isValid(20601))
        assertFalse(pending.copy(bytes = UpdateReleasePolicy.MAX_APK_BYTES + 1).isValid(20601))
    }

    @Test fun installerPresentationCannotSurviveLifecycleOrPageTransitions() {
        val request = UpdateInstallRequest(4L, 12)
        assertTrue(request.canPresent(4L, 12, true, true, true))
        assertFalse(request.canPresent(5L, 12, true, true, true))
        assertFalse(request.canPresent(4L, 13, true, true, true))
        assertFalse(request.canPresent(4L, 12, false, true, true))
        assertFalse(request.canPresent(4L, 12, true, false, true))
        assertFalse(request.canPresent(4L, 12, true, true, false))
    }
}
