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
    private lateinit var navigation: GlassNavigation
    private var chargingDialog: android.app.Dialog? = null
    private var pendingChargingShowcase: ChargingStyle? = null
    private var chargingFullVisual: ChargingVisual? = null
    private var chargingFullStatus: TextView? = null
    private var renderedTab = -1
    private var previousPalette: Pair<Int, Int>? = null
    private var paletteAnimator: android.animation.ValueAnimator? = null
    private var pendingOrigin: android.graphics.Rect? = null
    private var connectedTarget: View? = null
    private val expandedBatterySections = mutableSetOf<String>()
    private var pageGeneration = 0
    private val analyticsExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var analyticsJob: java.util.concurrent.Future<*>? = null
    private lateinit var status: TextView
    private lateinit var updateStatus: TextView
    private lateinit var updateNotes: TextView
    private lateinit var updateProgress: ProgressBar
    private lateinit var updateButton: TextView
    private lateinit var updateCancel: TextView
    private var tab = 0
    private var glassPeriod = WidgetPreferences.SINCE_MIDNIGHT
    private var glassExpanded = false
    private val chargeEvents = ChargingEvents()
    private var chargeSounds: ChargingSounds? = null
    private var activeShowcaseStyle: ChargingStyle? = null
    private var lastRenderDiagnostic: RenderDiagnostics.Result? = null
    private var requestedAppPackage: String? = null
    private var usageRange = AnalyticsRange.recent(7)
    private var batteryRange = AnalyticsRange.recent(7)
    private var chargeRange = AnalyticsRange.recent(30)
    private var batteryMetric = "Level"
    private var chargeSource = "All"
    private var appSort = "Most used"
    private var appCategory = "All"
    private var appSearch = ""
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
    private var updateInstallEpoch = 0L
    private var screenResumed = false
    private var sotReconciledAt = 0L
    private var cachedTodaySot = ScreenTimeReading()
    private var cachedChargeSot = ScreenTimeReading()
    private var cachedBootSot = ScreenTimeReading()
    private var cachedDayStart = 0L
    private var sotReconciledWallAt = 0L
    private var cachedChargeBoundary = 0L
    private var lastWidgetRefreshAt = 0L
    private var lastDisplayPolicyAt = 0L
    private var lastWidgetChargeKey: ChargeObservationWindow.PresentationKey? = null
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
        tab = (savedInstanceState?.getInt("selected_tab") ?: intent.getIntExtra("open_tab", 0)).coerceIn(0, 4)
        readChargingShowcase(intent)
        requestedAppPackage = if (tab == 1) intent.getStringExtra("open_app_package") else null
        buildShell()
        showTab()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("selected_tab", tab)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("open_tab")) {
            tab = intent.getIntExtra("open_tab", 0).coerceIn(0, 4)
            chargingDialog?.dismiss()
            readChargingShowcase(intent)
            requestedAppPackage = if (tab == 1) intent.getStringExtra("open_app_package") else null
            if (requestedAppPackage != null) { usageRange = AnalyticsRange.recent(7); appCategory = "All"; appSearch = "" }
            showTab()
            openPendingChargingShowcase()
        }
    }

    private fun readChargingShowcase(intent: Intent) {
        pendingChargingShowcase = if (tab == 2) ChargingStyle.values().firstOrNull {
            it.name == intent.getStringExtra("charging_showcase_style")
        } else null
        intent.removeExtra("charging_showcase_style")
    }

    private fun openPendingChargingShowcase() {
        if (!screenResumed || tab != 2) return
        val style = pendingChargingShowcase ?: return
        pendingChargingShowcase = null
        openChargingDisplay(style)
    }

    override fun onResume() {
        super.onResume()
        screenResumed = true
        chargeEvents.reset(ChargeTracker.presentationSnapshot(this, BatteryMonitor.read(this)))
        if (ChargingExperience.soundEnabled(this)) chargeSounds = runCatching { ChargingSounds(this) }.getOrNull()
        DisplayRefreshPolicy.apply(this)
        lastDisplayPolicyAt=android.os.SystemClock.elapsedRealtime()
        previousInteractive = null
        sotReconciledAt = 0L
        ChargeTracker.syncChargingState(this)
        androidx.core.content.ContextCompat.registerReceiver(this, batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        handler.removeCallbacks(tick)
        handler.post(tick)
        WidgetUpdater.schedule(this)
        WidgetUpdater.requestRefresh(this)
        UpdateManager.clearInstalledDownload(this)
        if (tab == 4 && ::updateStatus.isInitialized) restoreUpdateState()
        openPendingChargingShowcase()
    }

    override fun onPause() {
        screenResumed = false
        updateInstallEpoch++
        paletteAnimator?.end(); paletteAnimator = null
        connectedTarget?.let { MotionPolicy.reset(it) }; connectedTarget = null
        if (::host.isInitialized) android.transition.TransitionManager.endTransitions(host)
        chargingDialog?.dismiss()
        if (::navigation.isInitialized) navigation.finishMotion()
        chargeSounds?.close(); chargeSounds = null
        if (::host.isInitialized) {
            host.findViewWithTag<ChargingVisual>("charge_visual")?.setForeground(false)
            host.findViewWithTag<ChargingVisual>("charge_style_preview")?.setForeground(false)
        }
        if (::host.isInitialized) host.findViewWithTag<LiquidTimeCapsule>("glass_capsule")?.finishMotion()
        DisplayRefreshPolicy.clear(this)
        handler.removeCallbacks(downloadPoll)
        handler.removeCallbacks(tick)
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && verifyingUpdate) updateInstallEpoch++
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
        navigation = GlassNavigation(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(5), dp(3), dp(5))
        }
        listOf("Overview", "Apps", "Charging", "Battery", "Settings").forEachIndexed { i, title ->
            val t = text(title, 11, muted(), true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(6), dp(2), dp(6))
                compoundDrawablePadding = dp(5)
                val icon = getDrawable(listOf(R.drawable.ic_nav_overview, R.drawable.ic_nav_apps,
                    R.drawable.ic_nav_charge, R.drawable.ic_nav_battery, R.drawable.ic_nav_settings)[i])?.mutate()
                icon?.setBounds(0, 0, dp(21), dp(21))
                setCompoundDrawables(null, icon, null, null)
                maxLines = 1
                isFocusable = true
                setOnClickListener { if (tab != i) { tab = i; showTab() } }
                tag = "tab_" + i
            }
            navigation.addView(t, LinearLayout.LayoutParams(0, dp(60), 1f).apply { marginEnd = dp(2) })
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
        val currentPalette = WidgetPreferences.theme(this) to WidgetPreferences.accent(this)
        val oldPalette = previousPalette
        previousPalette = currentPalette
        paletteAnimator?.end(); paletteAnimator = null
        val nextBackdrop = if (isGlass()) GlassAppearance.backdrop(themeColors(), accent()) else
            android.graphics.drawable.ColorDrawable(themeColors().canvas)
        val paletteMotion = oldPalette != null && oldPalette != currentPalette &&
            PaletteMotion.canBlend(oldPalette.first, currentPalette.first) && screenResumed && MotionPolicy.enabled(this)
        if (paletteMotion && oldPalette != null) {
            val oldColors = SotTheme.colors(oldPalette.first)
            val oldAccent = SotTheme.accent(oldPalette.second)
            val oldBackdrop = if (oldPalette.first == WidgetPreferences.LIQUID_GLASS)
                GlassAppearance.backdrop(oldColors, oldAccent) else android.graphics.drawable.ColorDrawable(oldColors.canvas)
            root.background = android.graphics.drawable.TransitionDrawable(arrayOf(oldBackdrop, nextBackdrop)).apply {
                isCrossFadeEnabled = true
                startTransition(280)
            }
        } else root.background = nextBackdrop
        headline.text = listOf("Your screen time", "Your app usage", "Charging insights", "Battery health", "Make it yours")[tab]
        headline.setTextColor(primary())
        eyebrow.setTextColor(readableAccent())
        if (paletteMotion && oldPalette != null) {
            val oldAccent = SotTheme.readableAccent(oldPalette.first, oldPalette.second)
            val nextAccent = readableAccent()
            paletteAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 280L
                interpolator = MotionPolicy.easing
                addUpdateListener { eyebrow.setTextColor(PaletteMotion.blend(oldAccent, nextAccent, it.animatedValue as Float)) }
                start()
            }
        }
        status.setTextColor(muted())
        window.statusBarColor = themeColors().canvas
        window.navigationBarColor = window.statusBarColor
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = isLight()
            isAppearanceLightNavigationBars = isLight()
        }
        val previousTab = renderedTab
        val origin = pendingOrigin
        pendingOrigin = null
        connectedTarget?.let { MotionPolicy.reset(it) }; connectedTarget = null
        android.transition.TransitionManager.endTransitions(host)
        MotionPolicy.reset(host)
        headline.animate().cancel()
        headline.alpha = 1f
        headline.translationX = 0f
        handler.removeCallbacks(downloadPoll)
        pageGeneration++
        analyticsJob?.cancel(true)
        host.removeAllViews()
        navigation.setPalette(themeColors(), accent())
        navigation.setGlassEnabled(isGlass())
        navigation.selectTab(tab, previousTab >= 0 && previousTab != tab)
        val tabs = navigation
        for (i in 0 until tabs.childCount) {
            val item = tabs.getChildAt(i) as TextView
            val active = i == tab
            MotionPolicy.reset(item)
            item.isSelected = active
            item.contentDescription = item.text.toString() + if (active) ", selected" else ""
            item.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x22888888), null, shape(Color.WHITE, 17, Color.WHITE))
        }
        navigation.refreshTints()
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
            MotionPolicy.enter(headline, if (previousTab >= 0 && tab < previousTab) -8f else 8f, 0L, horizontal = true)
            if (origin != null && MotionPolicy.enabled(this) && host.childCount > 0) {
                val destination = host.getChildAt(0)
                connectedTarget = destination
                // One actual destination surface grows from the tapped tile's visible bounds.
                // The new page remains native and accessible; no screenshot is retained.
                ConnectedCardMotion.enter(destination, origin) { connectedTarget === destination && screenResumed }
                MotionPolicy.revealChildren(host, 5, from = 1)
            } else MotionPolicy.revealChildren(host)
            renderedTab = tab
        } else {
            MotionPolicy.revealChildren(host, 5)
        }
    }

    private fun overviewPage() {
        val c = card()
        c.background = if (isGlass()) glassSurface(26) else if (WidgetPreferences.theme(this) == WidgetPreferences.AMOLED) shape(panel(), 26, border()) else android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(panel(), themeColors().canvas)
        ).apply { cornerRadius = dp(26).toFloat(); setStroke(dp(1), border()) }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(text("TODAY / SCREEN TIME", 11, muted(), true).apply { letterSpacing = .12f }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(text("LIVE", 10, readableAccent(), true).apply {
            background = shape(border(), 12, border()); setPadding(dp(9), dp(6), dp(9), dp(6))
        })
        c.addView(head)
        val hero = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val value = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("—", 38, primary(), true).apply {
                tag = "sot_today"; fontFeatureSettings = "tnum"; maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(20, 38, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            })
            addView(text("Recorded screen-on time today", 12, muted(), false).apply { tag = "sot_today_detail" }, params(6, 0))
        }
        hero.addView(value, LinearLayout.LayoutParams(0, -2, 1f))
        hero.addView(GoalOrbitView(this, themeColors(), readableAccent()).apply { tag = "sot_goal_orbit" },
            LinearLayout.LayoutParams(dp(92), dp(92)).apply { marginStart = dp(8) })
        c.addView(hero, params(16, 10))
        val goal = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        goal.addView(text("Daily goal · " + WidgetPreferences.goalLabel(this), 12, muted(), true), LinearLayout.LayoutParams(0, -2, 1f))
        goal.addView(text("—", 13, readableAccent(), true).apply { tag = "sot_goal" })
        c.addView(goal, params(4, 0))
        host.addView(c, params(0, 10))
        val glass = card()
        glass.addView(text("LIQUID GLASS / LIVE PERIODS", 10, muted(), true).apply { letterSpacing = .10f })
        val capsule = LiquidTimeCapsule(this, themeColors(), readableAccent()).apply { tag = "glass_capsule" }
        glass.addView(capsule, LinearLayout.LayoutParams(-1, dp(116)).apply { topMargin = dp(4) })
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val hint = text("Tap the glass timer to expand", 11, muted(), false).apply { gravity = Gravity.CENTER }
        glass.addView(hint, params(0, 6))
        fun showPeriods() {
            controls.removeAllViews()
            val labels = listOf("Today", "Restart", "Charge")
            filterStrip(controls, labels, labels[glassPeriod]) { selected ->
                glassPeriod = labels.indexOf(selected).coerceIn(0, 2)
                showPeriods()
                refreshValues()
                capsule.pulse()
            }
        }
        showPeriods()
        glass.addView(controls)
        capsule.onExpansionChanged = { expanded ->
            glassExpanded = expanded
            controls.visibility = if (expanded) View.VISIBLE else View.GONE
            hint.text = if (expanded) "Tap the capsule to collapse" else "Tap the glass timer to expand"
            if (expanded) MotionPolicy.revealChildren(controls, 2)
        }
        capsule.setExpanded(glassExpanded, animate = false)
        controls.visibility = if (glassExpanded) View.VISIBLE else View.GONE
        hint.text = if (glassExpanded) "Tap the capsule to collapse" else "Tap the glass timer to expand"
        host.addView(glass, params(0, 10))
        fun tile(label: String, tag: String, icon: Int, detail: String, target: Int, size: Int = 21): LinearLayout = card().apply {
            val heading = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            heading.addView(ImageView(this@MainActivity).apply {
                setImageResource(icon); setColorFilter(readableAccent()); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(6) })
            heading.addView(text(label, 10, muted(), true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(heading)
            addView(text("—", size, primary(), true).apply {
                this.tag = tag; fontFeatureSettings = "tnum"; maxLines = 2
            }, params(13, 5))
            addView(text(detail, 11, muted(), false))
            if (target >= 0) {
                isClickable = true; isFocusable = true
                ConnectedCardMotion.installPress(this)
                setOnClickListener {
                    pendingOrigin = ConnectedCardMotion.visibleBounds(this)
                    tab = target; showTab()
                }
            }
        }
        fun pair(left: View, right: View) {
            // Stack rather than compress content on narrow windows or large font settings.
            if (resources.configuration.screenWidthDp < 340 || resources.configuration.fontScale >= 1.35f) {
                host.addView(left, params(0, 10))
                host.addView(right, params(0, 10))
                return
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
            row.addView(left, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(5) })
            row.addView(right, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(5) })
            host.addView(row, params(0, 10))
        }
        pair(tile("LAST CHARGE", "sot_charge", R.drawable.ic_nav_charge, "Screen time after charge ends", 2, 18),
            tile("RESTART", "sot_boot", R.drawable.ic_nav_overview, "Since device boot", -1, 18))
        pair(tile("BATTERY", "overview_level", R.drawable.ic_nav_battery, "Open battery insights", 3, 28),
            tile("POWER", "overview_power", R.drawable.ic_nav_charge, "Battery-side power", 2, 20))
        pair(tile("VOLTAGE", "overview_voltage", R.drawable.ic_nav_charge, "Battery reading", 3),
            tile("TEMPERATURE", "overview_temp", R.drawable.ic_nav_battery, "Battery sensor", 3))
        val history = card()
        history.addView(text("EXPLORE YOUR ACTIVITY", 10, muted(), true))
        history.addView(text("Usage trends & app breakdown", 20, primary(), true), params(8, 6))
        history.addView(text("Hourly activity, daily history and app distribution", 12, muted(), false))
        history.addView(action("Open usage analytics") {
            pendingOrigin = ConnectedCardMotion.visibleBounds(history)
            tab = 1; showTab()
        }, params(12, 0))
        host.addView(history, params(0, 10))
        if (!SotCalculator.hasUsageAccess(this)) {
            val access = card()
            access.addView(text("USAGE ACCESS REQUIRED", 10, muted(), true))
            access.addView(action("Open Usage Access settings") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, params(8, 0))
            host.addView(access)
        }
    }

    /** All six animation choices are visible without horizontal swiping. */
    private fun chargingStyleGrid(parent:LinearLayout,selected:ChargingStyle,change:(ChargingStyle)->Unit) {
        val columns=if(resources.configuration.screenWidthDp>=700) 6 else if(resources.configuration.fontScale>=1.4f || resources.configuration.screenWidthDp<340) 2 else 3
        for(group in ChargingStyle.values().toList().chunked(columns)) {
            val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
            group.forEachIndexed { index,style ->
                val active=style==selected
                row.addView(text(style.label,12,if(active) Color.BLACK else primary(),true).apply {
                    gravity=Gravity.CENTER
                    minHeight=dp(44)
                    setPadding(dp(4),dp(6),dp(4),dp(6))
                    background=ripple(if(active) accent() else panel(),14,if(active) accent() else border())
                    isClickable=true; isFocusable=true; isSelected=active
                    contentDescription=style.label+if(active) ", selected" else ""
                    setOnClickListener { change(style) }
                },LinearLayout.LayoutParams(0,-2,1f).apply { if(index>0) marginStart=dp(5) })
            }
            parent.addView(row,params(5,0))
        }
    }

    private fun filterStrip(parent: LinearLayout, choices: List<String>, selected: String, change: (String) -> Unit) {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isFillViewport = false }
        val lens = WidgetPreferences.theme(this) == WidgetPreferences.LIQUID_GLASS && choices.size in 2..5
        val row = if (lens) GlassNavigation(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setPalette(themeColors(), accent())
            setGlassEnabled(true)
        } else LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        choices.forEach { item ->
            val active = selected == item
            row.addView(text(item, 12, if (active) Color.BLACK else primary(), true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(13), dp(11), dp(13), dp(11))
                background = if (lens) android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x22888888), null, shape(Color.WHITE, 14, Color.WHITE))
                    else ripple(if (active) accent() else panel(), 14, if (active) accent() else border())
                isClickable = true; isFocusable = true; isSelected = active
                contentDescription = item + if (active) ", selected" else ""
                setOnClickListener { change(item) }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }
        if (row is GlassNavigation) {
            row.selectTab(choices.indexOf(selected).coerceAtLeast(0), false)
            row.refreshTints()
        }
        scroll.addView(row)
        parent.addView(scroll, params(8, 4))
    }

    private fun rangeControls(range: AnalyticsRange, change: (AnalyticsRange) -> Unit): LinearLayout {
        val c = card()
        c.addView(text("DATE RANGE", 10, muted(), true))
        c.addView(text(range.caption(), 16, primary(), true), params(5, 0))
        val selected = when (range) {
            AnalyticsRange.recent(1) -> "Today"
            AnalyticsRange.yesterday() -> "Yesterday"
            AnalyticsRange.recent(7) -> "7 days"
            AnalyticsRange.recent(30) -> "30 days"
            else -> "Custom"
        }
        filterStrip(c, listOf("Today", "Yesterday", "7 days", "30 days", "Custom"), selected) {
            when (it) {
                "Today" -> change(AnalyticsRange.recent(1))
                "Yesterday" -> change(AnalyticsRange.yesterday())
                "7 days" -> change(AnalyticsRange.recent(7))
                "30 days" -> change(AnalyticsRange.recent(30))
                else -> pickRange(range, change)
            }
        }
        return c
    }

    private fun pickRange(range: AnalyticsRange, change: (AnalyticsRange) -> Unit) {
        val today = java.time.LocalDate.now()
        val zone = java.time.ZoneId.systemDefault()
        fun at(date: java.time.LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val start = android.app.DatePickerDialog(this, dialogTheme(), { _, y, m, d ->
            val first = java.time.LocalDate.of(y, m + 1, d)
            val maximum = minOf(today, first.plusDays(29))
            val last = range.last.coerceIn(first, maximum)
            android.app.DatePickerDialog(this, dialogTheme(), { _, ey, em, ed ->
                val end = java.time.LocalDate.of(ey, em + 1, ed)
                if (!end.isBefore(first) && !end.isAfter(maximum)) change(AnalyticsRange(first, end))
            }, last.year, last.monthValue - 1, last.dayOfMonth).apply {
                setTitle("End date (up to 30 days)")
                datePicker.maxDate = at(maximum)
                datePicker.minDate = at(first)
                show()
                styleAlert(this)
            }
        }, range.first.year, range.first.monthValue - 1, range.first.dayOfMonth)
        start.setTitle("Start date")
        start.datePicker.maxDate = at(today)
        start.show()
        styleAlert(start)
    }

    private fun appsPage() {
        if (!SotCalculator.hasUsageAccess(this)) {
            val missing = card()
            missing.addView(text("USAGE ACCESS REQUIRED", 11, muted(), true))
            missing.addView(text("Enable Usage Access to see recorded screen-time and app usage.", 14, primary(), true))
            missing.addView(action("Open Usage Access settings") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, params(10, 0))
            host.addView(missing)
            return
        }
        val range = usageRange
        host.addView(rangeControls(range) { usageRange = it; requestedAppPackage = null; showTab() }, params(0, 12))
        val generation = pageGeneration
        val loading = card()
        loading.addView(text("Loading recorded usage…", 14, muted(), false))
        host.addView(loading, params(0, 12))
        val appContext = applicationContext
        analyticsJob = analyticsExecutor.submit {
            val result = runCatching {
                val current = RangeAnalytics.usage(appContext, range)
                val previous = RangeAnalytics.usage(appContext, range.previous(), maxApps = 0)
                val categories = current.apps.associate { it.packageName to RangeAnalytics.category(appContext, it.packageName) }
                Triple(current, previous, categories)
            }
            if (Thread.currentThread().isInterrupted) return@submit
            runOnUiThread {
                if (isDestroyed || isFinishing || generation != pageGeneration || tab != 1) return@runOnUiThread
                host.removeView(loading)
                result.fold(onSuccess = { (current, previous, categories) ->
                    val firstNewCard = host.childCount
                    renderAppsAnalytics(current, previous, categories, range)
                    MotionPolicy.revealChildren(host, 4, firstNewCard)
                    val selected = requestedAppPackage
                    requestedAppPackage = null
                    if (selected != null && screenResumed) current.apps.firstOrNull { it.packageName == selected }?.let { showAppUsageDetails(it) }
                }, onFailure = {
                    val error = card()
                    error.addView(text("Usage history unavailable", 15, primary(), true))
                    error.addView(action("Retry") { showTab() }, params(10, 0))
                    host.addView(error)
                })
            }
        }
    }

    private fun renderAppsAnalytics(current: UsageSummary, previous: UsageSummary, categories: Map<String, String>, range: AnalyticsRange) {
        val trend = card()
        trend.addView(text(if (range.count == 1) "HOURLY SCREEN TIME" else "DAILY SCREEN TIME", 10, muted(), true))
        val recorded = current.screen.mapNotNull { it.millis }
        val total = recorded.sum()
        metric(trend, if (recorded.isEmpty()) "No records" else SotCalculator.formattedTime(total), "Recorded screen-on time", 30, accent(), null)
        val comparable = current.screen.isNotEmpty() && current.screen.all { it.complete } &&
            previous.screen.size == current.screen.size && previous.screen.all { it.complete } &&
            range.last.isBefore(java.time.LocalDate.now())
        val oldTotal = previous.screen.mapNotNull { it.millis }.sum()
        if (comparable && oldTotal > 0L) {
            val delta = (total - oldTotal) * 100.0 / oldTotal
            trend.addView(text(String.format(Locale.US, "%+.0f%% vs previous period", delta), 13, readableAccent(), true), params(5, 4))
        } else trend.addView(text("Comparison unavailable for partial days or incomplete records.", 11, muted(), false))
        val points = current.screen.map { slice ->
            TrendPoint(slice.bucket.label, slice.millis?.toFloat(), slice.millis?.let { SotCalculator.formattedTime(it) } ?: "No records",
                if (slice.complete) "Observed screen-on time" else "Incomplete event coverage")
        }
        if (points.isNotEmpty()) {
            trend.addView(InteractiveTrendView(this, points, themeColors(), readableAccent()), params(10, 4))
            if (range.count == 1) {
                val heatmap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val max = recorded.maxOrNull()?.coerceAtLeast(1L) ?: 1L
                points.chunked(6).forEach { chunk ->
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    chunk.forEach { point ->
                        val intensity = ((point.value ?: 0f) / max).coerceIn(0f, 1f)
                        val bg = android.graphics.Color.rgb(
                            (android.graphics.Color.red(border()) * (1 - intensity) + android.graphics.Color.red(accent()) * intensity).toInt(),
                            (android.graphics.Color.green(border()) * (1 - intensity) + android.graphics.Color.green(accent()) * intensity).toInt(),
                            (android.graphics.Color.blue(border()) * (1 - intensity) + android.graphics.Color.blue(accent()) * intensity).toInt())
                        row.addView(text(point.label, 10, if (intensity > .55f) Color.BLACK else primary(), true).apply {
                            gravity = Gravity.CENTER
                            background = if (point.value == null) shape(Color.TRANSPARENT, 8, muted()).apply {
                                setStroke(dp(1), muted(), dp(4).toFloat(), dp(3).toFloat())
                            } else shape(bg, 8, border())
                            contentDescription = point.label + ", " + point.formatted
                            setOnClickListener { android.widget.Toast.makeText(this@MainActivity, point.label + " · " + point.formatted, android.widget.Toast.LENGTH_SHORT).show() }
                        }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
                    }
                    heatmap.addView(row)
                }
                trend.addView(text("HOURLY ACTIVITY MAP", 10, muted(), true), params(12, 4))
                trend.addView(heatmap)
            }
        }
        trend.addView(text("Android retains detailed usage events for a limited time. Missing records are not zero; observed totals can be incomplete. Today's data is partial.", 11, muted(), false), params(8, 0))
        host.addView(trend, params(0, 12))

        val apps = card()
        apps.addView(text("APP USAGE", 10, muted(), true))
        val search = EditText(this).apply {
            hint = "Search app or package"; setSingleLine(true); setTextColor(primary()); setHintTextColor(muted())
            setText(appSearch); textSize = 14f
        }
        apps.addView(search, params(4, 4))
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val distribution = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val categoriesAvailable = listOf("All") + categories.values.distinct().sorted()
        if (appCategory !in categoriesAvailable) appCategory = "All"
        fun renderRows() {
            list.removeAllViews()
            val filtered = current.apps.filter { app ->
                (appCategory == "All" || categories[app.packageName] == appCategory) &&
                    (app.name.contains(appSearch, true) || app.packageName.contains(appSearch, true))
            }.let { rows -> when (appSort) {
                "A–Z" -> rows.sortedBy { it.name.lowercase(Locale.getDefault()) }
                "Least used" -> rows.sortedBy { it.millis }
                else -> rows.sortedByDescending { it.millis }
            } }
            if (filtered.isEmpty()) list.addView(text("No matching recorded app usage.", 12, muted(), false))
            val sum = filtered.sumOf { it.millis }
            distribution.removeAllViews()
            if (sum > 0L) distribution.addView(UsageDistributionView(this, filtered.sortedByDescending { it.millis }, themeColors(), readableAccent()))
            filtered.take(50).forEachIndexed { i, app ->
                list.addView(appUsageRow(i + 1, app))
                list.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 1000; progress = if (sum > 0) (app.millis.toDouble() / sum * 1000).toInt() else 0
                    progressTintList = android.content.res.ColorStateList.valueOf(readableAccent())
                    progressBackgroundTintList = android.content.res.ColorStateList.valueOf(border())
                    contentDescription = "Share of matching app usage"
                }, LinearLayout.LayoutParams(-1, dp(4)).apply { bottomMargin = dp(8) })
            }
            if (filtered.size > 50) list.addView(text("Showing 50 of ${filtered.size} matching apps. Search to narrow results.", 11, muted(), false))
        }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun renderControls() {
            controls.removeAllViews()
            filterStrip(controls, listOf("Most used", "Least used", "A–Z"), appSort) { appSort = it; renderControls(); renderRows() }
            filterStrip(controls, categoriesAvailable, appCategory) { appCategory = it; renderControls(); renderRows() }
        }
        renderControls()
        apps.addView(controls)
        apps.addView(distribution, params(8, 4))
        apps.addView(list, params(8, 0))
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { appSearch = s?.toString().orEmpty(); renderRows() }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        renderRows()
        apps.addView(text("App totals include only recorded foreground intervals with observed endpoints. Open or missing activity history is excluded; totals can overlap in split-screen. Categories depend on app metadata.", 11, muted(), false), params(8, 0))
        host.addView(apps)
    }

    /** User-initiated immersive mode; no overlay or background launch permission. */
    private fun openChargingDisplay(widgetStyle: ChargingStyle? = null) {
        if (!screenResumed || chargingDialog?.isShowing == true) return
        val dialog = android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            setBackgroundColor(themeColors().canvas)
        }
        content.addView(text("SOT / LIVE ENERGY", 11, readableAccent(), true).apply { letterSpacing = .15f })
        var selectedStyle = widgetStyle ?: ChargingExperience.style(this)
        activeShowcaseStyle = selectedStyle
        val title = text(selectedStyle.label, 27, primary(), true)
        content.addView(title, params(10, 0))
        val reading = text("", 14, muted(), true).apply { gravity = Gravity.CENTER }
        chargingFullStatus = reading
        content.addView(reading, params(8, 0))
        val visual = ChargingVisual(this, themeColors(), readableAccent()).apply {
            setStyle(selectedStyle)
            setReading(ChargingReading.from(ChargeTracker.presentationSnapshot(this@MainActivity, BatteryMonitor.read(this@MainActivity))))
            setForeground(true)
            setShowcase(true)
        }
        chargingFullVisual = visual
        content.addView(visual, LinearLayout.LayoutParams(-1, 0, 1f))
        val choices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun renderChoices() {
            choices.removeAllViews()
            chargingStyleGrid(choices,selectedStyle) { style ->
                selectedStyle = style
                activeShowcaseStyle = style
                if (widgetStyle == null) {
                    ChargingExperience.setStyle(this, style)
                    host.findViewWithTag<ChargingVisual>("charge_visual")?.setStyle(style)
                    WidgetUpdater.requestRefresh(this)
                }
                title.text = style.label
                visual.setStyle(style)
                visual.pulse()
                renderChoices()
                chargeSounds?.play(ChargingEvent.PREVIEW, style)
            }
        }
        renderChoices()
        content.addView(choices)
        content.addView(text(if (widgetStyle == null) "Live device readings · Battery-side power" else
            "Widget style preview · Changes here are temporary", 11, muted(), false), params(6, 12))
        content.addView(action("Close charging display") { dialog.dismiss() })
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(dp(20) + bars.left, dp(18) + bars.top, dp(20) + bars.right, dp(18) + bars.bottom)
            insets
        }
        dialog.setContentView(content)
        dialog.window?.let { w ->
            WindowCompat.setDecorFitsSystemWindows(w, false)
            w.setBackgroundDrawableResource(android.R.color.transparent)
            w.statusBarColor = themeColors().canvas
            w.navigationBarColor = themeColors().canvas
            WindowCompat.getInsetsController(w, content).apply {
                isAppearanceLightStatusBars = isLight()
                isAppearanceLightNavigationBars = isLight()
            }
        }
        chargingDialog = dialog
        dialog.setOnDismissListener {
            if(RenderDiagnostics.enabled(this)) lastRenderDiagnostic=visual.diagnosticResult()
            visual.setForeground(false)
            chargingFullVisual = null
            chargingFullStatus = null
            chargingDialog = null
            activeShowcaseStyle = null
            if (screenResumed && tab == 2) showTab()
        }
        dialog.show()
        dialog.window?.setLayout(-1, -1)
        // Honor the same display refresh request on this visible window.
        dialog.window?.let { w -> w.attributes = w.attributes.apply {
            preferredDisplayModeId = window.attributes.preferredDisplayModeId
            preferredRefreshRate = window.attributes.preferredRefreshRate
        } }
        refreshValues()
    }

    private fun chargingPage() {
        val s = ChargeTracker.presentationSnapshot(this, BatteryMonitor.read(this))
        val live = card()
        live.addView(text("LIVE CHARGING SESSION", 10, muted(), true))
        val visual = ChargingVisual(this, themeColors(), readableAccent()).apply {
            tag = "charge_visual"
            setStyle(ChargingExperience.style(this@MainActivity))
            setReading(ChargingReading.from(s))
            setForeground(screenResumed)
        }
        live.addView(visual, LinearLayout.LayoutParams(-1, dp(208)))
        metric(live, "—", "Estimated battery-side charging power", 26, readableAccent(), "charge_power")
        metricPair(live, "Level change", "charge_gain", "Session time · includes pauses", "charge_duration")
        metricPair(live, "Remaining charge change", "charge_counter_gain", "Observed rate · ≥5 min / 2 pp", "charge_rate")
        val styles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refreshStyleChoices() {
            styles.removeAllViews()
            chargingStyleGrid(styles,ChargingExperience.style(this)) { selected ->
                ChargingExperience.setStyle(this, selected)
                visual.setStyle(selected)
                refreshStyleChoices()
                visual.pulse()
                if (screenResumed) chargeSounds?.play(ChargingEvent.PREVIEW)
                WidgetUpdater.requestRefresh(this)
            }
        }
        refreshStyleChoices()
        live.addView(styles)
        live.addView(action("Open full-screen charging") { openChargingDisplay() }, params(8, 5))
        live.addView(text("Estimated battery-side power · Animation follows actual charging state.", 11, muted(), false), params(2, 5))
        metricPair(live, "Battery voltage", "charge_voltage", "Reported net battery current", "charge_current")
        live.addView(text("—",12,muted(),false).apply { tag="charge_sensor_note" },params(4,4))
        live.addView(action("Inspect battery sensor readings") { showBatterySensorReport() },params(6,4))
        metric(live, if (s.observationAvailable) s.source else "Unavailable", "Detected power source", 17, primary(), "charge_source")
        host.addView(live, params(0, 12))
        val observation = card()
        observation.addView(text("BACKGROUND CHARGE OBSERVATION", 10, muted(), true))
        chargeObservationControls(observation)
        host.addView(observation, params(0, 12))
        val records = card()
        records.addView(text("PERSONAL RECORDS", 10, muted(), true))
        metric(records, "—", "Highest validated battery-side peak", 25, accent(), "peak_ever")
        metric(records, "—", "Validated peak this session", 20, primary(), "peak_session")
        metric(records, ChargeTracker.sessionCount(this).toString(), "Recorded charge sessions", 18, primary(), "charge_count")
        metric(records, ChargeTracker.peakCharger(this), "Source associated with validated peak", 13, primary(), "peak_charger")
        ChargeTracker.legacyPeakEver(this)?.let {
            records.addView(text(String.format(Locale.US, "Earlier recorded peak: %.1f W · unverified", it),
                12, muted(), false), params(4, 2))
        }
        records.addView(text("Power is estimated at the battery from battery current × battery voltage, not measured at the charger plug. Peak values are sampled while the app or scheduled worker is active; brief peaks can be missed.", 11, muted(), false).apply { setPadding(0, dp(8), 0, 0) })
        host.addView(records, params(0, 12))
        val profiles = card()
        profiles.addView(text("LEARNED CHARGER PROFILES", 10, muted(), true))
        val known = ChargeTracker.chargerProfiles(this)
        known.firstOrNull { it.peakWatts > 0f }?.let { best ->
            profiles.addView(text("BEST OBSERVED: " + best.label + " · " +
                String.format(Locale.US, "%.1f W", best.peakWatts), 12, accent(), true).apply {
                setPadding(0, dp(8), 0, dp(4))
            })
        }
        if (known.isEmpty()) profiles.addView(text("Use your chargers to build recorded source profiles.",12,muted(),false))
        else if(known.none { it.peakWatts > 0f })
            profiles.addView(text("No valid charging power has been reported yet. Recorded sessions are retained.",12,muted(),false))
        known.take(6).forEach { item ->
            val peak = item.peakWatts
            metric(profiles, if (peak > 0f) String.format(Locale.US, "%.1f W", peak) else "Power unavailable",
                item.label + " · " + item.count + " sessions", 16, primary(), null)
            item.legacyPeakWatts?.let {
                profiles.addView(text(String.format(Locale.US, "Earlier recorded peak: %.1f W · unverified", it),
                    11, muted(), false), params(2, 2))
            }
        }
        profiles.addView(text("Android does not expose a reliable charger brand/model identifier to ordinary apps. These profiles are inferred from source type and observed electrical behaviour.", 11, muted(), false).apply { setPadding(0, dp(8), 0, 0) })
        host.addView(profiles, params(0, 12))
        host.addView(rangeControls(chargeRange) { chargeRange = it; showTab() }, params(0, 12))
        val history = card()
        history.addView(text("RECORDED CHARGING SESSIONS", 10, muted(), true))
        val all = ChargeTracker.sessions(this).filter { it.endedAt >= chargeRange.start() && it.endedAt < chargeRange.end() }
        val sources = listOf("All") + all.map { it.charger.substringBefore(" · ") }.distinct().sorted()
        if (chargeSource !in sources) chargeSource = "All"
        filterStrip(history, sources, chargeSource) { chargeSource = it; showTab() }
        val sessions = all.filter { chargeSource == "All" || it.charger.substringBefore(" · ") == chargeSource }
        metric(history, sessions.size.toString(), "Recorded sessions in period", 23, accent(), null)
        val timed = sessions.filter { it.endReason != ChargeEndReason.INTERRUPTED }.mapNotNull { it.verifiedDurationMs }
        if (timed.isNotEmpty()) metric(history, SotCalculator.formattedTime(timed.average().toLong()), "Average elapsed duration · ${timed.size} records", 18, primary(), null)
        if (sessions.isEmpty()) history.addView(text("No charging sessions recorded in this range.", 12, muted(), false))
        val recentSessions = sessions.take(30)
        if (recentSessions.any { it.peakWatts > 0f }) {
            val dates = java.text.SimpleDateFormat("dd/MM", Locale.getDefault())
            history.addView(InteractiveTrendView(this, recentSessions.asReversed().map { session ->
                TrendPoint(dates.format(java.util.Date(session.startedAt)), session.peakWatts.takeIf { it > 0f },
                    if (session.peakWatts > 0f) String.format(Locale.US, "%.1f W", session.peakWatts) else "Unavailable",
                    session.durationLabel + " · " + session.levelTransitionLabel)
            }, themeColors(), readableAccent()), params(10, 6))
        }
        if (recentSessions.isNotEmpty() && recentSessions.none { it.peakWatts > 0f }) {
            history.addView(text("No valid power peaks in these sessions. Recorded battery-level endpoints are shown when available.", 12, muted(), false), params(8, 4))
        }
        val maxPeak = (recentSessions.maxOfOrNull { it.peakWatts } ?: 1f).coerceAtLeast(1f)
        recentSessions.forEach { session ->
            val date = java.text.SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()).format(java.util.Date(session.startedAt))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(9), 0, dp(5))
            }
            row.addView(text(
                (if (session.peakWatts > 0f) String.format(Locale.US, "%.1f W", session.peakWatts) else "Power unavailable") + "   ·   " +
                    date + "   ·   " + session.levelTransitionLabel,
                12, primary(), true
            ))
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = (session.peakWatts / maxPeak * 100f).toInt().coerceIn(0, 100)
                progressTintList = android.content.res.ColorStateList.valueOf(accent())
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(border())
            }
            if (session.peakWatts > 0f) row.addView(bar, LinearLayout.LayoutParams(-1, dp(5)).apply { topMargin = dp(6) })
            row.addView(text(
                session.durationLabel + " · " + session.charger +
                    " · " + session.endReason.label +
                    (session.chargeGainMah?.let { String.format(Locale.US, " · %+.1f mAh", it) } ?: "") +
                    (session.observedRate?.let { String.format(Locale.US, " · %.1f pp/hour observed", it) } ?: ""),
                10, muted(), false
            ).apply { setPadding(0, dp(4), 0, 0) })
            // Endpoint temperatures and the pause flag are observed, not inferred between samples.
            val notes = mutableListOf<String>()
            if (session.endReason == ChargeEndReason.INTERRUPTED) notes.add("End values are last observed before interruption")
            if (session.pauseObserved == true) notes.add("Charging pause observed")
            if (session.startTemperatureC != null || session.endTemperatureC != null) {
                fun showTemp(value: Float?) = value?.let { String.format(Locale.US, "%.1f°C", it) } ?: "—"
                notes.add("Temperature: " + showTemp(session.startTemperatureC) + " → " + showTemp(session.endTemperatureC))
            }
            if (notes.isNotEmpty()) row.addView(text(notes.joinToString(" · "), 11, muted(), false), params(4, 0))
            session.legacyPeakWatts?.let {
                row.addView(text(String.format(Locale.US, "Earlier recorded peak: %.1f W · unverified", it),
                    11, muted(), false), params(2, 0))
            }
            history.addView(row)
        }
        if (recentSessions.any { it.peakWatts > 0f }) history.addView(text(
            "Bars compare validated session peaks at the battery, not wall-charger output. Earlier peaks without signed-current evidence are excluded.",
            10, muted(), false
        ).apply { setPadding(0, dp(8), 0, 0) })
        if (sessions.size > 30) history.addView(text("Showing the latest 30 sessions in the selected range.", 11, muted(), false))
        host.addView(history, params(0, 12))
        val compare=card()
        compare.addView(text("CHARGING SOURCE COMPARISON",10,muted(),true))
        val sourceStats=BatteryIntelligence.compare(all)
        if(sourceStats.isEmpty()) compare.addView(text("No recorded sessions in this period.",12,muted(),false))
        for(source in sourceStats) {
            compare.addView(text(source.name + " · " + source.sessions + " sessions",14,primary(),true),params(10,2))
            metric(compare,source.medianPeak?.let { String.format(Locale.US,"%.1f W",it) } ?: "Unavailable","Median validated session peak",18,readableAccent(),null)
            metric(compare,source.averageGain?.let { String.format(Locale.US,"%+.1f pp",it) } ?: "Unavailable","Mean net battery-level change",16,primary(),null)
            metric(compare,source.gainRate?.let { String.format(Locale.US,"%.1f pp/h",it) } ?: "Insufficient data",
                "Net gain per hour · "+source.rateSessions+" qualifying sessions",16,primary(),null)
        }
        compare.addView(text("Compares recorded source types across the selected date range. Rate uses non-interrupted sessions with same-boot elapsed time of at least five minutes and two percentage points of net gain; pp means percentage points. Elapsed time includes pauses and unobserved intervals; not charger output or a prediction of time to full.",11,muted(),false),params(8,0))
        host.addView(compare,params(0,12))
        val power = card()
        power.addView(text("RECORDED CHARGING POWER", 10, muted(), true))
        val samples = BatteryHistory.samplesBetween(this, chargeRange.start(), chargeRange.end())
            .filter { it.validatedChargingPowerW != null && (chargeSource == "All" || it.source == chargeSource) }
        val powerPoints = RangeAnalytics.buckets(chargeRange).map { bucket ->
            val values = samples.filter { it.timestamp >= bucket.start && it.timestamp < bucket.end }
            val peak = values.mapNotNull { it.validatedChargingPowerW }.maxOrNull()
            TrendPoint(bucket.label, peak, peak?.let { String.format(Locale.US, "%.1f W", it) } ?: "No samples", "Highest sampled charging power in interval")
        }
        if (samples.isEmpty()) power.addView(text("No valid power samples. Battery level and session duration are still tracked.", 14, primary(), true), params(10, 0))
        else if (powerPoints.isNotEmpty()) power.addView(InteractiveLineChart(this, powerPoints, themeColors(), readableAccent(), connectPoints = false), params(10, 0))
        power.addView(text("Uses samples with valid voltage and positive signed current; earlier unverified readings and brief missed peaks are excluded.", 11, muted(), false), params(8, 0))
        host.addView(power)
    }

    private fun batteryPage() {
        val s = BatteryMonitor.read(this)
        val c = card()
        c.addView(text("BATTERY CONDITION", 10, muted(), true).apply { letterSpacing = .10f })
        val hero = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val values = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        metric(values, "—", "Current battery level", 36, readableAccent(), "battery_level")
        metric(values, "—", "Reported condition", 16, primary(), "battery_health")
        hero.addView(values, LinearLayout.LayoutParams(0, -2, 1f))
        val ring = GoalOrbitView(this, themeColors(), readableAccent()).apply { tag = "battery_level_orbit" }
        hero.addView(ring, LinearLayout.LayoutParams(dp(88), dp(88)))
        c.addView(hero, params(8, 0))
        host.addView(c, params(0, 12))
        fun insight(key: String, title: String, summary: String, tag: String, detail: (LinearLayout) -> Unit) {
            val surface = card()
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            content.addView(text(title, 11, muted(), true))
            content.addView(text("—", 23, primary(), true).apply { this.tag = tag; fontFeatureSettings = "tnum" }, params(6, 2))
            content.addView(text(summary, 11, muted(), false))
            head.addView(content, LinearLayout.LayoutParams(0, -2, 1f))
            val chevron = text("⌄", 24, readableAccent(), true).apply { gravity = Gravity.CENTER }
            head.addView(chevron, LinearLayout.LayoutParams(dp(44), dp(48)))
            surface.addView(head)
            val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            detail(body)
            surface.addView(body, params(8, 0))
            fun display(expanded: Boolean) {
                body.visibility = if (expanded) View.VISIBLE else View.GONE
                chevron.rotation = if (expanded) 180f else 0f
                head.contentDescription = title + if (expanded) ", collapse details" else ", expand details"
                head.isSelected = expanded
            }
            display(key in expandedBatterySections)
            head.isClickable = true; head.isFocusable = true
            head.setOnClickListener {
                val expanding = key !in expandedBatterySections
                if (expanding) expandedBatterySections.add(key) else expandedBatterySections.remove(key)
                if (MotionPolicy.enabled(this)) {
                    android.transition.TransitionManager.endTransitions(host)
                    android.transition.TransitionManager.beginDelayedTransition(host,
                        android.transition.TransitionSet().apply {
                            ordering = android.transition.TransitionSet.ORDERING_TOGETHER
                            addTransition(android.transition.ChangeBounds())
                            addTransition(android.transition.Fade().addTarget(body))
                            duration = 320L
                            interpolator = MotionPolicy.easing
                        })
                }
                display(expanding)
            }
            host.addView(surface, params(0, 10))
        }
        insight("thermal", "THERMAL & ELECTRICAL", "Tap for sensor details", "battery_temp") { body ->
            metric(body, "—", "Battery voltage", 20, primary(), "battery_voltage_live")
            metric(body, "—", "Reported current magnitude", 20, primary(), "battery_current_live")
            body.addView(text("Measurements are reported by Android; unavailable sensors are not treated as zero.", 11, muted(), false), params(6, 0))
            body.addView(action("Inspect battery sensor readings") { showBatterySensorReport() },params(8,0))
        }
        insight("cycles", "CYCLE HISTORY", "Device-reported cycle count", "battery_cycles") { body ->
            metric(body, "—", "Estimated equivalent full cycles", 20, primary(), "battery_cycles_est")
            body.addView(text("Equivalent cycles are estimated from sampled discharge. Background restrictions can cause undercounting.", 11, muted(), false), params(6, 0))
        }
        insight("capacity", "REMAINING CHARGE", "Battery charge counter", "battery_counter") { body ->
            body.addView(text("The charge counter is remaining charge, not rated design capacity. Android does not reliably expose battery health percentage to ordinary apps.", 12, muted(), false))
        }

        host.addView(rangeControls(batteryRange) { batteryRange = it; showTab() }, params(0, 12))
        val trend = card()
        trend.addView(text("BATTERY HISTORY", 10, muted(), true))
        filterStrip(trend, listOf("Level", "Temperature", "Voltage", "Drain"), batteryMetric) { batteryMetric = it; showTab() }
        val start=batteryRange.start()
        val end=batteryRange.end()
        val buckets=RangeAnalytics.buckets(batteryRange)
        val drainSamples=BatteryHistory.samplesBetween(this,start-3_600_000L,
            minOf(end+3_600_000L,System.currentTimeMillis()+1L))
        val samples=drainSamples.filter { it.timestamp in start until end }
        val drainStats=BatteryIntelligence.discharge(drainSamples,buckets)
        val points = buckets.mapIndexed { index,bucket ->
            val readings = samples.filter { it.timestamp >= bucket.start && it.timestamp < bucket.end }
            val drain=drainStats[index]
            val value: Float? = when (batteryMetric) {
                "Temperature" -> readings.mapNotNull { it.observedTemperatureC }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
                "Voltage" -> readings.map { it.voltageV }.filter { it.isFinite() && it in 2f..20f }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
                "Drain" -> drain.rate?.toFloat()
                else -> readings.lastOrNull()?.level?.toFloat()
            }
            val label = value?.let { when (batteryMetric) {
                "Temperature" -> String.format(Locale.US, "%.1f°C", it)
                "Voltage" -> String.format(Locale.US, "%.2f V", it)
                "Drain" -> String.format(Locale.US, "%.1f%%/h", it)
                else -> "${it.toInt()}%"
            } } ?: "No samples"
            TrendPoint(bucket.label, value, label, if (batteryMetric == "Drain")
                SotCalculator.formattedTime(drain.observedMs)+" sampled unplugged time"
                else "${readings.size} recorded readings")
        }
        if (points.isNotEmpty()) trend.addView(InteractiveLineChart(this, points, themeColors(), readableAccent(),
            if (batteryMetric == "Level") 100f else null, connectPoints = false), params(10, 4))
        trend.addView(text("History shows up to 30 days of locally recorded points. Drain uses nearby unplugged samples with same-boot elapsed-time evidence; older unlinked readings remain visible.", 11, muted(), false), params(8, 0))
        host.addView(trend,params(0,12))
        val discharge=card()
        discharge.addView(text("OBSERVED DISCHARGE",10,muted(),true))
        val observed=drainStats.sumOf { it.observedMs }
        val pointsLost=drainStats.sumOf { it.points }
        val duration=buckets.sumOf { (it.end-it.start).coerceAtLeast(0L) }
        metric(discharge,if(observed>0) String.format(Locale.US,"%.1f pp/h",pointsLost*3_600_000.0/observed) else "Insufficient data","Sampled unplugged drain rate",25,readableAccent(),null)
        metric(discharge,if(observed>0) String.format(Locale.US,"%.1f pp",pointsLost) else "Unavailable","Observed discharge in selected period",18,primary(),null)
        metric(discharge,SotCalculator.formattedTime(observed),"Sampled unplugged time",18,primary(),null)
        if(duration>0L) metric(discharge,String.format(Locale.US,"%.0f%%",(observed*100.0/duration).coerceIn(0.0,100.0)),"Share of selected time covered by usable unplugged intervals",16,primary(),null)
        discharge.addView(text("Only consecutive, nearby unplugged observations on the same boot are used. Clock changes, gaps and unexplained level increases break rate estimates. Calendar-boundary shares are estimates; missing time is not zero drain.",11,muted(),false),params(8,0))
        host.addView(discharge)
    }

    private fun chargeObservationControls(body: LinearLayout) {
        body.addView(text("Optional background capture for your next charging test. Up to two hours, with a visible notification and Stop action. No wake lock, polling loop or auto-start; Android can still defer or stop observation.", 12, muted(), false), params(5, 5))
        body.addView(text("—", 14, primary(), true).apply { tag = "observation_status" }, params(5, 3))
        body.addView(action("Start observation") {
            if (!screenResumed) return@action
            if (ChargeObservationService.isActive()) {
                stopService(Intent(this, ChargeObservationService::class.java))
            } else if (!ChargeObservationService.notificationsAllowed(this)) {
                if (android.os.Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7102)
                } else openObservationNotificationSettings()
            } else {
                ChargeObservationService.requestStart(this)
            }
            refreshChargeObservationControls()
        }.apply { tag = "observation_action" }, params(3, 3))
        body.addView(action("Notification settings") { openObservationNotificationSettings() }.apply {
            tag = "observation_notification_settings"
        }, params(3, 0))
        refreshChargeObservationControls()
    }

    private fun openObservationNotificationSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }.onFailure { Toast.makeText(this, "Open Android app notification settings.", Toast.LENGTH_SHORT).show() }
    }

    private fun refreshChargeObservationControls() {
        if (!::host.isInitialized) return
        val state = host.findViewWithTag<TextView>("observation_status") ?: return
        val active = ChargeObservationService.isActive()
        val allowed = ChargeObservationService.notificationsAllowed(this)
        val remaining = ChargeObservationService.remainingMinutes()
        val next = when {
            active -> "Monitoring · up to $remaining min left"
            !allowed -> "Notifications required for visible monitoring"
            else -> ChargeObservationService.failureMessage ?: "Inactive · scheduled observation is best-effort"
        }
        if (state.text.toString() != next) state.text = next
        put("observation_action", if (active) "Stop observation" else if (!allowed) "Enable monitoring notifications" else "Start 2-hour observation")
        host.findViewWithTag<View>("observation_notification_settings")?.visibility =
            if (!allowed) View.VISIBLE else View.GONE
    }

    private fun settingsPage() {
        val tracking = settingsSection("SCREEN-TIME TRACKING", true) { body ->
            option(body, "Since midnight", WidgetPreferences.SINCE_MIDNIGHT)
            option(body, "Since phone restart", WidgetPreferences.SINCE_RESTART)
            option(body, "Since last charge", WidgetPreferences.SINCE_FULL_CHARGE)
            body.addView(text("Since-last-charge screen time starts after observed physical unplugging. Full or paused charging while connected does not reset it. Unattended connections can be missed.", 11, muted(), false).apply {
                setPadding(dp(4), dp(8), dp(4), 0)
            })
        }
        host.addView(tracking, params(0, 10))
        host.addView(settingsSection("BACKGROUND CHARGE OBSERVATION", false) { chargeObservationControls(it) }, params(0, 10))
        val goal = settingsSection("DAILY SCREEN-TIME GOAL", false) { body ->
            body.addView(text("Current goal · " + WidgetPreferences.goalLabel(this), 14, primary(), true))
            listOf(60, 120, 180, 240, 360, 480, 600, 720).forEach { minutes ->
                settingChoice(body, "${minutes / 60} hours", WidgetPreferences.goalMinutes(this) == minutes) {
                    WidgetPreferences.setGoalMinutes(this, minutes); WidgetUpdater.requestRefresh(this); showTab()
                }
            }
            body.addView(action("Set custom goal in minutes") {
                val input = EditText(android.view.ContextThemeWrapper(this,dialogTheme())).apply {
                    setTextColor(primary());setHintTextColor(muted())
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER
                    setText(WidgetPreferences.goalMinutes(this@MainActivity).toString())
                    hint = "15–1440 minutes"
                }
                val dialog = android.app.AlertDialog.Builder(this,dialogTheme()).setTitle("Daily goal · minutes").setView(input)
                    .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create()
                dialog.setOnShowListener {
                    dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val value = input.text.toString().toIntOrNull()
                        if (value == null || value !in 15..1440) input.error = "Enter 15–1440 minutes"
                        else { WidgetPreferences.setGoalMinutes(this, value); WidgetUpdater.requestRefresh(this); dialog.dismiss(); showTab() }
                    }
                }
                dialog.show()
                styleAlert(dialog)
            }, params(8, 0))
        }
        host.addView(goal, params(0, 10))

        val appearance = settingsSection("APP & WIDGET APPEARANCE", false) { body ->
            body.addView(text("GLOBAL DEFAULTS", 10, muted(), true).apply { setPadding(dp(4), 0, 0, dp(5)) })
            SotTheme.choices.forEach {
                settingChoice(body, it.first, WidgetPreferences.theme(this) == it.second) {
                    WidgetPreferences.setTheme(this, it.second); WidgetUpdater.requestRefresh(this); showTab()
                }
            }
            separator(body)
            body.addView(text("ACCENT COLOUR", 10, muted(), true))
            listOf("Electric Cyan" to WidgetPreferences.ACCENT_CYAN, "Emerald" to WidgetPreferences.ACCENT_EMERALD,
                "Violet" to WidgetPreferences.ACCENT_VIOLET, "Amber" to WidgetPreferences.ACCENT_AMBER).forEach {
                settingChoice(body, it.first, WidgetPreferences.accent(this) == it.second) {
                    WidgetPreferences.setAccent(this, it.second); WidgetUpdater.requestRefresh(this); showTab()
                }
            }
            separator(body)
            body.addView(text("WIDGET CORNERS", 10, muted(), true))
            listOf("Soft" to WidgetPreferences.CORNER_SOFT, "Rounded" to WidgetPreferences.CORNER_ROUNDED, "Pill" to WidgetPreferences.CORNER_PILL).forEach {
                settingChoice(body, it.first, WidgetPreferences.corner(this) == it.second) {
                    WidgetPreferences.setCorner(this, it.second); WidgetUpdater.requestRefresh(this); showTab()
                }
            }
            body.addView(text("These are defaults for new and uncustomised widgets. Long-press a widget and open its settings to override theme, colour, corners, opacity and tracking period individually.", 11, muted(), false).apply {
                setPadding(dp(4), dp(9), dp(4), 0)
            })
        }
        host.addView(appearance, params(0, 10))
        val glassSettings = settingsSection("LIQUID GLASS OPTICS", false) { body ->
            val supported = android.os.Build.VERSION.SDK_INT >= 33
            val enhanced = GlassAppearance.enhanced(this)
            body.addView(text(if (supported) "Native optical shading · Android 13+" else
                "Compatible Canvas shading · Android 12", 13, primary(), true))
            if (supported) {
                settingChoice(body, "Enhanced optics", enhanced) { GlassAppearance.setEnhanced(this, true); showTab() }
                settingChoice(body, "Lightweight glass", !enhanced) { GlassAppearance.setEnhanced(this, false); showTab() }
            }
            body.addView(text("Applies to the Liquid Glass app theme. Refraction and colour dispersion sample a generated optical field, not wallpaper or other apps. Battery saver and unsupported renderers use lightweight shading.", 11, muted(), false), params(8, 0))
        }
        host.addView(glassSettings, params(0, 10))

        val displaySettings = settingsSection("DISPLAY & MOTION", false) { body ->
            val motion = MotionPolicy.prefersMotion(this)
            settingChoice(body, "Fluid animations", motion) { MotionPolicy.setPrefersMotion(this, true); showTab() }
            settingChoice(body, "Reduced motion", !motion) { MotionPolicy.setPrefersMotion(this, false); showTab() }
            body.addView(text("Motion also respects Android's system animation setting.", 11, muted(), false), params(5, 8))
            separator(body)
            body.addView(text("CHARGING RENDERING", 10, muted(), true))
            ChargingFramePolicy.Mode.values().forEach { mode ->
                settingChoice(body, mode.label, ChargingFramePolicy.mode(this)==mode) {
                    ChargingFramePolicy.setMode(this,mode)
                    showTab()
                }
            }
            body.addView(text("Balanced limits full-screen drawing to 60 fps; efficiency mode uses 30 fps. Display-rate mode follows supported refresh rates up to 240 fps. Dashboard artwork is capped at 30 fps. Severe heat or battery saver stops continuous charging motion.", 11, muted(), false), params(5,8))
            separator(body)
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
            body.addView(text("Android controls the actual refresh rate. When battery saver, moderate thermal pressure or reduced motion is active, the app releases its maximum-rate request. Animations follow the system motion preference.", 11, muted(), false))
        }
        host.addView(displaySettings, params(0, 10))
        val diagnostics=settingsSection("PERFORMANCE DIAGNOSTICS",false) { body ->
            val enabled=RenderDiagnostics.enabled(this)
            settingChoice(body,"Measure full-screen charging draws",enabled) {
                RenderDiagnostics.setEnabled(this,!enabled)
                if(!enabled) lastRenderDiagnostic=null
                showTab()
            }
            body.addView(text("Enable, open full-screen charging during an active charge, then close it to review the measurement here. Results are held in memory for this app session only.",11,muted(),false),params(6,4))
            body.addView(text(lastRenderDiagnostic?.describe() ?: "No animated draws measured yet.",13,primary(),true),params(8,4))
            val snapshot=text("Tap below for a local device snapshot.",12,muted(),false)
            body.addView(snapshot,params(8,4))
            body.addView(action("Measure memory and thermal status") {
                snapshot.text=RenderDiagnostics.deviceSnapshot(this) + "\nDisplay: " + DisplayRefreshPolicy.snapshot(this).currentLabel
            },params(6,0))
            body.addView(text("Draw cadence and elapsed drawing time are CPU-side observations, not displayed FPS or GPU completion time. PSS is process memory, not total device memory. Battery drain and GPU profiling still require physical-device measurements.",11,muted(),false),params(8,0))
        }
        host.addView(diagnostics,params(0,10))

        val chargingExperience = settingsSection("CHARGING EXPERIENCE", false) { body ->
            body.addView(text("STYLE PREVIEW · SAMPLE DATA", 10, muted(), true))
            val preview = ChargingVisual(this, themeColors(), readableAccent()).apply {
                tag = "charge_style_preview"
                setStyle(ChargingExperience.style(this@MainActivity))
                setReading(ChargingReading(64, ChargingState.CHARGING, 28.4f, "Sample preview"))
                setForeground(screenResumed)
            }
            body.addView(preview, LinearLayout.LayoutParams(-1, dp(210)))
            ChargingStyle.values().forEach { style ->
                settingChoice(body, style.label, ChargingExperience.style(this) == style) {
                    ChargingExperience.setStyle(this, style)
                    WidgetUpdater.requestRefresh(this)
                    showTab()
                }
            }
            separator(body)
            val sound = ChargingExperience.soundEnabled(this)
            settingChoice(body, "Charging sounds", sound) {
                ChargingExperience.setSoundEnabled(this, !sound)
                chargeSounds?.close()
                chargeSounds = if (!sound && screenResumed) runCatching { ChargingSounds(this) }.getOrNull() else null
                showTab()
            }
            if (sound) {
                val styleSounds = ChargingExperience.styleSounds(this)
                settingChoice(body,"Sound follows charging style",styleSounds) {
                    ChargingExperience.setStyleSounds(this,!styleSounds); showTab()
                }
                body.addView(text(if(styleSounds) "Selected animation has its own synthesized tone." else "Classic connection, start and completion chimes.",11,muted(),false),params(4,4))
                val volumeLabel=text("Sound volume · "+ChargingExperience.soundVolume(this)+"%",12,primary(),true)
                body.addView(volumeLabel,params(8,0))
                body.addView(ElasticSeekBar(this).apply {
                    max=100
                    progress=ChargingExperience.soundVolume(this@MainActivity)
                    contentDescription="Charging sound volume"
                    progressTintList=android.content.res.ColorStateList.valueOf(accent())
                    thumbTintList=android.content.res.ColorStateList.valueOf(accent())
                    setOnSeekBarChangeListener(object: android.widget.SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(bar:android.widget.SeekBar?,value:Int,fromUser:Boolean) {
                            volumeLabel.text="Sound volume · "+value+"%"
                            if(fromUser) ChargingExperience.setSoundVolume(this@MainActivity,value)
                        }
                        override fun onStartTrackingTouch(bar:android.widget.SeekBar?)=Unit
                        override fun onStopTrackingTouch(bar:android.widget.SeekBar?)=Unit
                    })
                })
                body.addView(action("Preview charging sound") {
                    if (screenResumed) chargeSounds?.play(ChargingEvent.PREVIEW)
                }, params(6, 0))
            }
            val haptics=ChargingExperience.hapticsEnabled(this)
            settingChoice(body,"Charging haptic feedback",haptics) {
                ChargingExperience.setHapticsEnabled(this,!haptics); showTab()
            }
            if(haptics) body.addView(action("Preview haptic feedback") {
                if(screenResumed) ChargingHaptics.play(root,ChargingEvent.PREVIEW)
            },params(6,0))
            body.addView(text("Optional foreground-only feedback for connecting, starting and completing a charge. Sounds respect silent mode; both respect Do Not Disturb and battery saver. Haptics respect system touch feedback.", 11, muted(), false), params(8, 0))
        }
        host.addView(chargingExperience, params(0, 10))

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
            updateStatus = text("Checking GitHub Releases…", 17, primary(), true)
            updateNotes = text("Signed updates are verified before Android\u0027s installer opens.", 12, muted(), false)
            updateProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100; visibility = View.GONE
                progressTintList = android.content.res.ColorStateList.valueOf(readableAccent())
                indeterminateTintList = android.content.res.ColorStateList.valueOf(readableAccent())
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(border())
                contentDescription = "Update download progress"
            }
            updateButton = action("Check for updates") { updateButtonPressed() }
            updateCancel = action("Cancel download") { cancelUpdate() }.apply { visibility = View.GONE }
            body.addView(updateStatus)
            body.addView(updateNotes, params(5, 8))
            body.addView(updateProgress, params(0, 8))
            body.addView(updateButton)
            body.addView(updateCancel, params(0, 6))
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
        fun updateHeader(show: Boolean) {
            header.isSelected = show
            header.contentDescription = title + if (show) ", collapse" else ", expand"
            indicator.text = if (show) "−" else "+"
        }
        updateHeader(currentExpanded)
        header.setOnClickListener {
            val show = body.visibility != View.VISIBLE
            settingsExpanded[title] = show
            if (MotionPolicy.enabled(this) && host.isAttachedToWindow) {
                android.transition.TransitionManager.endTransitions(host)
                android.transition.TransitionManager.beginDelayedTransition(host,
                    android.transition.TransitionSet().apply {
                        ordering = android.transition.TransitionSet.ORDERING_TOGETHER
                        addTransition(android.transition.ChangeBounds())
                        addTransition(android.transition.Fade().addTarget(body))
                        duration = 280L
                        interpolator = MotionPolicy.easing
                    })
            }
            body.visibility = if (show) View.VISIBLE else View.GONE
            updateHeader(show)
        }
        section.addView(header)
        section.addView(body)
        return section
    }

    private fun option(parent: LinearLayout, title: String, mode: Int) {
        settingChoice(parent, title, WidgetPreferences.trackingMode(this) == mode) {
            WidgetPreferences.setTrackingMode(this, mode); WidgetUpdater.requestRefresh(this); showTab()
        }
    }

    private fun settingChoice(parent: LinearLayout, title: String, selected: Boolean, action: () -> Unit) {
        parent.addView(text((if (selected) "●  " else "○  ") + title, 13,
            if (selected) accent() else primary(), true).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = shape(if (selected) androidx.core.graphics.ColorUtils.setAlphaComponent(accent(), 34) else panel(), 12, border())
            isFocusable = true
            isSelected = selected
            contentDescription = title + if (selected) ", selected" else ""
            setOnClickListener { action() }
        }, params(6, 0))
    }

    private fun updateButtonPressed() {
        if (verifyingUpdate || updateCheckInFlight) return
        val id = UpdateManager.savedDownloadId(this)
        val state = if (id > 0L) UpdateManager.downloadState(this, id) else null
        when {
            state?.status == DownloadManager.STATUS_SUCCESSFUL -> installUpdate(id)
            UpdateManager.isActiveDownload(state?.status) || state?.status == UpdateManager.STATUS_QUERY_UNAVAILABLE -> restoreUpdateState()
            else -> {
                if (id > 0L && !UpdateManager.clearDownload(this, id)) {
                    restoreUpdateState()
                    return
                }
                if (release != null) downloadUpdate() else checkUpdates(true)
            }
        }
    }

    private fun cancelUpdate() {
        if (verifyingUpdate || downloadId <= 0L) return
        handler.removeCallbacks(downloadPoll)
        val selected = downloadId
        if (!UpdateManager.clearDownload(this, selected, requireRemoval = true)) {
            restoreUpdateState()
            if (selected == UpdateManager.savedDownloadId(this)) updateNotes.text = "Android could not cancel the download. Try again."
            return
        }
        downloadId = -1L
        restoreUpdateState()
    }

    private fun renderUpdateCheckResult() {
        if (!::updateStatus.isInitialized || tab != 4 || verifyingUpdate) return
        if (UpdateManager.savedDownloadId(this) > 0L) {
            restoreUpdateState()
            return
        }
        updateProgress.visibility = View.GONE
        updateCancel.visibility = View.GONE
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
        val now = android.os.SystemClock.elapsedRealtime()
        if (updateCheckInFlight) return
        if (!show && hasUpdateCheck && now - lastUpdateCheckAt in 0L until 5 * 60_000L) {
            renderUpdateCheckResult()
            return
        }
        updateStatus.text = "Checking latest signed release…"
        updateNotes.text = "Looking for a newer published version."
        updateCancel.visibility = View.GONE
        updateCheckInFlight = true
        updateButton.isEnabled = false
        UpdateManager.checkLatest(this) { found, error ->
            runOnUiThread {
                updateCheckInFlight = false
                hasUpdateCheck = true
                lastUpdateCheckAt = android.os.SystemClock.elapsedRealtime()
                lastUpdateError = error
                release = found
                if (!isFinishing && !isDestroyed) renderUpdateCheckResult()
            }
        }
    }

    private fun downloadUpdate() {
        val found = release ?: return checkUpdates(true)
        try {
            downloadId = UpdateManager.enqueueDownload(this, found)
            restoreUpdateState()
        } catch (e: Exception) {
            updateStatus.text = "Download could not start"; updateNotes.text = e.message ?: "Try again."
            updateButton.text = "Try again"; updateButton.isEnabled = true
        }
    }

    private fun renderActiveDownload(state: UpdateDownloadState) {
        updateProgress.visibility = if (state.hasKnownTotal || MotionPolicy.enabled(this)) View.VISIBLE else View.GONE
        updateProgress.isIndeterminate = !state.hasKnownTotal && MotionPolicy.enabled(this)
        if (state.hasKnownTotal) updateProgress.progress = state.boundedProgress
        updateStatus.text = state.activeTitle
        val done = android.text.format.Formatter.formatShortFileSize(this, state.downloadedBytes.coerceAtLeast(0L))
        val total = if (state.hasKnownTotal) " / " + android.text.format.Formatter.formatShortFileSize(this, state.totalBytes) else ""
        updateNotes.text = "$done$total downloaded · continues in background"
        updateButton.text = "Downloading…"
        updateButton.isEnabled = false
        updateCancel.text = "Cancel download"
        updateCancel.visibility = View.VISIBLE
    }

    private fun scheduleDownloadPoll() {
        handler.removeCallbacks(downloadPoll)
        if (screenResumed && tab == 4 && !verifyingUpdate) handler.post(downloadPoll)
    }

    private val downloadPoll = object : Runnable {
        override fun run() {
            if (!screenResumed || tab != 4 || downloadId <= 0L || !::updateStatus.isInitialized) return
            if (downloadId != UpdateManager.savedDownloadId(this@MainActivity)) {
                restoreUpdateState()
                return
            }
            val state = UpdateManager.downloadState(this@MainActivity, downloadId)
            if (UpdateManager.isActiveDownload(state?.status)) {
                state?.let { renderActiveDownload(it) }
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
            updateCancel.visibility = View.GONE
            updateProgress.visibility = if (MotionPolicy.enabled(this)) View.VISIBLE else View.GONE
            updateProgress.isIndeterminate = MotionPolicy.enabled(this)
            return
        }
        val id = UpdateManager.savedDownloadId(this)
        downloadId = id
        val state = if (id > 0L) UpdateManager.downloadState(this, id) else null
        updateCancel.visibility = View.GONE
        when {
            state?.status == DownloadManager.STATUS_SUCCESSFUL -> {
                updateStatus.text = "Downloaded update is ready"
                updateNotes.text = "The APK checksum, version and signing identity will be verified before installation."
                updateProgress.visibility = View.GONE
                updateButton.text = if (packageManager.canRequestPackageInstalls()) "Install update" else "Allow installation"
                updateButton.isEnabled = true
                updateCancel.text = "Discard download"
                updateCancel.visibility = View.VISIBLE
            }
            UpdateManager.isActiveDownload(state?.status) -> {
                downloadId = id
                state?.let { renderActiveDownload(it) }
                updateButton.text = "Downloading…"
                updateButton.isEnabled = false
                scheduleDownloadPoll()
            }
            state?.status == UpdateManager.STATUS_QUERY_UNAVAILABLE -> {
                updateProgress.visibility = View.GONE
                updateStatus.text = "Download status temporarily unavailable"
                updateNotes.text = "Your download has not been discarded. Retry the status check or cancel it."
                updateButton.text = "Retry status"
                updateButton.isEnabled = true
                updateCancel.text = "Cancel download"
                updateCancel.visibility = View.VISIBLE
            }
            id > 0L -> {
                if (!UpdateManager.clearDownload(this, id)) {
                    restoreUpdateState()
                    return
                }
                downloadId = -1L
                updateProgress.visibility = View.GONE
                updateStatus.text = "Download interrupted or unavailable"
                updateNotes.text = if (state?.status == DownloadManager.STATUS_FAILED) state.failureDescription
                    else "Check your connection and retry. No update was installed."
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
        updateCancel.visibility = View.GONE
        updateStatus.text = "Verifying APK checksum…"
        updateNotes.text = "Checking checksum, package, version and signing certificate."
        updateProgress.visibility = if (MotionPolicy.enabled(this)) View.VISIBLE else View.GONE
        updateProgress.isIndeterminate = MotionPolicy.enabled(this)
        val appContext = applicationContext
        val request = UpdateInstallRequest(updateInstallEpoch, pageGeneration)
        Thread {
            val result = runCatching { UpdateManager.verifyForInstall(appContext, id) }
            runOnUiThread {
                verifyingUpdate = false
                val verified = result.getOrNull()
                val failure = result.exceptionOrNull()
                val stillCurrent = id == UpdateManager.savedDownloadId(appContext)
                val mayPresent = screenResumed && !isFinishing && !isDestroyed && tab == 4
                if (verified == null) {
                    // Only permanent validation failures invalidate these exact bytes.
                    val discarded = failure is InvalidUpdateException && stillCurrent &&
                        UpdateManager.clearDownload(appContext, id)
                    if (mayPresent) {
                        if (!stillCurrent || failure is StaleUpdateException) {
                            restoreUpdateState()
                        } else {
                            restoreUpdateState()
                            updateProgress.visibility = View.GONE
                            updateStatus.text = if (discarded) "APK verification failed" else "Could not verify update"
                            updateNotes.text = failure?.message ?: "Try again."
                            updateButton.text = if (discarded) "Download again" else "Retry verification"
                            updateButton.isEnabled = true
                        }
                    }
                    return@runOnUiThread
                }
                // Never open a package installer on top of another Activity or app.
                if (!request.canPresent(updateInstallEpoch, pageGeneration, mayPresent, hasWindowFocus(), stillCurrent)) {
                    UpdateManager.discardVerified(verified)
                    if (mayPresent) restoreUpdateState()
                    return@runOnUiThread
                }
                updateProgress.visibility = View.GONE
                try {
                    UpdateManager.launchInstaller(this, verified)
                    updateStatus.text = "Confirm the update in Android's installer"
                    updateButton.text = "Install update"
                } catch (e: Exception) {
                    UpdateManager.discardVerified(verified)
                    restoreUpdateState()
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
                val weeklyUsage = UsageAnalytics.weeklySummary(this)
                weeklyUsage.screen.forEach { day ->
                    add("Screen time", day.date?.toString() ?: day.label, "Recorded daily total", day.display,
                        if (day.millis == null) "No observed interval" else if (day.complete) "Observed coverage" else "Partial event coverage")
                }
                val appDates = weeklyUsage.screen.firstOrNull()?.date?.let { first ->
                    "$first to ${weeklyUsage.screen.last().date}"
                }.orEmpty()
                if (weeklyUsage.screen.isEmpty()) add("Screen time", "", "History", "Unavailable", "Usage access unavailable")
                if (weeklyUsage.apps.isEmpty()) add("App usage · seven local dates", appDates, "History", "No records", "No completed foreground intervals available")
                weeklyUsage.apps.forEach { app ->
                    add("App usage · seven local dates", appDates, app.name, SotCalculator.formattedTime(app.millis),
                        app.packageName + "; recorded foreground intervals only; history may be incomplete")
                }
                val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                ChargeTracker.sessions(this).forEach { session ->
                    add("Charging session", dateFormat.format(java.util.Date(session.startedAt)), "Validated peak battery-side power",
                        if (session.peakWatts > 0f) String.format(Locale.US, "%.2f W", session.peakWatts) else "Unavailable",
                        "Duration=" + session.durationLabel + "; durationBasis=" + session.durationBasis.label +
                            "; endReason=" + session.endReason.label + "; charger=" + session.charger +
                            "; pauseObserved=" + (session.pauseObserved?.let { if (it) "Yes" else "Not observed" } ?: "Unavailable") +
                            "; startTemperature=" + (session.startTemperatureC?.let { String.format(Locale.US, "%.1f °C", it) } ?: "Unavailable") +
                            "; endTemperature=" + (session.endTemperatureC?.let { String.format(Locale.US, "%.1f °C", it) } ?: "Unavailable") +
                            "; start=" + ChargeSession.levelLabel(session.startLevel) +
                            "; end=" + ChargeSession.levelLabel(session.endLevel) +
                            "; legacyUnverifiedPeak=" + (session.legacyPeakWatts?.let { String.format(Locale.US, "%.2f W", it) } ?: "Unavailable") +
                            "; observedCounterChange=" + (session.chargeGainMah?.let { String.format(Locale.US, "%+.1f mAh", it) } ?: "Unavailable") +
                            "; observedLevelRate=" + (session.observedRate?.let { String.format(Locale.US, "%.1f pp/hour", it) } ?: "Unavailable"))
                }
                ChargeTracker.chargerProfiles(this).forEach { profile ->
                    add("Charger profile", "", profile.label, if (profile.peakWatts > 0f) String.format(Locale.US, "%.2f W", profile.peakWatts) else "Unavailable",
                        "Sessions=" + profile.count +
                            "; legacyUnverifiedPeak=" + (profile.legacyPeakWatts?.let { String.format(Locale.US, "%.2f W", it) } ?: "Unavailable"))
                }
                add("Battery", exportedAt, "Validated all-time battery-side peak", ChargeTracker.peakEver(this).takeIf { it > 0f }?.let { String.format(Locale.US, "%.2f W", it) } ?: "Unavailable",
                    "LegacyUnverifiedPeak=" + (ChargeTracker.legacyPeakEver(this)?.let { String.format(Locale.US, "%.2f W", it) } ?: "Unavailable"))
                add("Battery", exportedAt, "Level", if (snapshot.level >= 0) snapshot.level.toString() + "%" else "Unavailable")
                add("Battery", exportedAt, "Health state", BatteryMonitor.healthLabel(snapshot.health))
                add("Battery", exportedAt, "Temperature", if (snapshot.hasTemperature) String.format(Locale.US, "%.1f °C", snapshot.temperatureC) else "Unavailable")
                add("Battery", exportedAt, "Remaining charge counter", snapshot.remainingChargeUah?.let { String.format(Locale.US, "%.1f mAh", it / 1000.0) } ?: "Unavailable")
                add("Battery", exportedAt, "Voltage", if (snapshot.hasVoltage) String.format(Locale.US, "%.3f V", snapshot.voltageV) else "Unavailable")
                add("Battery", exportedAt, "Current", reportedCurrent(snapshot))
                add("Battery", exportedAt, "Hardware cycle count", if (snapshot.cycleCount >= 0) snapshot.cycleCount.toString() else "Not exposed")
                add("Battery", exportedAt, "Estimated equivalent cycles", String.format(Locale.US, "%.2f", ChargeTracker.estimatedEquivalentCycles(this)))
                BatteryHistory.samples(this).forEach { sample ->
                    add("Battery history", dateFormat.format(java.util.Date(sample.timestamp)), "Battery level",
                        sample.level.toString() + "%",
                        String.format(Locale.US, "Temperature=%s; Voltage=%s; ReportedSignedCurrent=%s; ValidatedChargingPower=%s; Source=%s; Counter=%s; LegacyUnverifiedPower=%s; IntervalProvenance=%s",
                            sample.observedTemperatureC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "Unavailable", if (sample.voltageV > 0f) String.format(Locale.US, "%.3fV", sample.voltageV) else "Unavailable",
                            sample.reportedSignedCurrentMa?.let { String.format(Locale.US, "%.1fmA", it) } ?: "Unavailable",
                            sample.validatedChargingPowerW?.let { String.format(Locale.US, "%.2fW", it) } ?: "Unavailable", sample.source,
                            sample.chargeCounterUah?.let { String.format(Locale.US, "%.1fmAh", it / 1000.0) } ?: "Unavailable",
                             sample.unverifiedRecordedPowerW?.let { String.format(Locale.US, "%.2fW", it) } ?: "Unavailable",
                            if (sample.hasIntervalProvenance) "Recorded elapsed/sequence evidence" else "Legacy wall timestamp only"))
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

    private fun refreshValues(raw: BatterySnapshot = BatteryMonitor.read(this)) {
        if (!::host.isInitialized) return
        val b = ChargeTracker.presentationSnapshot(this, raw)
        refreshChargeObservationControls()
        if (screenResumed) {
            val event = chargeEvents.update(b)
            if (event != null) {
                val visibleView = chargingDialog?.window?.decorView ?: root
                if (visibleView.isShown && visibleView.hasWindowFocus()) {
                    chargeSounds?.play(event,activeShowcaseStyle ?: ChargingExperience.style(this))
                    ChargingHaptics.play(visibleView,event)
                }
            }
        }
        val chargingReading = ChargingReading.from(b)
        host.findViewWithTag<ChargingVisual>("charge_visual")?.apply {
            setReading(chargingReading)
            setForeground(screenResumed)
            refreshRenderPolicy()
        }
        host.findViewWithTag<ChargingVisual>("charge_style_preview")?.apply {
            setForeground(screenResumed)
            refreshRenderPolicy()
        }
        chargingFullVisual?.apply {
            setReading(chargingReading)
            setForeground(screenResumed)
            refreshRenderPolicy()
        }
        chargingFullStatus?.let { view ->
            val next = chargingReading.stateText + " · " +
                if (b.hasTemperature) String.format(Locale.US, "%.1f°C", b.temperatureC) else "Temperature unavailable"
            if(view.text.toString()!=next) view.text=next
        }
        status.text = (if (!b.observationAvailable) chargingReading.stateText else if (b.plugged != 0) "● " + chargingReading.stateText else "○ On battery") +
            "   ·   " + if (b.level >= 0) b.level.toString() + "%" else "Level unavailable"
        val allowed = SotCalculator.hasUsageAccess(this)
        val now = System.currentTimeMillis()
        val displayNow=android.os.SystemClock.elapsedRealtime()
        if(screenResumed && displayNow-lastDisplayPolicyAt>=15_000L) {
            lastDisplayPolicyAt=displayNow
            DisplayRefreshPolicy.apply(this)
        }
        val widgetChargeKey = ChargeObservationWindow.PresentationKey.from(b)
        if (widgetChargeKey != lastWidgetChargeKey || (b.observationAvailable && now - lastWidgetRefreshAt >= 30_000L)) {
            lastWidgetChargeKey = widgetChargeKey
            lastWidgetRefreshAt = now
            WidgetUpdater.requestRefresh(this)
        }
        val chargeBoundary = ChargeTracker.lastChargeEndedAt(this)
        if (chargeBoundary != cachedChargeBoundary) {
            cachedChargeBoundary = chargeBoundary
            sotReconciledAt = 0L
        }
        val dayStart = SotCalculator.midnight(now)
        if (cachedDayStart != dayStart || (sotReconciledAt != 0L &&
            kotlin.math.abs((now - sotReconciledWallAt) - (displayNow - sotReconciledAt)) > 2_000L)) {
            // Reset at local midnight, time-zone/clock changes and elapsed-time discontinuities.
            sotReconciledAt = 0L
        }
        if (allowed && (sotReconciledAt == 0L || displayNow - sotReconciledAt >= 30_000L)) {
            val readings = SotCalculator.readings(this, setOf(WidgetPreferences.SINCE_MIDNIGHT,
                WidgetPreferences.SINCE_FULL_CHARGE, WidgetPreferences.SINCE_RESTART))
            cachedTodaySot = readings.getValue(WidgetPreferences.SINCE_MIDNIGHT)
            cachedChargeSot = readings.getValue(WidgetPreferences.SINCE_FULL_CHARGE)
            cachedBootSot = readings.getValue(WidgetPreferences.SINCE_RESTART)
            cachedDayStart = dayStart
            sotReconciledAt = displayNow
            sotReconciledWallAt = now
        } else if (!allowed) {
            sotReconciledAt = 0L
        }
        val interactive = (getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive
        fun observed(reading: ScreenTimeReading): Long? = if (!allowed) null else reading.millis?.let {
            it + if (reading.live && interactive) (displayNow - sotReconciledAt).coerceAtLeast(0L) else 0L
        }
        fun timer(reading: ScreenTimeReading): String = if (!allowed) "Access needed" else
            observed(reading)?.let { duration(it) } ?: "No records"
        val today = observed(cachedTodaySot)
        put("sot_today", timer(cachedTodaySot))
        put("sot_today_detail", if (today == null) "No screen-time records available" else if (cachedTodaySot.complete)
            "Screen-on time today" else "Recorded screen-on time · partial history")
        put("sot_charge", if (!b.observationAvailable) "Charge state unavailable" else if (b.plugged != 0) "Connected"
            else if (!allowed) "Access needed" else if (chargeBoundary > 0L) timer(cachedChargeSot) else "No charge data")
        put("sot_boot", timer(cachedBootSot))
        host.findViewWithTag<LiquidTimeCapsule>("glass_capsule")?.let { capsule ->
            val chargeKnown = chargeBoundary > 0L
            val label = when (glassPeriod) {
                WidgetPreferences.SINCE_RESTART -> "SINCE RESTART"
                WidgetPreferences.SINCE_FULL_CHARGE -> if (!b.observationAvailable) "CHARGE STATE" else if (b.plugged != 0) "CURRENT CHARGE" else "SINCE LAST CHARGE"
                else -> "TODAY"
            }
            val reading = when {
                glassPeriod == WidgetPreferences.SINCE_FULL_CHARGE && !b.observationAvailable -> "Unavailable"
                glassPeriod == WidgetPreferences.SINCE_FULL_CHARGE && b.plugged != 0 -> chargingReading.levelText
                !allowed -> "Access needed"
                glassPeriod == WidgetPreferences.SINCE_FULL_CHARGE && !chargeKnown -> "No charge data"
                glassPeriod == WidgetPreferences.SINCE_FULL_CHARGE -> timer(cachedChargeSot)
                glassPeriod == WidgetPreferences.SINCE_RESTART -> timer(cachedBootSot)
                else -> timer(cachedTodaySot)
            }
            capsule.setReading(label, reading)
        }
        val goalPercent = if (today != null) (today / WidgetPreferences.goalMillis(this).toFloat() * 100f).coerceIn(0f, 100f) else 0f
        put("sot_goal", if (today != null) String.format(Locale.US, "%.0f%%", goalPercent) else "—")
        host.findViewWithTag<GoalOrbitView>("sot_goal_orbit")?.setGoal(if (today != null) goalPercent / 100f else null)
        host.findViewWithTag<ProgressBar>("sot_goal_progress")?.apply {
            val next = goalPercent.toInt()
            if (progress != next) setProgress(next, MotionPolicy.enabled(this@MainActivity))
            contentDescription = if (today != null) "Daily screen-time goal: ${next} percent recorded" else "Daily screen-time goal unavailable"
        }
        put("overview_power", chargePower(b)); put("overview_voltage", if (b.hasVoltage) String.format(Locale.US, "%.2f V", b.voltageV) else "Unavailable")
        put("overview_level", if (b.level >= 0) b.level.toString() + "%" else "—")
        put("overview_temp", if (b.hasTemperature) String.format(Locale.US, "%.1f°C", b.temperatureC) else "Unavailable")
        put("charge_power", chargePower(b)); put("charge_voltage", if (b.hasVoltage) String.format(Locale.US, "%.2f V", b.voltageV) else "Unavailable")
        put("charge_current", reportedCurrent(b))
        put("charge_sensor_note", when {
            !b.observationAvailable -> "Current charge state is unavailable. Existing session data is retained."
            b.plugged == 0 -> "Connect power to track a charging session."
            chargingReading.state == ChargingState.FULL -> "Battery reports fully charged."
            chargingReading.state != ChargingState.CHARGING -> "Connected; waiting for an explicit charging status."
            b.chargingPowerW == null -> "Device does not report usable charging power. Raw current may be unreliable; level and session progress remain available."
            else -> "Estimated battery-side power using positive net current and reported voltage."
        })
        put("charge_gain", if (!b.observationAvailable) "Unavailable" else ChargeTracker.sessionGain(this, b.level)?.let { String.format(Locale.US, "%+d pp", it) } ?: "No active session")
        put("charge_counter_gain", ChargeTracker.sessionChargeGainMah(this, b)?.let { String.format(Locale.US, "%+.1f mAh", it) } ?: "Unavailable")
        put("charge_rate", if (!b.observationAvailable) "Unavailable" else ChargeTracker.sessionObservedRate(this, b)?.let { String.format(Locale.US, "%.1f pp/hour", it) } ?: if (ChargeTracker.isChargingSessionActive(this)) {
            if (ChargeTracker.sessionDurationMs(this) == null) "Time unavailable" else "Collecting readings…"
        } else "No active session")
        put("charge_count", ChargeTracker.sessionCount(this).toString())
        put("peak_charger", ChargeTracker.peakCharger(this))
        put("charge_source", if (b.observationAvailable) b.source else "Unavailable")
        val start = ChargeTracker.sessionStart(this)
        put("charge_duration", if (!b.observationAvailable) "Unavailable" else if (start > 0L) ChargeTracker.sessionDurationMs(this)?.let { duration(it) } ?: "Unavailable" else "No active session")
        put("peak_ever", ChargeTracker.peakEver(this).takeIf { it > 0f }?.let { String.format(Locale.US, "%.1f W", it) } ?: "Not recorded")
        put("peak_session", ChargeTracker.currentSessionPeak(this).takeIf { start > 0L && it > 0f }?.let { String.format(Locale.US, "%.1f W", it) } ?: "Not recorded")
        put("battery_level", if (b.level in 0..100) b.level.toString() + "%" else "—")
        host.findViewWithTag<GoalOrbitView>("battery_level_orbit")?.apply {
            setGoal(if (b.level in 0..100) b.level / 100f else null)
            contentDescription = if (b.level in 0..100) "Battery level ${b.level} percent" else "Battery level unavailable"
        }
        put("battery_voltage_live", if (b.hasVoltage) String.format(Locale.US, "%.2f V", b.voltageV) else "Unavailable")
        put("battery_current_live", reportedCurrent(b))
        put("battery_health", BatteryMonitor.healthLabel(b.health))
        put("battery_temp", if (b.hasTemperature) String.format(Locale.US, "%.1f °C", b.temperatureC) else "Unavailable")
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
        val detailRange = usageRange
        dialogContent.addView(text("RECORDED USAGE · " + detailRange.caption(), 10, muted(), true))
        val loading = text("Loading daily usage…", 12, muted(), false)
        dialogContent.addView(loading, params(10, 8))
        val dialog = android.app.AlertDialog.Builder(this,dialogTheme())
            .setView(dialogContent)
            .setPositiveButton("App info") { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + app.packageName)))
            }
            .setNegativeButton("Close", null)
            .show()
        styleAlert(dialog)
        val context = applicationContext
        val job = analyticsExecutor.submit {
            val result = runCatching {
                RangeAnalytics.usage(context, detailRange, app.packageName, maxApps = 0).selectedApp.map { slice ->
                    TrendPoint(slice.bucket.label, slice.millis?.toFloat(), slice.millis?.let { SotCalculator.formattedTime(it) } ?: "No records", "Recorded foreground time · incomplete history possible")
                }
            }
            if (Thread.currentThread().isInterrupted) return@submit
            runOnUiThread {
                if (isDestroyed || isFinishing || !dialog.isShowing) return@runOnUiThread
                val daily = result.getOrNull()
                if (daily.isNullOrEmpty()) {
                    loading.text = "No daily usage records available."
                } else {
                    dialogContent.removeView(loading)
                    dialogContent.addView(InteractiveTrendView(this, daily, themeColors(), readableAccent()), params(10, 8))
                }
            }
        }
        dialog.setOnDismissListener { job.cancel(true) }
    }

    private fun put(tag: String, value: String) {
        host.findViewWithTag<TextView>(tag)?.let { view ->
            val old = view.text.toString()
            if (old == value) return@let
            view.text = value
            // Do not animate the one-second timer or imply intermediate sensor readings.
            if (tag in setOf("overview_level", "battery_level", "overview_power", "charge_power", "peak_session", "peak_ever", "sot_goal")
                && old != "—" && !old.isBlank()) MotionPolicy.metricChange(view)
        }
    }
    private fun metricPair(parent: LinearLayout, first: String, firstTag: String, second: String, secondTag: String) {
        val config=resources.configuration
        val sideBySide= config.screenWidthDp >= 360*config.fontScale.coerceAtLeast(1f)
        if(!sideBySide) {
            metric(parent,"—",first,18,primary(),firstTag)
            metric(parent,"—",second,18,primary(),secondTag)
            return
        }
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.TOP }
        val left=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        val right=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        metric(left,"—",first,18,primary(),firstTag)
        metric(right,"—",second,18,primary(),secondTag)
        row.addView(left,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(8) })
        row.addView(right,LinearLayout.LayoutParams(0,-2,1f))
        parent.addView(row,LinearLayout.LayoutParams(-1,-2))
    }
    private fun metric(parent: LinearLayout, value: String, caption: String, size: Int, color: Int, tag: String?) {
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(9), 0, dp(4)) }
        val v = text(value, size, color, true).apply { fontFeatureSettings = "tnum" }; if (tag != null) v.tag = tag
        column.addView(v); column.addView(text(caption, 12, muted(), false)); parent.addView(column)
    }
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(15), dp(16), dp(15))
        background = if (isGlass()) {
            glassSurface(21)
        } else if (WidgetPreferences.theme(this@MainActivity) == WidgetPreferences.LUMINOUS) {
            android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF25203C.toInt(), panel())).apply { cornerRadius = dp(21).toFloat(); setStroke(dp(1), border()) }
        } else shape(panel(), if (WidgetPreferences.theme(this@MainActivity) == WidgetPreferences.NEO_PIXEL) 12 else 21, border())
    }
    private fun text(value: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = value; textSize = size.toFloat(); includeFontPadding = false
        setTextColor(if (color == Color.WHITE && isLight()) Color.rgb(15, 23, 42) else if (color == accent() && isLight()) readableAccent() else color)
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL), if (bold) 600 else 400, false)
    }
    private fun action(title: String, click: () -> Unit) = text(title, 13, Color.BLACK, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(12), dp(13), dp(12), dp(13))
        background = if (isGlass()) android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33FFFFFF), glassSurface(15, true), shape(Color.WHITE, 15, Color.WHITE))
        else ripple(accent(), 15, accent())
        minimumHeight = dp(48); isFocusable = true; setOnClickListener { click() }
        if (isGlass()) ConnectedCardMotion.installPress(this)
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
    private fun isGlass() = WidgetPreferences.theme(this) == WidgetPreferences.LIQUID_GLASS
    private fun glassSurface(radius: Int, tinted: Boolean = false) =
        GlassSurfaceDrawable(this, themeColors(), accent(), dp(radius).toFloat(), tinted)
    private fun isLight() = WidgetPreferences.theme(this) == WidgetPreferences.LIGHT
    private fun themeColors() = SotTheme.colors(WidgetPreferences.theme(this))
    private fun panel() = themeColors().panel
    private fun border() = themeColors().border
    private fun primary() = themeColors().primary
    private fun muted() = themeColors().secondary
    private fun accent() = SotTheme.accent(WidgetPreferences.accent(this))
    private fun showBatterySensorReport() {
        val report=runCatching { BatteryMonitor.sensorReport(this) }.getOrElse { "Unable to read battery sensor diagnostics." }
        val dialog=android.app.AlertDialog.Builder(this, dialogTheme())
            .setTitle("Battery sensor report")
            .setMessage(report)
            .setNegativeButton("Close",null)
            .setPositiveButton("Copy report") { _,_ ->
                val clipboard=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Battery sensor report",report))
            }.create()
        dialog.show()
        styleAlert(dialog)
    }
    private fun dialogTheme(): Int = if(isLight()) android.R.style.Theme_Material_Light_Dialog_Alert else android.R.style.Theme_Material_Dialog_Alert
    private fun styleAlert(dialog: android.app.AlertDialog) {
        if(isGlass()) GlassDialogs.apply(this,dialog)
        dialog.findViewById<TextView>(android.R.id.message)?.apply {
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            setTextColor(primary())
        }
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(readableAccent())
        dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.setTextColor(readableAccent())
    }
    private fun reportedCurrent(b: BatterySnapshot): String = b.signedCurrentMa?.let {
        String.format(Locale.US, "%.1f mA", it) +
            if ((!b.observationAvailable || b.plugged != 0) && b.chargingPowerW == null) " (unverified)" else ""
    } ?: "Unavailable"
    private fun chargePower(b: BatterySnapshot) = ChargingReading.from(b).powerText
    private fun duration(ms: Long): String {
        val s = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600L, (s / 60L) % 60L, s % 60L)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
