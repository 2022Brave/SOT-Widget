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
}
