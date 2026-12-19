package com.personal.sotwidget

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * Optional finite foreground observation, initiated only by a visible user action.
 * Listen for public Android broadcasts; no periodic current polling, wake locks,
 * boot restart, private battery interfaces or battery-optimization exemptions.
 */
class ChargeObservationService : Service() {
    private val window = ChargeObservationWindow()
    private val handler = Handler(Looper.getMainLooper())
    private var registered = false
    private var promoted = false
    private val expire = Runnable { stopSelf() }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_BATTERY_CHANGED ||
                action == Intent.ACTION_POWER_CONNECTED || action == Intent.ACTION_POWER_DISCONNECTED)
                observe(action)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                failureMessage = null
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> Unit
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val now = SystemClock.elapsedRealtime()
        try {
            createChannel(this)
            if (!promoted) {
                // Android requires timely promotion after startForegroundService.
                // Even if notification permission changed in the meantime, promote
                // before stopping; this app requires a visible notification by choice.
                val initial = notification("Waiting for battery observation")
                if (Build.VERSION.SDK_INT >= 34)
                    startForeground(NOTIFICATION_ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                else startForeground(NOTIFICATION_ID, initial)
                promoted = true
            }
            if (!notificationsAllowed(this)) {
                failureMessage = "Monitoring stopped · notifications disabled"
                stopSelf()
                return START_NOT_STICKY
            }
            failureMessage = null
            activeUntilElapsed = window.begin(now)
            handler.removeCallbacks(expire)
            handler.postDelayed(expire, window.remainingMs(now))
            if (!registered) {
                val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
                    addAction(Intent.ACTION_POWER_CONNECTED)
                    addAction(Intent.ACTION_POWER_DISCONNECTED)
                }
                ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                registered = true
            }
            observe(Intent.ACTION_BATTERY_CHANGED)
        } catch (_: RuntimeException) {
            failureMessage = "Monitoring unavailable · Android stopped the service"
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun observe(action: String) {
        if (!window.isActive(SystemClock.elapsedRealtime())) {
            stopSelf()
            return
        }
        if (!notificationsAllowed(this)) {
            failureMessage = "Monitoring stopped · notifications disabled"
            stopSelf()
            return
        }
        try {
            val raw = BatteryMonitor.read(this)
            val powerEvent = action == Intent.ACTION_POWER_CONNECTED || action == Intent.ACTION_POWER_DISCONNECTED
            when (action) {
                Intent.ACTION_POWER_CONNECTED -> ChargeTracker.onPowerConnected(this, raw)
                Intent.ACTION_POWER_DISCONNECTED -> ChargeTracker.onPowerDisconnected(this, raw)
                else -> ChargeTracker.sample(this, raw)
            }
            if (powerEvent) WidgetUpdater.reconcilePowerEvent(this)
            val observed = ChargeTracker.presentationSnapshot(this, raw)
            if (window.shouldPresent(observed)) {
                // The power-event handlers already refresh once. Never refresh for
                // every current reading or animate a launcher widget continuously.
                if (!powerEvent) WidgetUpdater.refresh(this)
                val reading = ChargingReading.from(observed)
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, notification(reading.stateText + " · " + reading.levelText))
            }
        } catch (_: RuntimeException) {
            failureMessage = "Monitoring stopped · battery observation unavailable"
            stopSelf()
        }
    }

    private fun notification(detail: String): Notification {
        val open = PendingIntent.getActivity(this, 7201,
            Intent(this, MainActivity::class.java).putExtra("open_tab", 2)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 7202, Intent(this, ChargeObservationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_charge_observation)
            .setContentTitle("SOT charging observation")
            .setContentText(detail)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,
                R.drawable.ic_charge_observation), "Stop", stop).build())
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(expire)
        if (registered) {
            runCatching { unregisterReceiver(receiver) }
            registered = false
        }
        if (promoted) stopForeground(STOP_FOREGROUND_REMOVE)
        activeUntilElapsed = 0L
        super.onDestroy()
    }

    companion object {
        internal const val CHANNEL_ID = "sot_charge_observation"
        internal const val NOTIFICATION_ID = 7200
        internal const val ACTION_START = "com.personal.sotwidget.START_CHARGE_OBSERVATION"
        internal const val ACTION_STOP = "com.personal.sotwidget.STOP_CHARGE_OBSERVATION"
        @Volatile private var activeUntilElapsed = 0L
        @Volatile var failureMessage: String? = null
            private set

        fun isActive(): Boolean = activeUntilElapsed > SystemClock.elapsedRealtime()
        fun remainingMinutes(): Long =
            ((activeUntilElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L) + 59_999L) / 60_000L

        fun notificationsAllowed(context: Context): Boolean {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                    android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
            if (!manager.areNotificationsEnabled()) return false
            return manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        private fun createChannel(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Charging observation",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows a user-started charging observation and its Stop action."
                setShowBadge(false)
            })
        }

        /** Called only by MainActivity from the explicit visible start control. */
        fun requestStart(activity: Activity) {
            if (isActive()) return
            failureMessage = null
            if (!notificationsAllowed(activity)) {
                failureMessage = "Monitoring unavailable · notifications disabled"
                return
            }
            try {
                activity.startForegroundService(Intent(activity, ChargeObservationService::class.java).setAction(ACTION_START))
            } catch (_: RuntimeException) {
                failureMessage = "Monitoring unavailable · Android rejected the start"
            }
        }
    }
}
