package com.personal.sotwidget

import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 35])
class ChargeObservationServiceTest {
    @Test fun serviceIsPrivateAndDeclaresPermittedForegroundType() {
        val context = RuntimeEnvironment.getApplication()
        @Suppress("DEPRECATION")
        val info = context.packageManager.getServiceInfo(ComponentName(context, ChargeObservationService::class.java), 0)
        assertFalse(info.exported)
        if (Build.VERSION.SDK_INT >= 34)
            assertTrue((info.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) != 0)
    }

    @Test fun nullRestartAndExplicitStopNeverStartObservation() {
        val controller = Robolectric.buildService(ChargeObservationService::class.java).create()
        val service = controller.get()
        try {
            assertEquals(Service.START_NOT_STICKY, service.onStartCommand(null, 0, 1))
            assertFalse(ChargeObservationService.isActive())
            assertEquals(Service.START_NOT_STICKY, service.onStartCommand(
                Intent().setAction(ChargeObservationService.ACTION_STOP), 0, 2))
            assertFalse(ChargeObservationService.isActive())
        } finally {
            controller.destroy()
        }
    }
}
