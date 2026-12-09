package com.personal.sotwidget

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var host: LinearLayout
    private lateinit var navigation: LinearLayout
    private var renderedTab = -1
    private var pageGeneration = 0
    private val analyticsExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var analyticsJob: java.util.concurrent.Future<*>? = null
    private lateinit var status: TextView
    private lateinit var updateStatus: TextView
    private lateinit var updateNotes: TextView
    private lateinit var updateProgress: ProgressBar
    private lateinit var updateButton: TextView
    private var tab = 0
    private var requestedAppPackage: String? = null
    private lateinit var headline: TextView
    private lateinit var eyebrow: TextView
    private val settingsExpanded = mutableMapOf<String, Boolean>()
    private var updateCheckInFlight = false
    private var hasUpdateCheck = false
    private var lastUpdateCheckAt = 0L
    private var lastUpdateError: String? = null
    private var release: AppRelease? = null
    private var downloadId = -1L
    private var verifyingUpdate = false
    private var screenResumed = false
    private var sotReconciledAt = 0L
    private var cachedTodaySot = 0L
    private var cachedChargeSot = 0L
    private var cachedBootSot = 0L
    private var cachedChargeBoundary = 0L
    private var lastWidgetRefreshAt = 0L
    private val exportRequestCode = 7101
    private var previousInteractive: Boolean? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val interactiveNow = (getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive
            if (previousInteractive != interactiveNow) {
                // Reconcile at display-state transitions so an off-screen interval is never
                // accidentally counted as screen-on time when the display wakes.
                sotReconciledAt = 0L
                previousInteractive = interactiveNow
            }
            val battery = BatteryMonitor.read(this@MainActivity)
            ChargeTracker.syncChargingState(this@MainActivity, battery)
            refreshValues(battery)
            handler.postDelayed(this, 1_000L)
        }
    }
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                val battery = BatteryMonitor.read(this@MainActivity)
                ChargeTracker.sample(this@MainActivity, battery)
                refreshValues(battery)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        tab = intent.getIntExtra("open_tab", 0).coerceIn(0, 4)
        requestedAppPackage = if (tab == 1) intent.getStringExtra("open_app_package") else null
        buildShell()
        showTab()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("open_tab")) {
            tab = intent.getIntExtra("open_tab", 0).coerceIn(0, 4)
            requestedAppPackage = if (tab == 1) intent.getStringExtra("open_app_package") else null
            showTab()
        }
    }

    override fun onResume() {
        super.onResume()
        screenResumed = true
        DisplayRefreshPolicy.apply(this)
        previousInteractive = null
        sotReconciledAt = 0L
        ChargeTracker.syncChargingState(this)
        androidx.core.content.ContextCompat.registerReceiver(this, batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        handler.removeCallbacks(tick)
        handler.post(tick)
        WidgetUpdater.refresh(this)
        if (UpdateManager.savedTargetVersionCode(this) > 0 &&
            BuildConfig.VERSION_CODE >= UpdateManager.savedTargetVersionCode(this)) {
            UpdateManager.clearDownload(this)
        }
        if (tab == 4 && ::updateStatus.isInitialized) restoreUpdateState()
    }

    override fun onPause() {
        screenResumed = false
        DisplayRefreshPolicy.clear(this)
        handler.removeCallbacks(downloadPoll)
        handler.removeCallbacks(tick)
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && screenResumed) DisplayRefreshPolicy.apply(this)
    }

    override fun onDestroy() {
        analyticsJob?.cancel(true)
        analyticsExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun buildShell() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), 0, dp(18), 0)
            setBackgroundColor(Color.BLACK)
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(18), 0, dp(14)) }
        eyebrow = text("SOT  /  DEVICE INSIGHTS", 11, readableAccent(), true).apply { letterSpacing = 0.14f }
        header.addView(eyebrow)
        headline = text("Your screen time", 30, primary(), true).apply { setPadding(0, dp(7), 0, dp(5)) }
        header.addView(headline)
        status = text("Live device telemetry", 12, muted(), false)
        header.addView(status)
        root.addView(header)
        navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(5), dp(3), dp(5))
        }
        listOf("Overview", "Apps", "Charging", "Battery", "Settings").forEachIndexed { i, title ->
            val t = text(title, 11, muted(), true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(10), dp(2), dp(10))
                maxLines = 2
                isFocusable = true
                setOnClickListener { if (tab != i) { tab = i; showTab() } }
                tag = "tab_" + i
            }
            navigation.addView(t, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(2) })
        }
        val scroll = ScrollView(this).apply { clipToPadding = false }
        host = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(30)) }
        scroll.addView(host)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(navigation, params(0, 8))
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(18), bars.top + dp(5), dp(18), bars.bottom)
            insets
        }
        setContentView(root)
    }

    private fun showTab() {
        root.setBackgroundColor(themeColors().canvas)
        headline.text = listOf("Your screen time", "Your app usage", "Charging insights", "Battery health", "Make it yours")[tab]
        headline.setTextColor(primary())
        eyebrow.setTextColor(readableAccent())
        status.setTextColor(muted())
        window.statusBarColor = themeColors().canvas
        window.navigationBarColor = window.statusBarColor
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = isLight()
            isAppearanceLightNavigationBars = isLight()
        }
        host.animate().cancel()
        host.alpha = 1f
        host.translationY = 0f
        handler.removeCallbacks(downloadPoll)
        pageGeneration++
        analyticsJob?.cancel(true)
        host.removeAllViews()
        navigation.background = shape(panel(), 23, border())
        val tabs = navigation
        for (i in 0 until tabs.childCount) {
            val item = tabs.getChildAt(i) as TextView
            val active = i == tab
            item.setTextColor(if (active) Color.BLACK else if (isLight()) Color.DKGRAY else Color.LTGRAY)
            item.isSelected = active
            item.contentDescription = item.text.toString() + if (active) ", selected" else ""
            item.background = ripple(if (active) accent() else panel(), 17, if (active) accent() else panel())
        }
        when (tab) {
            1 -> appsPage()
            2 -> chargingPage()
            3 -> batteryPage()
            4 -> settingsPage()
            else -> overviewPage()
        }
        refreshValues()
        if (renderedTab != tab) {
            (host.parent as? ScrollView)?.scrollTo(0, 0)
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                host.alpha = 0f
                host.translationY = dp(8).toFloat()
                host.animate().alpha(1f).translationY(0f).setDuration(200L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
            renderedTab = tab
        }
    }

    private fun overviewPage() {
        val c = card()
        c.addView(text("TODAY  /  SCREEN TIME", 11, muted(), true).apply { letterSpacing = 0.12f })
        c.addView(text("—", 42, primary(), true).apply {
            tag = "sot_today"
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            setPadding(0, dp(14), 0, dp(4))
        })
        c.addView(text("Live screen-on time", 13, muted(), false))
        val goal = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        goal.addView(text("Daily goal · 8 hours", 12, muted(), true), LinearLayout.LayoutParams(0, -2, 1f))
        goal.addView(text("—", 13, readableAccent(), true).apply { tag = "sot_goal" })
        c.addView(goal, params(18, 8))
        c.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            tag = "sot_goal_progress"
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(accent())
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(border())
            contentDescription = "Daily screen-time goal progress"
        }, LinearLayout.LayoutParams(-1, dp(8)))
        separator(c)
        val periods = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        periods.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            metric(this, "—", "Since last charge", 18, readableAccent(), "sot_charge")
        }, LinearLayout.LayoutParams(0, -2, 1f))
        periods.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            metric(this, "—", "Since restart", 18, primary(), "sot_boot")
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(periods)
        host.addView(c, params(0, 14))
        val b = card()
        b.addView(text("POWER  /  LIVE SNAPSHOT", 11, muted(), true).apply { letterSpacing = 0.10f })
        metric(b, "—", "Battery-side charging power", 28, readableAccent(), "overview_power")
        val readings = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        readings.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            metric(this, "—", "Battery voltage", 20, primary(), "overview_voltage")
        }, LinearLayout.LayoutParams(0, -2, 1f))
        readings.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            metric(this, "—", "Battery level", 20, primary(), "overview_level")
        }, LinearLayout.LayoutParams(0, -2, 1f))
        b.addView(readings)
        host.addView(b, params(0, 14))
        val p = card()
        p.addView(text("SCREEN-TIME ACCESS", 10, muted(), true))
        p.addView(text(if (SotCalculator.hasUsageAccess(this)) "Usage Access is active" else "Usage Access is required for SOT tracking", 15, primary(), true))
        if (!SotCalculator.hasUsageAccess(this)) p.addView(action("Open Usage Access settings") {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }, params(10, 0))
        host.addView(p)
    }

    private fun appsPage() {
        if (!SotCalculator.hasUsageAccess(this)) {
            val missing = card()
            missing.addView(text("USAGE ACCESS REQUIRED", 11, muted(), true))
            missing.addView(text("Enable Usage Access to see weekly screen-time trends and app-wise usage.", 14, primary(), true))
            missing.addView(action("Open Usage Access settings") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, params(10, 0))
            host.addView(missing)
            return
        }
        val generation = pageGeneration
        val loading = card()
        loading.addView(text("Loading recorded usage…", 14, muted(), false))
        host.addView(loading, params(0, 12))
        val appContext = applicationContext
        analyticsJob = analyticsExecutor.submit {
            val result = runCatching { UsageAnalytics.weekly(appContext) to UsageAnalytics.topApps(appContext, 12) }
            if (Thread.currentThread().isInterrupted) return@submit
            runOnUiThread {
                if (isDestroyed || isFinishing || generation != pageGeneration || tab != 1) return@runOnUiThread
                host.removeView(loading)
                result.fold(
                    onSuccess = { (days, top) ->
                        renderAppsAnalytics(days, top)
                        val selectedPackage = requestedAppPackage
                        requestedAppPackage = null
                        // Only open a record verified against the freshly queried local usage list.
                        if (selectedPackage != null && screenResumed) {
                            top.firstOrNull { it.packageName == selectedPackage }?.let { showAppUsageDetails(it) }
                        }
                    },
                    onFailure = {
                        val error = card()
                        error.addView(text("Usage history unavailable", 15, primary(), true))
                        error.addView(text("Check Usage Access and try again.", 12, muted(), false))
                        error.addView(action("Retry") { showTab() }, params(10, 0))
                        host.addView(error)
                    }
                )
            }
        }
    }

    private fun renderAppsAnalytics(days: List<DailySot>, top: List<AppSot>) {
        val trend = card()
        trend.addView(text("LAST 7 DAYS", 10, muted(), true))
        val total = days.sumOf { it.millis }
        metric(trend, SotCalculator.formattedTime(total), "Total screen-on time this week", 27, accent(), null)
        if (days.isNotEmpty()) {
            trend.addView(InteractiveTrendView(this, days.map { day ->
                TrendPoint(day.label, day.millis.toFloat(), SotCalculator.formattedTime(day.millis),
                    "Recorded screen-on time")
            }, themeColors(), readableAccent()), params(10, 4))
        } else {
            trend.addView(text("No daily records are available.", 12, muted(), false))
        }
        trend.addView(text("Tap a day to inspect its recorded screen time. Today is a partial day.", 11, muted(), false), params(6, 0))
        host.addView(trend, params(0, 12))

        val apps = card()
        apps.addView(text("TOP APPS · 7 DAYS", 10, muted(), true))
        if (top.isEmpty()) apps.addView(text("No app usage records are available for this period yet.", 12, muted(), false))
        top.forEachIndexed { index, app ->
            apps.addView(appUsageRow(index + 1, app))
        }
        apps.addView(text("App totals come from Android UsageStats and may differ slightly from the phone's Digital Wellbeing totals.", 11, muted(), false).apply {
            setPadding(0, dp(8), 0, 0)
        })
        host.addView(apps)
    }

    private fun chargingPage() {
        val s = BatteryMonitor.read(this)
        val live = card()
        live.addView(text("LIVE CHARGING SESSION", 10, muted(), true))
        metric(live, "—", "Battery-side charging power", 34, accent(), "charge_power")
        metric(live, "—", "Battery voltage", 21, primary(), "charge_voltage")
        metric(live, "—", "Battery current", 18, primary(), "charge_current")
        metric(live, s.source, "Detected power source", 17, primary(), "charge_source")
        metric(live, "—", "Time in current session", 18, primary(), "charge_duration")
        host.addView(live, params(0, 12))
        val records = card()
        records.addView(text("PERSONAL RECORDS", 10, muted(), true))
        metric(records, "—", "Highest charging speed ever", 25, accent(), "peak_ever")
        metric(records, "—", "Peak speed this session", 20, primary(), "peak_session")
        metric(records, ChargeTracker.sessionCount(this).toString(), "Completed charge sessions", 18, primary(), null)
        metric(records, ChargeTracker.peakCharger(this), "Charger associated with all-time peak", 13, primary(), null)
        records.addView(text("Power is estimated at the battery from battery current × battery voltage, not measured at the charger plug. Peak values are sampled while the app or scheduled worker is active; brief peaks can be missed.", 11, muted(), false).apply { setPadding(0, dp(8), 0, 0) })
        host.addView(records, params(0, 12))
        val profiles = card()
        profiles.addView(text("LEARNED CHARGER PROFILES", 10, muted(), true))
        val known = ChargeTracker.chargerProfiles(this)
        known.firstOrNull()?.let { best ->
            profiles.addView(text("BEST OBSERVED: " + best.first + " · " +
                String.format(Locale.US, "%.1f W", best.second.second), 12, accent(), true).apply {
                setPadding(0, dp(8), 0, dp(4))
            })
        }
        if (known.isEmpty()) profiles.addView(text("Use your chargers and SOT Widget will learn their source and voltage fingerprints.", 12, muted(), false))
        known.take(6).forEach { item ->
            metric(profiles, String.format(Locale.US, "%.1f W", item.second.second),
                item.first + " · " + item.second.first + " sessions", 16, primary(), null)
        }
        profiles.addView(text("Android does not expose a reliable charger brand/model identifier to ordinary apps. These profiles are inferred from source type and observed electrical behaviour.", 11, muted(), false).apply { setPadding(0, dp(8), 0, 0) })
        host.addView(profiles, params(0, 12))
        val history = card()
        history.addView(text("RECENT CHARGING SESSIONS", 10, muted(), true))
        val sessions = ChargeTracker.sessions(this).filter { it.durationMs >= 60_000L && it.peakWatts > 0f }
        if (sessions.isEmpty()) history.addView(text("Completed charging sessions will appear here.", 12, muted(), false))
        val recentSessions = sessions.take(6)
        if (recentSessions.isNotEmpty()) {
            val dates = java.text.SimpleDateFormat("dd/MM", Locale.getDefault())
            history.addView(InteractiveTrendView(this, recentSessions.asReversed().map { session ->
                TrendPoint(dates.format(java.util.Date(session.startedAt)), session.peakWatts,
                    String.format(Locale.US, "%.1f W", session.peakWatts),
                    SotCalculator.formattedTime(session.durationMs) + " · " + session.startLevel + "% → " + session.endLevel + "%")
            }, themeColors(), readableAccent()), params(10, 6))
        }
        val maxPeak = (recentSessions.maxOfOrNull { it.peakWatts } ?: 1f).coerceAtLeast(1f)
        recentSessions.forEach { session ->
            val date = java.text.SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()).format(java.util.Date(session.startedAt))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(9), 0, dp(5))
            }
            row.addView(text(
                String.format(Locale.US, "%.1f W", session.peakWatts) + "   ·   " +
                    date + "   ·   " + session.startLevel + "% → " + session.endLevel + "%",
                12, primary(), true
            ))
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = (session.peakWatts / maxPeak * 100f).toInt().coerceIn(0, 100)
                progressTintList = android.content.res.ColorStateList.valueOf(accent())
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(border())
            }
            row.addView(bar, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(6) })
            row.addView(text(
                SotCalculator.formattedTime(session.durationMs) + " · " + session.charger,
                10, muted(), false
            ).apply { setPadding(0, dp(4), 0, 0) })
            history.addView(row)
        }
        if (recentSessions.isNotEmpty()) history.addView(text(
            "Bars compare recorded session peak battery-side power, not wall-charger output.",
            10, muted(), false
        ).apply { setPadding(0, dp(8), 0, 0) })
        host.addView(history)
    }

    private fun batteryPage() {
        val s = BatteryMonitor.read(this)
        val c = card()
        c.addView(text("BATTERY CONDITION", 10, muted(), true))
        metric(c, "—", "Current battery level", 34, accent(), "battery_level")
        metric(c, "—", "Health status reported by Android", 19, primary(), "battery_health")
        metric(c, "—", "Battery temperature", 19, primary(), "battery_temp")
        metric(c, "—", "Charging cycles (device-reported)", 19, primary(), "battery_cycles")
        metric(c, "—", "Estimated equivalent full cycles", 19, primary(), "battery_cycles_est")
        metric(c, "—", "Remaining charge counter", 19, primary(), "battery_counter")
        c.addView(text("Battery health percentage is not a standard public Android reading. Device-reported cycle count is shown when available. Otherwise, estimated equivalent cycles are calculated from accumulated battery percentage discharged (100% discharged = 1 cycle). This estimate is approximate and depends on background sampling.", 11, muted(), false).apply { setPadding(0, dp(10), 0, 0) })
        host.addView(c, params(0, 12))
        val note = card()
        note.addView(text("HOW TO READ THESE NUMBERS", 10, muted(), true))
        note.addView(text("• Health is a hardware-reported condition, not remaining capacity.\n• Device cycle count is hardware-reported; equivalent cycles are estimated from discharge.\n• Estimated cycles can undercount when Android restricts background sampling.\n• Charge counter is remaining charge, not rated design capacity.\n• Temperature is reported in degrees Celsius.", 12, primary(), false))
        host.addView(note, params(0, 12))

        val trend = card()
        trend.addView(text("BATTERY TREND · LAST 7 DAYS", 10, muted(), true))
        val samples = BatteryHistory.samples(this)
        if (samples.isEmpty()) {
            trend.addView(text("Battery trends will appear as the app and scheduled tracker collect samples.", 12, muted(), false)
                .apply { setPadding(0, dp(8), 0, 0) })
        } else {
            val labelFormat = java.text.SimpleDateFormat("EEE · dd MMM", Locale.getDefault())
            val calendar = java.util.Calendar.getInstance()
            val dayStarts = (6 downTo 0).map { offset ->
                (calendar.clone() as java.util.Calendar).apply {
                    add(java.util.Calendar.DAY_OF_YEAR, -offset)
                    set(java.util.Calendar.HOUR_OF_DAY, 0)
                    set(java.util.Calendar.MINUTE, 0)
                    set(java.util.Calendar.SECOND, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
            val dailyPoints = mutableListOf<TrendPoint>()
            dayStarts.forEach { dayStart ->
                val daySamples = samples.filter {
                    val sampleDay = java.util.Calendar.getInstance().apply { timeInMillis = it.timestamp }
                    sampleDay.set(java.util.Calendar.HOUR_OF_DAY, 0)
                    sampleDay.set(java.util.Calendar.MINUTE, 0)
                    sampleDay.set(java.util.Calendar.SECOND, 0)
                    sampleDay.set(java.util.Calendar.MILLISECOND, 0)
                    sampleDay.timeInMillis == dayStart
                }
                if (daySamples.isNotEmpty()) {
                    val first = daySamples.first()
                    val last = daySamples.last()
                    val temperatures = daySamples.map { it.temperatureC }.filter { it > 0f }
                    val temperatureText = if (temperatures.isNotEmpty())
                        String.format(Locale.US, "%.1f–%.1f°C", temperatures.minOrNull(), temperatures.maxOrNull())
                    else "Temperature unavailable"
                    dailyPoints.add(TrendPoint(
                        java.text.SimpleDateFormat("EEE", Locale.getDefault()).format(java.util.Date(dayStart)),
                        last.level.toFloat(), last.level.toString() + "%",
                        temperatureText + " · " + daySamples.size + " samples · Last recorded level"
                    ))
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, dp(9), 0, dp(4))
                    }
                    row.addView(text(
                        labelFormat.format(java.util.Date(dayStart)) + "   ·   " +
                            first.level + "% → " + last.level + "%",
                        12, primary(), true
                    ))
                    val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                        max = 100
                        progress = last.level.coerceIn(0, 100)
                        progressTintList = android.content.res.ColorStateList.valueOf(accent())
                        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(border())
                    }
                    row.addView(bar, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(6) })
                    row.addView(text(
                        temperatureText + " · " + daySamples.size + " samples",
                        10, muted(), false
                    ).apply { setPadding(0, dp(4), 0, 0) })
                    trend.addView(row)
                } else {
                    dailyPoints.add(TrendPoint(
                        java.text.SimpleDateFormat("EEE", Locale.getDefault()).format(java.util.Date(dayStart)),
                        null, "No samples", "No battery reading recorded for this day"
                    ))
                }
            }
            trend.addView(InteractiveTrendView(this, dailyPoints, themeColors(), readableAccent(), 100f),
                1, params(10, 8))
            trend.addView(text(
                "Trends use periodic device readings. Gaps can occur when Android limits background work.",
                10, muted(), false
            ).apply { setPadding(0, dp(8), 0, 0) })
        }
        host.addView(trend)
    }

    private fun settingsPage() {
        val tracking = settingsSection("SCREEN-TIME TRACKING", true) { body ->
            option(body, "Since midnight", WidgetPreferences.SINCE_MIDNIGHT)
            option(body, "Since phone restart", WidgetPreferences.SINCE_RESTART)
            option(body, "Since last charge", WidgetPreferences.SINCE_FULL_CHARGE)
            body.addView(text("A charge period ends as soon as charging stops or the cable is disconnected. Even a brief top-up starts a fresh period.", 11, muted(), false).apply {
                setPadding(dp(4), dp(8), dp(4), 0)
            })
        }
        host.addView(tracking, params(0, 10))

        val appearance = settingsSection("APP & WIDGET APPEARANCE", false) { body ->
            body.addView(text("GLOBAL DEFAULTS", 10, muted(), true).apply { setPadding(dp(4), 0, 0, dp(5)) })
            SotTheme.choices.forEach {
                settingChoice(body, it.first, WidgetPreferences.theme(this) == it.second) {
                    WidgetPreferences.setTheme(this, it.second); WidgetUpdater.refresh(this); showTab()
                }
            }
            separator(body)
            body.addView(text("ACCENT COLOUR", 10, muted(), true))
            listOf("Electric Cyan" to WidgetPreferences.ACCENT_CYAN, "Emerald" to WidgetPreferences.ACCENT_EMERALD,
                "Violet" to WidgetPreferences.ACCENT_VIOLET, "Amber" to WidgetPreferences.ACCENT_AMBER).forEach {
                settingChoice(body, it.first, WidgetPreferences.accent(this) == it.second) {
                    WidgetPreferences.setAccent(this, it.second); WidgetUpdater.refresh(this); showTab()
                }
            }
            separator(body)
            body.addView(text("WIDGET CORNERS", 10, muted(), true))
            listOf("Soft" to WidgetPreferences.CORNER_SOFT, "Rounded" to WidgetPreferences.CORNER_ROUNDED, "Pill" to WidgetPreferences.CORNER_PILL).forEach {
                settingChoice(body, it.first, WidgetPreferences.corner(this) == it.second) {
                    WidgetPreferences.setCorner(this, it.second); WidgetUpdater.refresh(this); showTab()
                }
            }
            body.addView(text("These are defaults for new and uncustomised widgets. Long-press a widget and open its settings to override theme, colour, corners, opacity and tracking period individually.", 11, muted(), false).apply {
                setPadding(dp(4), dp(9), dp(4), 0)
            })
        }
        host.addView(appearance, params(0, 10))

        val displaySettings = settingsSection("DISPLAY & MOTION", false) { body ->
            val highest = DisplayRefreshPolicy.prefersHighest(this)
            settingChoice(body, "Highest available refresh rate", highest) {
                DisplayRefreshPolicy.setPrefersHighest(this, true)
                DisplayRefreshPolicy.apply(this)
                showTab()
            }
            settingChoice(body, "System adaptive refresh rate", !highest) {
                DisplayRefreshPolicy.setPrefersHighest(this, false)
                DisplayRefreshPolicy.apply(this)
                showTab()
            }
            val info = DisplayRefreshPolicy.snapshot(this)
            body.addView(text("Reported display rate: " + info.currentLabel +
                " · Highest reported at current resolution: " + info.maximumLabel, 12, primary(), false), params(10, 4))
            body.addView(text("Android and the phone manufacturer control the final refresh rate. Battery saver, thermal limits and per-app display settings may override requests. Animations follow the system motion preference.", 11, muted(), false))
        }
        host.addView(displaySettings, params(0, 10))

        val permissions = settingsSection("PERMISSIONS & ACCESS", false) { body ->
            body.addView(action("Open Usage Access settings") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, params(8, 0))
            if (BuildConfig.BUILD_TYPE == "launcherPreview") return@settingsSection
            body.addView(action("Allow app updates to be installed") {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + packageName)))
            }, params(8, 0))
            body.addView(text("Usage Access is required for screen-time statistics. Install permission is needed only when applying an in-app update.", 11, muted(), false).apply {
                setPadding(dp(4), dp(8), dp(4), 0)
            })
        }
        host.addView(permissions, params(0, 10))

        val data = settingsSection("DATA & PRIVACY", false) { body ->
            body.addView(text("Take a portable copy of your screen-time and charging history. The CSV is created locally and saved only to the location you choose.", 12, muted(), false).apply {
                setPadding(dp(4), 0, dp(4), dp(9))
            })
            body.addView(action("Export data as CSV") { exportData() })
        }
        host.addView(data, params(0, 10))

        if (BuildConfig.BUILD_TYPE == "launcherPreview") return
        val updates = settingsSection("SOFTWARE UPDATES", true) { body ->
            updateStatus = text("Checking GitHub Releases…", 15, primary(), true)
            updateNotes = text("Signed updates are verified before Android's installer opens.", 11, muted(), false)
            updateProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }
            updateButton = action("Check for updates") { updateButtonPressed() }
            body.addView(updateStatus)
            body.addView(updateNotes, params(5, 8))
            body.addView(updateProgress, params(0, 8))
            body.addView(updateButton)
        }
        host.addView(updates)
        restoreUpdateState()
    }

    private fun settingsSection(title: String, expanded: Boolean, content: (LinearLayout) -> Unit): LinearLayout {
        val section = card()
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(2), dp(2), dp(2), dp(8))
        }
        val heading = text(title, 10, muted(), true)
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        val currentExpanded = settingsExpanded.getOrPut(title) { expanded }
        val indicator = text(if (currentExpanded) "−" else "+", 20, accent(), true).apply { gravity = Gravity.CENTER }
        header.addView(indicator, LinearLayout.LayoutParams(dp(28), dp(28)))
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content(body)
        body.visibility = if (currentExpanded) View.VISIBLE else View.GONE
        header.setOnClickListener {
            val show = body.visibility != View.VISIBLE
            settingsExpanded[title] = show
            body.visibility = if (show) View.VISIBLE else View.GONE
            indicator.text = if (show) "−" else "+"
        }
        section.addView(header)
        section.addView(body)
        return section
    }

    private fun option(parent: LinearLayout, title: String, mode: Int) {
        settingChoice(parent, title, WidgetPreferences.trackingMode(this) == mode) {
            WidgetPreferences.setTrackingMode(this, mode); WidgetUpdater.refresh(this); showTab()
        }
    }

    private fun settingChoice(parent: LinearLayout, title: String, selected: Boolean, action: () -> Unit) {
        parent.addView(text((if (selected) "●  " else "○  ") + title, 13,
            if (selected) accent() else primary(), true).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = shape(if (selected) 0x2222D3E8 else panel(), 12, border())
            setOnClickListener { action() }
        }, params(6, 0))
    }

    private fun updateButtonPressed() {
        if (verifyingUpdate || updateCheckInFlight) return
        val id = UpdateManager.savedDownloadId(this)
        val state = if (id > 0L) UpdateManager.downloadState(this, id) else null
        when {
            state?.status == DownloadManager.STATUS_SUCCESSFUL -> installUpdate(id)
            UpdateManager.isActiveDownload(state?.status) -> restoreUpdateState()
            else -> {
                if (id > 0L) UpdateManager.clearDownload(this)
                if (release != null) downloadUpdate() else checkUpdates(true)
            }
        }
    }

    private fun renderUpdateCheckResult() {
        if (!::updateStatus.isInitialized || tab != 4 || verifyingUpdate) return
        if (UpdateManager.savedDownloadId(this) > 0L) {
            restoreUpdateState()
            return
        }
        updateProgress.visibility = View.GONE
        updateButton.isEnabled = true
        val error = lastUpdateError
        val found = release
        when {
            error != null -> {
                updateStatus.text = "Update check failed"
                updateNotes.text = error
                updateButton.text = "Try again"
            }
            found == null -> {
                updateStatus.text = "You're up to date · " + BuildConfig.VERSION_NAME
                updateNotes.text = "No newer signed release is available."
                updateButton.text = "Check again"
            }
            else -> {
                updateStatus.text = "Version " + found.versionName + " is ready"
                updateNotes.text = android.text.format.Formatter.formatShortFileSize(this, found.sizeBytes) +
                    " · " + cleanReleaseNotes(found.notes).take(350)
                updateButton.text = "Download update"
            }
        }
    }

    private fun cleanReleaseNotes(markdown: String): String {
        return markdown
            .replace(Regex("\\[([^\\]]+)\\]\\((https?://[^)]+)\\)"), "$1")
            .replace(Regex("(?m)^#{1,6}\\s*"), "")
            .replace(Regex("[*_~\\x60]"), "")
            .replace(Regex("(?m)^\\s*[-+]\\s+"), "• ")
            .trim()
    }

    private fun checkUpdates(show: Boolean) {
        if (!::updateStatus.isInitialized) return
        val now = System.currentTimeMillis()
        if (updateCheckInFlight) return
        if (!show && hasUpdateCheck && now - lastUpdateCheckAt < 5 * 60_000L) {
            renderUpdateCheckResult()
            return
        }
        if (show) updateStatus.text = "Checking latest signed release…"
        updateCheckInFlight = true
        updateButton.isEnabled = false
        UpdateManager.checkLatest(this) { found, error ->
            runOnUiThread {
                updateCheckInFlight = false
                hasUpdateCheck = true
                lastUpdateCheckAt = System.currentTimeMillis()
                lastUpdateError = error
                release = found
                renderUpdateCheckResult()
            }
        }
    }

    private fun downloadUpdate() {
        val found = release ?: return checkUpdates(true)
        try {
            downloadId = UpdateManager.enqueueDownload(this, found)
            updateStatus.text = "Downloading " + found.versionName
            updateButton.text = "Downloading…"; updateButton.isEnabled = false
            updateProgress.visibility = View.VISIBLE
            scheduleDownloadPoll()
        } catch (e: Exception) {
            updateStatus.text = "Download could not start"; updateNotes.text = e.message ?: "Try again."
            updateButton.text = "Try again"; updateButton.isEnabled = true
        }
    }

    private fun scheduleDownloadPoll() {
        handler.removeCallbacks(downloadPoll)
        if (screenResumed && tab == 4 && !verifyingUpdate) handler.post(downloadPoll)
    }

    private val downloadPoll = object : Runnable {
        override fun run() {
            if (!screenResumed || tab != 4 || downloadId <= 0L || !::updateStatus.isInitialized) return
            val state = UpdateManager.downloadState(this@MainActivity, downloadId)
            if (UpdateManager.isActiveDownload(state?.status)) {
                updateProgress.visibility = View.VISIBLE
                updateProgress.isIndeterminate = (state?.totalBytes ?: 0L) <= 0L
                updateProgress.progress = state?.progress ?: 0
                updateStatus.text = if (state?.status == DownloadManager.STATUS_RUNNING)
                    "Downloading update · " + state.progress + "%" else "Waiting for network…"
                handler.postDelayed(this, 700L)
            } else {
                downloadId = -1L
                restoreUpdateState()
            }
        }
    }

    private fun restoreUpdateState() {
        if (!::updateStatus.isInitialized || tab != 4 || BuildConfig.BUILD_TYPE == "launcherPreview") return
        if (verifyingUpdate) {
            updateStatus.text = "Verifying downloaded update…"
            updateButton.isEnabled = false
            return
        }
        val id = UpdateManager.savedDownloadId(this)
        val state = if (id > 0L) UpdateManager.downloadState(this, id) else null
        when {
            state?.status == DownloadManager.STATUS_SUCCESSFUL -> {
                updateStatus.text = "Downloaded update is ready"
                updateNotes.text = "The APK checksum, version and signing identity will be verified before installation."
                updateProgress.visibility = View.GONE
                updateButton.text = if (packageManager.canRequestPackageInstalls()) "Install update" else "Allow installation"
                updateButton.isEnabled = true
            }
            UpdateManager.isActiveDownload(state?.status) -> {
                downloadId = id
                updateProgress.visibility = View.VISIBLE
                updateProgress.isIndeterminate = (state?.totalBytes ?: 0L) <= 0L
                updateProgress.progress = state?.progress ?: 0
                updateStatus.text = if (state?.status == DownloadManager.STATUS_RUNNING)
                    "Downloading update · " + state.progress + "%" else "Waiting for network…"
                updateButton.text = "Downloading…"
                updateButton.isEnabled = false
                scheduleDownloadPoll()
            }
            id > 0L -> {
                UpdateManager.clearDownload(this)
                updateProgress.visibility = View.GONE
                updateStatus.text = "Download interrupted or unavailable"
                updateNotes.text = "Check your connection and retry. No update was installed."
                updateButton.text = if (release == null) "Check for updates" else "Download again"
                updateButton.isEnabled = true
            }
            else -> {
                updateProgress.visibility = View.GONE
                if (updateCheckInFlight) {
                    updateStatus.text = "Checking latest signed release…"
                    updateButton.isEnabled = false
                } else if (hasUpdateCheck) renderUpdateCheckResult() else checkUpdates(false)
            }
        }
    }

    private fun installUpdate(id: Long) {
        if (verifyingUpdate || id != UpdateManager.savedDownloadId(this)) return
        if (!packageManager.canRequestPackageInstalls()) {
            updateStatus.text = "Allow SOT Widget to install its update"
            updateNotes.text = "Enable installation from this source in Android settings, then return and tap Install update."
            updateButton.text = "Grant install permission"
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + packageName)))
            } catch (e: Exception) {
                updateNotes.text = e.message ?: "Open Android's Install unknown apps settings."
            }
            return
        }
        verifyingUpdate = true
        updateButton.isEnabled = false
        updateStatus.text = "Verifying APK checksum…"
        Thread {
            val valid = UpdateManager.verifyDownloadedApk(this, id)
            val metadataError = if (valid) UpdateManager.verifyDownloadedApkMetadata(this) else null
            runOnUiThread {
                verifyingUpdate = false
                if (!valid || metadataError != null) {
                    UpdateManager.clearDownload(this)
                    if (!isFinishing && !isDestroyed && tab == 4) {
                        updateStatus.text = "APK verification failed"
                        updateNotes.text = metadataError ?: "The checksum did not match. The package was not installed."
                        updateButton.text = "Download again"
                        updateButton.isEnabled = true
                    }
                    return@runOnUiThread
                }
                // Never launch the installer over another app or after the user has navigated away.
                if (!screenResumed || isFinishing || isDestroyed || tab != 4) return@runOnUiThread
                try {
                    UpdateManager.launchInstaller(this, id)
                    updateStatus.text = "Confirm the update in Android's installer"
                    updateButton.text = "Install update"
                } catch (e: Exception) {
                    updateStatus.text = "Could not open installer"
                    updateNotes.text = e.message ?: "Try again."
                }
                updateButton.isEnabled = true
            }
        }.start()
    }

    private fun exportData() {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(java.util.Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, "sot-widget-export-$stamp.csv")
        }
        try {
            startActivityForResult(intent, exportRequestCode)
        } catch (e: Exception) {
            Toast.makeText(this, "Unable to open file picker: " + (e.message ?: "unknown error"), Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Android API; retained for document-picker compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != exportRequestCode || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        Thread {
            try {
                val snapshot = BatteryMonitor.read(this)
                val rows = mutableListOf<Array<String>>()
                fun add(section: String, date: String, item: String, value: String, details: String = "") {
                    rows.add(arrayOf(section, date, item, value, details))
                }
                val exportedAt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(java.util.Date())
                add("Export", exportedAt, "App version", BuildConfig.VERSION_NAME, "Generated on this device")
                UsageAnalytics.weekly(this).forEach { day ->
                    add("Screen time", day.label, "Daily total", SotCalculator.formattedTime(day.millis))
                }
                UsageAnalytics.topApps(this, 50).forEach { app ->
                    add("App usage · last 7 days", "", app.name, SotCalculator.formattedTime(app.millis), app.packageName)
                }
                val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                ChargeTracker.sessions(this).forEach { session ->
                    add("Charging session", dateFormat.format(java.util.Date(session.startedAt)), "Peak battery-side power",
                        String.format(Locale.US, "%.2f W", session.peakWatts),
                        "Duration=" + SotCalculator.formattedTime(session.durationMs) + "; charger=" + session.charger +
                            "; start=" + session.startLevel + "%; end=" + session.endLevel + "%")
                }
                ChargeTracker.chargerProfiles(this).forEach { profile ->
                    add("Charger profile", "", profile.first, String.format(Locale.US, "%.2f W", profile.second.second),
                        "Sessions=" + profile.second.first)
                }
                add("Battery", exportedAt, "Level", if (snapshot.level >= 0) snapshot.level.toString() + "%" else "Unavailable")
                add("Battery", exportedAt, "Health state", BatteryMonitor.healthLabel(snapshot.health))
                add("Battery", exportedAt, "Temperature", String.format(Locale.US, "%.1f °C", snapshot.temperatureC))
                add("Battery", exportedAt, "Voltage", String.format(Locale.US, "%.3f V", snapshot.voltageV))
                add("Battery", exportedAt, "Current", if (snapshot.currentUa == -1) "Unavailable" else String.format(Locale.US, "%.0f mA", snapshot.currentMa))
                add("Battery", exportedAt, "Hardware cycle count", if (snapshot.cycleCount >= 0) snapshot.cycleCount.toString() else "Not exposed")
                add("Battery", exportedAt, "Estimated equivalent cycles", String.format(Locale.US, "%.2f", ChargeTracker.estimatedEquivalentCycles(this)))
                BatteryHistory.samples(this).forEach { sample ->
                    add("Battery history", dateFormat.format(java.util.Date(sample.timestamp)), "Battery level",
                        sample.level.toString() + "%",
                        String.format(Locale.US, "Temperature=%.1f°C; Voltage=%.3fV; Current=%.0fmA; Power=%.2fW; Source=%s",
                            sample.temperatureC, sample.voltageV, sample.currentMa, sample.powerW, sample.source))
                }
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                    writer.appendLine("Section,Date,Metric,Value,Details")
                    rows.forEach { row -> writer.appendLine(row.joinToString(",") { csvEscape(it) }) }
                } ?: throw IllegalStateException("Could not open the selected file")
                runOnUiThread {
                    Toast.makeText(this, "SOT Widget data exported successfully", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Export failed: " + (e.message ?: "unknown error"), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun csvEscape(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""

    private fun refreshValues(b: BatterySnapshot = BatteryMonitor.read(this)) {
        if (!::host.isInitialized) return
        status.text = (if (b.plugged != 0) "● " + b.source + " connected" else "○ On battery") +
            "   ·   " + if (b.level >= 0) b.level.toString() + "%" else "Level unavailable"
        val allowed = SotCalculator.hasUsageAccess(this)
        val now = System.currentTimeMillis()
        if (now - lastWidgetRefreshAt >= 30_000L) {
            lastWidgetRefreshAt = now
            WidgetUpdater.refresh(this)
        }
        val chargeBoundary = ChargeTracker.lastChargeEndedAt(this)
        if (chargeBoundary != cachedChargeBoundary) {
            cachedChargeBoundary = chargeBoundary
            sotReconciledAt = 0L
        }
        if (allowed && (sotReconciledAt == 0L || now - sotReconciledAt >= 30_000L)) {
            cachedTodaySot = SotCalculator.currentMillis(this, WidgetPreferences.SINCE_MIDNIGHT)
            cachedChargeSot = if (ChargeTracker.lastChargeEndedAt(this) > 0L)
                SotCalculator.currentMillis(this, WidgetPreferences.SINCE_FULL_CHARGE) else 0L
            cachedBootSot = SotCalculator.currentMillis(this, WidgetPreferences.SINCE_RESTART)
            sotReconciledAt = now
        } else if (!allowed) {
            sotReconciledAt = 0L
        }
        val liveDelta = if (allowed && (getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive)
            (now - sotReconciledAt).coerceAtLeast(0L) else 0L
        put("sot_today", if (allowed) duration(cachedTodaySot + liveDelta) else "Access needed")
        put("sot_charge", if (allowed && ChargeTracker.lastChargeEndedAt(this) > 0L)
            duration(cachedChargeSot + liveDelta) else "—")
        put("sot_boot", if (allowed) duration(cachedBootSot + liveDelta) else "Access needed")
        val goalPercent = if (allowed) ((cachedTodaySot + liveDelta) / (8f * 60f * 60f * 1000f) * 100f).coerceIn(0f, 100f) else 0f
        put("sot_goal", if (allowed) String.format(Locale.US, "%.0f%%", goalPercent) else "—")
        host.findViewWithTag<ProgressBar>("sot_goal_progress")?.apply {
            val next = goalPercent.toInt()
            if (progress != next) setProgress(next, android.animation.ValueAnimator.areAnimatorsEnabled())
            contentDescription = if (allowed) "Daily screen-time goal: ${next} percent" else "Daily screen-time goal: usage access needed"
        }
        put("overview_power", chargePower(b)); put("overview_voltage", String.format(Locale.US, "%.2f V", b.voltageV))
        put("overview_level", if (b.level >= 0) b.level.toString() + "%" else "—")
        put("charge_power", chargePower(b)); put("charge_voltage", String.format(Locale.US, "%.2f V", b.voltageV))
        put("charge_current", if (b.currentUa == -1) "Unavailable" else String.format(Locale.US, "%.0f mA", b.currentMa))
        put("charge_source", b.source)
        val start = ChargeTracker.sessionStart(this)
        put("charge_duration", if (start > 0L) duration(System.currentTimeMillis() - start) else "No active session")
        put("peak_ever", String.format(Locale.US, "%.1f W", ChargeTracker.peakEver(this)))
        put("peak_session", String.format(Locale.US, "%.1f W", ChargeTracker.currentSessionPeak(this)))
        put("battery_level", if (b.level >= 0) b.level.toString() + "%" else "—")
        put("battery_health", BatteryMonitor.healthLabel(b.health))
        put("battery_temp", String.format(Locale.US, "%.1f °C", b.temperatureC))
        put("battery_cycles", if (b.cycleCount >= 0) b.cycleCount.toString() else "Not exposed")
        put("battery_cycles_est", String.format(Locale.US, "%.2f", ChargeTracker.estimatedEquivalentCycles(this)) + " cycles")
        put("battery_counter", if (b.chargeCounterUah > 0) String.format(Locale.US, "%.0f mAh", b.chargeCounterUah / 1000f) else "Not exposed")
    }

    private fun appUsageRow(rank: Int, app: AppSot): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val icon = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = app.name
            try {
                val info = packageManager.getApplicationInfo(app.packageName, 0)
                setImageDrawable(packageManager.getApplicationIcon(info))
            } catch (_: Exception) {
                setImageResource(android.R.drawable.sym_def_app_icon)
            }
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(38), dp(38)))
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        details.addView(text("$rank.  ${app.name}", 13, primary(), true))
        details.addView(text(app.packageName, 10, muted(), false).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(text(SotCalculator.formattedTime(app.millis), 12, accent(), true))
        row.isClickable = true
        row.isFocusable = true
        row.setOnClickListener { showAppUsageDetails(app) }
        return row
    }

    private fun showAppUsageDetails(app: AppSot) {
        val dialogContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val icon = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            try {
                val info = packageManager.getApplicationInfo(app.packageName, 0)
                setImageDrawable(packageManager.getApplicationIcon(info))
            } catch (_: Exception) {
                setImageResource(android.R.drawable.sym_def_app_icon)
            }
        }
        heading.addView(icon, LinearLayout.LayoutParams(dp(42), dp(42)))
        val title = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        title.addView(text(app.name, 16, primary(), true))
        title.addView(text(app.packageName, 10, muted(), false))
        heading.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        dialogContent.addView(heading)
        dialogContent.addView(text(SotCalculator.formattedTime(app.millis), 27, accent(), true).apply {
            setPadding(0, dp(14), 0, dp(3))
        })
        dialogContent.addView(text("TOTAL USAGE · LAST 7 DAYS", 10, muted(), true))
        val loading = text("Loading daily usage…", 12, muted(), false)
        dialogContent.addView(loading, params(10, 8))
        val dialog = android.app.AlertDialog.Builder(this)
            .setView(dialogContent)
            .setPositiveButton("App info") { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + app.packageName)))
            }
            .setNegativeButton("Close", null)
            .show()
        val context = applicationContext
        val job = analyticsExecutor.submit {
            val result = runCatching { UsageAnalytics.dailyAppUsage(context, app.packageName) }
            if (Thread.currentThread().isInterrupted) return@submit
            runOnUiThread {
                if (isDestroyed || isFinishing || !dialog.isShowing) return@runOnUiThread
                val daily = result.getOrNull()
                if (daily.isNullOrEmpty()) {
                    loading.text = "No daily usage records available."
                } else {
                    dialogContent.removeView(loading)
                    dialogContent.addView(InteractiveTrendView(this, daily.map { day ->
                        TrendPoint(day.label, day.millis.toFloat(), SotCalculator.formattedTime(day.millis), "Recorded foreground app usage")
                    }, themeColors(), readableAccent()), params(10, 8))
                }
            }
        }
        dialog.setOnDismissListener { job.cancel(true) }
    }

    private fun put(tag: String, value: String) {
        host.findViewWithTag<TextView>(tag)?.let { if (it.text.toString() != value) it.text = value }
    }
    private fun metric(parent: LinearLayout, value: String, caption: String, size: Int, color: Int, tag: String?) {
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(9), 0, dp(4)) }
        val v = text(value, size, color, true); if (tag != null) v.tag = tag
        column.addView(v); column.addView(text(caption, 11, muted(), false)); parent.addView(column)
    }
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(15), dp(16), dp(15))
        background = if (WidgetPreferences.theme(this@MainActivity) == WidgetPreferences.LIQUID_GLASS) {
            android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF202E3C.toInt(), 0xFF0D141D.toInt())
            ).apply { cornerRadius = dp(21).toFloat(); setStroke(dp(1), 0x66FFFFFF) }
        } else if (WidgetPreferences.theme(this@MainActivity) == WidgetPreferences.LUMINOUS) {
            android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF25203C.toInt(), panel())).apply { cornerRadius = dp(21).toFloat(); setStroke(dp(1), border()) }
        } else shape(panel(), if (WidgetPreferences.theme(this@MainActivity) == WidgetPreferences.NEO_PIXEL) 12 else 21, border())
    }
    private fun text(value: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = value; textSize = size.toFloat(); includeFontPadding = false
        setTextColor(if (color == Color.WHITE && isLight()) Color.rgb(15, 23, 42) else if (color == accent() && isLight()) readableAccent() else color)
        if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
    }
    private fun action(title: String, click: () -> Unit) = text(title, 13, Color.BLACK, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(12), dp(13), dp(12), dp(13))
        background = ripple(accent(), 15, accent()); minimumHeight = dp(48); isFocusable = true; setOnClickListener { click() }
    }
    private fun separator(parent: LinearLayout) {
        parent.addView(View(this).apply { setBackgroundColor(border()) }, LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(10); bottomMargin = dp(9)
        })
    }
    private fun shape(color: Int, radius: Int, stroke: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), stroke)
    }
    private fun ripple(color: Int, radius: Int, stroke: Int) = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(if (isLight()) 0x22000000 else 0x33FFFFFF),
        shape(color, radius, stroke), null
    )
    private fun readableAccent(): Int = SotTheme.readableAccent(WidgetPreferences.theme(this), WidgetPreferences.accent(this))
    private fun params(top: Int = 0, bottom: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = dp(top); bottomMargin = dp(bottom)
    }
    private fun isLight() = WidgetPreferences.theme(this) == WidgetPreferences.LIGHT
    private fun themeColors() = SotTheme.colors(WidgetPreferences.theme(this))
    private fun panel() = themeColors().panel
    private fun border() = themeColors().border
    private fun primary() = themeColors().primary
    private fun muted() = themeColors().secondary
    private fun accent() = SotTheme.accent(WidgetPreferences.accent(this))
    private fun chargePower(b: BatterySnapshot) = if (b.plugged == 0) "Not charging" else if (b.currentUa == -1) "Unavailable" else String.format(Locale.US, "%.1f W", b.powerW)
    private fun duration(ms: Long): String {
        val s = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600L, (s / 60L) % 60L, s % 60L)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
