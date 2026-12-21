package com.personal.sotwidget

import android.app.DownloadManager
import org.junit.Assert.*
import org.junit.Test

class UpdateDownloadStateTest {
    @Test fun pendingRunningAndPausedDownloadsRemainActive() {
        assertTrue(UpdateManager.isActiveDownload(DownloadManager.STATUS_PENDING))
        assertTrue(UpdateManager.isActiveDownload(DownloadManager.STATUS_RUNNING))
        assertTrue(UpdateManager.isActiveDownload(DownloadManager.STATUS_PAUSED))
        assertFalse(UpdateManager.isActiveDownload(DownloadManager.STATUS_SUCCESSFUL))
        assertFalse(UpdateManager.isActiveDownload(DownloadManager.STATUS_FAILED))
        assertFalse(UpdateManager.isActiveDownload(null))
    }
    @Test fun progressNeverClaimsZeroPercentWhenTotalIsUnknown() {
        val unknown = UpdateDownloadState(DownloadManager.STATUS_RUNNING, 0, 2048, -1)
        assertFalse(unknown.hasKnownTotal)
        assertEquals("Downloading update", unknown.activeTitle)
        assertEquals("Downloading update · 42%", UpdateDownloadState(DownloadManager.STATUS_RUNNING, 42, 420, 1000).activeTitle)
        assertEquals(100, UpdateDownloadState(DownloadManager.STATUS_RUNNING, 150, 1200, 1000).boundedProgress)
    }

    @Test fun queuedAndPausedReasonsAreDistinguishedFromNetworkFailure() {
        assertEquals("Update queued", UpdateDownloadState(DownloadManager.STATUS_PENDING, 0, 0, -1).activeTitle)
        assertEquals("Download paused · waiting for Wi-Fi", UpdateDownloadState(DownloadManager.STATUS_PAUSED, 20, 20, 100,
            DownloadManager.PAUSED_QUEUED_FOR_WIFI).activeTitle)
        assertEquals("Download paused · retrying", UpdateDownloadState(DownloadManager.STATUS_PAUSED, 20, 20, 100,
            DownloadManager.PAUSED_WAITING_TO_RETRY).activeTitle)
        assertEquals("Download paused · waiting for network", UpdateDownloadState(DownloadManager.STATUS_PAUSED, 20, 20, 100,
            DownloadManager.PAUSED_WAITING_FOR_NETWORK).activeTitle)
    }
    @Test fun actionableFailureReasonDoesNotConfusePausedAndFailedDownloads() {
        assertTrue(UpdateDownloadState(DownloadManager.STATUS_FAILED, 0, 0, 100,
            DownloadManager.ERROR_INSUFFICIENT_SPACE).failureDescription.contains("storage"))
        assertTrue(UpdateDownloadState(DownloadManager.STATUS_FAILED, 0, 0, 100,
            503).failureDescription.contains("503"))
        assertFalse(UpdateManager.isActiveDownload(UpdateManager.STATUS_QUERY_UNAVAILABLE))
    }
}
