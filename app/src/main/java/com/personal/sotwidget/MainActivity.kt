package com.personal.sotwidget

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.Gravity
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var accessStatus: TextView
    private lateinit var permissionDetails: TextView
    private lateinit var permissionButton: Button
    private lateinit var appInfoButton: Button
    private lateinit var sotValue: TextView
    private lateinit var modeDescription: TextView
    private lateinit var themeGroup: RadioGroup
    private lateinit var trackingGroup: RadioGroup
    private lateinit var heroCard: LinearLayout
    private lateinit var heroOrb: HeroProgressView
    private lateinit var heroTitle: TextView
    private lateinit var heroLabel: TextView
    private lateinit var heroStatus: TextView
    private lateinit var todayMetric: TextView
    private lateinit var periodMetric: TextView
    private lateinit var activeDot: View
    private lateinit var screenContent: LinearLayout
    private lateinit var widgetPreviewContainer: LinearLayout
    private lateinit var weeklyTrend: WeeklyTrendView
    private lateinit var appUsageContainer: LinearLayout
    private lateinit var chargeCycleStatus: TextView
    private lateinit var chargeCycleDuration: TextView
    private lateinit var chargeCycleDetails: TextView
    private lateinit var batteryTelemetry: TextView
    private lateinit var updateStatus: TextView
    private lateinit var updateNotes: TextView
    private lateinit var updateButton: Button
    private lateinit var updateProgress: android.widget.ProgressBar
    private var latestRelease: AppRelease? = null
    private var activeDownloadId: Long = -1L
    private val updateProgressRunnable = object : Runnable {
        override fun run() {
            refreshUpdateProgress()
            if (activeDownloadId > 0L) handler.postDelayed(this, 650L)
        }
    }
    private var activePulseAnimator: ObjectAnimator? = null
    private var heroRotationAnimator: ObjectAnimator? = null

    private var cachedMode = -1
    private var cachedWasCharging = false
    private var cachedSotMillis = 0L
    private var cachedTodayMillis = 0L
    private var cachedSinceBootMillis = 0L
    private var cachedSinceChargeMillis = 0L
    private var lastReconcileAt = 0L
    private var lastAnimatedMinute = Long.MIN_VALUE

    private val handler = Handler(Looper.getMainLooper())
    private val liveTicker = object : Runnable {
        override fun run() {
            if (::sotValue.isInitialized) refreshLiveValue()
            if (::chargeCycleDuration.isInitialized) refreshChargeCycleCard()
            if (::batteryTelemetry.isInitialized) refreshBatteryCard()
            handler.postDelayed(this, 1_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestHighestRefreshRate()
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        ChargeTracker.syncCurrentState(this)
        cachedMode = -1
        if (::accessStatus.isInitialized) refreshScreen()
        handler.removeCallbacks(liveTicker)
        handler.post(liveTicker)
        activePulseAnimator?.start()
        heroRotationAnimator?.start()
        if (::heroOrb.isInitialized) heroOrb.setProgress(currentDailyProgress(), true)
        if (::updateStatus.isInitialized) restoreUpdateState()
    }

    override fun onPause() {
        handler.removeCallbacks(liveTicker)
        handler.removeCallbacks(updateProgressRunnable)
        activePulseAnimator?.cancel()
        heroRotationAnimator?.cancel()
        super.onPause()
    }

    private fun requestHighestRefreshRate() {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val maxRate = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: return
            val attributes = window.attributes
            attributes.preferredRefreshRate = maxRate
            window.attributes = attributes
        }
    }

    private fun buildScreen() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(28))
            setBackgroundColor(Color.BLACK)
        }
        screenContent = content
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(content)
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, bars.top, view.paddingRight, bars.bottom)
            insets
        }

        content.addView(TextView(this).apply {
            text = "SOT WIDGET"
            textSize = 12f
            letterSpacing = 0.22f
            setTextColor(Color.rgb(0, 217, 245))
        })
        content.addView(TextView(this).apply {
            text = "Your screen time.\nEvery second, accounted for."
            textSize = 29f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(14), 0, dp(22))
        })

        accessStatus = TextView(this).apply {
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.LTGRAY)
        }
        content.addView(accessStatus)

        permissionDetails = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.rgb(145, 158, 170))
            setPadding(0, dp(6), 0, dp(8))
        }
        content.addView(permissionDetails)

        permissionButton = Button(this).apply {
            text = "Open Usage Access Settings"
            setOnClickListener {
                openSystemSettings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        }
        content.addView(permissionButton, marginParams(top = 8, bottom = 6))

        appInfoButton = Button(this).apply {
            text = "Open SOT Widget App Info"
            setOnClickListener {
                openSystemSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                })
            }
        }
        content.addView(appInfoButton, marginParams(bottom = 8))

        content.addView(TextView(this).apply {
            text = "Usage Access is a special app-op, not a normal Android runtime permission. If its switch is disabled, Android may be applying Restricted Settings to this installation. Only the system App Info screen can clear that restriction; SOT Widget cannot grant or bypass it. After changing the setting, return here and the status will refresh automatically."
            textSize = 11f
            setTextColor(Color.rgb(145, 158, 170))
            setPadding(0, dp(2), 0, dp(22))
        })

        content.addView(sectionLabel("CURRENT SCREEN-ON TIME"))
        sotValue = TextView(this).apply {
            textSize = 38f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(7), 0, dp(2))
        }
        content.addView(sotValue)
        modeDescription = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.rgb(145, 158, 170))
            setPadding(0, 0, 0, dp(26))
        }
        content.addView(modeDescription)
        content.removeView(sotValue)
        content.removeView(modeDescription)
        heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(8, 10, 14))
                cornerRadius = dp(30).toFloat()
                setStroke(dp(1), Color.rgb(31, 31, 31))
            }
        }
        heroOrb = HeroProgressView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(68), dp(68))
            setAccent(accentColor())
            setProgress((SotCalculator.todayMillis(this@MainActivity) / (8f * 60f * 60f * 1000f)).coerceIn(0f, 1f), false)
        }
        heroCard.addView(heroOrb)
        val heroText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), 0, 0, 0) }
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroTitle = TextView(this).apply {
            text = "SOT Widget"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val heroIcon = android.widget.ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        }
        headerRow.addView(heroIcon, LinearLayout.LayoutParams(dp(22), dp(22)))
        heroTitle.setPadding(dp(7), 0, 0, 0)
        headerRow.addView(heroTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        heroStatus = TextView(this).apply {
            text = "● Active"
            textSize = 10f
            setTextColor(Color.rgb(34, 197, 94))
            setPadding(dp(7), dp(4), dp(7), dp(4))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(0x2216A34A)
            }
        }
        headerRow.addView(heroStatus)
        heroText.addView(headerRow)
        heroLabel = sectionLabel("LIVE SCREEN-ON TIME")
        heroText.addView(heroLabel)
        heroText.addView(sotValue)
        heroText.addView(modeDescription)
        todayMetric = metricText("Today  00:00:00")
        periodMetric = metricText("Since charge  00:00:00")
        heroText.addView(todayMetric)
        heroText.addView(periodMetric)
        heroCard.addView(heroText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        content.addView(heroCard, marginParams(top = 8, bottom = 22))
        heroRotationAnimator = ObjectAnimator.ofFloat(heroOrb, View.ROTATION, 0f, 360f).apply {
            duration = 22000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = android.view.animation.LinearInterpolator()
        }
        applyHeroTheme()
        activeDot = View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(34,197,94))
            }
            layoutParams = LinearLayout.LayoutParams(dp(7), dp(7))
        }
        heroText.addView(activeDot, 0)
        activePulseAnimator = ObjectAnimator.ofFloat(activeDot, View.ALPHA, 0.35f, 1f).apply {
            duration = 900L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
        }

        content.addView(sectionLabel("CHARGING CYCLE"))
        val chargeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(11, 15, 20)); cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.rgb(35, 43, 53))
            }
        }
        chargeCycleStatus = TextView(this).apply {
            textSize = 10f; letterSpacing = 0.12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(0, 217, 245))
        }
        chargeCycleDuration = TextView(this).apply {
            textSize = 25f; setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE); setPadding(0, dp(5), 0, dp(3))
        }
        chargeCycleDetails = TextView(this).apply {
            textSize = 11f; setTextColor(Color.rgb(145, 158, 170))
        }
        chargeCard.addView(chargeCycleStatus)
        chargeCard.addView(chargeCycleDuration)
        chargeCard.addView(chargeCycleDetails)
        content.addView(chargeCard, marginParams(top = 5, bottom = 22))
        refreshChargeCycleCard()
        content.addView(sectionLabel("BATTERY INTELLIGENCE"))
        batteryTelemetry = TextView(this).apply {
            textSize = 12f; setTextColor(Color.rgb(225, 232, 240))
            setLineSpacing(dp(5).toFloat(), 1f); setPadding(dp(16), dp(15), dp(16), dp(15))
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.rgb(11, 15, 20)); cornerRadius = dp(22).toFloat(); setStroke(dp(1), Color.rgb(35, 43, 53)) }
        }
        content.addView(batteryTelemetry, marginParams(top = 5, bottom = 22))
        refreshBatteryCard()

        content.addView(sectionLabel("LAST 7 DAYS"))
        weeklyTrend = WeeklyTrendView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(142)
            )
            setData(emptyList(), accentColor(), SotCalculator.hasUsageAccess(this@MainActivity))
        }
        content.addView(weeklyTrend, marginParams(top = 4, bottom = 22))

        content.addView(sectionLabel("APP USAGE TODAY"))
        appUsageContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(appUsageContainer, marginParams(top = 5, bottom = 22))
        renderAppUsage(emptyList(), SotCalculator.hasUsageAccess(this))

        content.addView(sectionLabel("TRACKING PERIOD"))
        trackingGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setOnCheckedChangeListener { _, checkedId ->
                val mode = when (checkedId) {
                    102 -> WidgetPreferences.SINCE_RESTART
                    103 -> WidgetPreferences.SINCE_FULL_CHARGE
                    else -> WidgetPreferences.SINCE_MIDNIGHT
                }
                android.transition.TransitionManager.beginDelayedTransition(content,
                    android.transition.AutoTransition().apply { duration = 280L })
                WidgetPreferences.setTrackingMode(this@MainActivity, mode)
                cachedMode = -1
                refreshScreen()
                heroOrb.setProgress(currentDailyProgress(), true)
            }
        }
        listOf("Since midnight", "Since phone restart", "Since last charge").forEachIndexed { index, label ->
            trackingGroup.addView(RadioButton(this).apply {
                id = 101 + index
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 217, 245))
                setPadding(0, dp(4), 0, dp(4))
            })
        }
        content.addView(trackingGroup, marginParams(bottom = 8))
        styleOptionGroup(trackingGroup)
        content.addView(TextView(this).apply {
            text = "Full-charge tracking starts when the phone is connected to power at 100%. The app checks periodically while a widget is installed."
            textSize = 11f
            setTextColor(Color.rgb(125, 137, 149))
            setPadding(dp(2), dp(2), 0, dp(22))
        })

        content.addView(sectionLabel("WIDGET APPEARANCE"))
        themeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setOnCheckedChangeListener { _, checkedId ->
                val selected = when (checkedId) {
                    202 -> WidgetPreferences.LIGHT
                    203 -> WidgetPreferences.LIQUID_GLASS
                    204 -> WidgetPreferences.NEO_PIXEL
                    205 -> WidgetPreferences.LUMINOUS
                    else -> WidgetPreferences.AMOLED
                }
                android.transition.TransitionManager.beginDelayedTransition(content,
                    android.transition.AutoTransition().apply { duration = 240L })
                WidgetPreferences.setTheme(this@MainActivity, selected)
                applyHeroTheme()
                applyAppTheme()
                renderWidgetPreviews()
                WidgetUpdater.refresh(this@MainActivity)
            }
        }
        listOf("Obsidian AMOLED", "Light", "Liquid Glass", "Neo Pixel", "Luminous").forEachIndexed { index, label ->
            themeGroup.addView(RadioButton(this).apply {
                id = 201 + index
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 217, 245))
                setPadding(0, dp(4), 0, dp(4))
            })
        }
        content.addView(themeGroup, marginParams(bottom = 18))
        styleOptionGroup(themeGroup)

        content.addView(sectionLabel("ACCENT COLOUR"))
        val accentGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setOnCheckedChangeListener { _, id ->
                val accent = when (id) {
                    302 -> WidgetPreferences.ACCENT_EMERALD
                    303 -> WidgetPreferences.ACCENT_VIOLET
                    304 -> WidgetPreferences.ACCENT_AMBER
                    else -> WidgetPreferences.ACCENT_CYAN
                }
                android.transition.TransitionManager.beginDelayedTransition(content,
                    android.transition.AutoTransition().apply { duration = 240L })
                WidgetPreferences.setAccent(this@MainActivity, accent)
                applyHeroTheme()
                heroOrb.setProgress(currentDailyProgress(), true)
                renderWidgetPreviews()
                WidgetUpdater.refresh(this@MainActivity)
            }
        }
        listOf("Electric Cyan", "Emerald", "Violet", "Amber").forEachIndexed { index, label ->
            accentGroup.addView(RadioButton(this).apply {
                id = 301 + index
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 217, 245))
                setPadding(0, dp(4), 0, dp(4))
            })
        }
        content.addView(accentGroup, marginParams(bottom = 18))
        styleOptionGroup(accentGroup)

        content.addView(sectionLabel("WIDGET CORNERS"))
        val cornerGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setOnCheckedChangeListener { _, id ->
                val corner = when (id) {
                    401 -> WidgetPreferences.CORNER_SOFT
                    403 -> WidgetPreferences.CORNER_PILL
                    else -> WidgetPreferences.CORNER_ROUNDED
                }
                WidgetPreferences.setCorner(this@MainActivity, corner)
                WidgetUpdater.refresh(this@MainActivity)
            }
        }
        listOf("Soft", "Rounded", "Pill").forEachIndexed { index, label ->
            cornerGroup.addView(RadioButton(this).apply {
                id = 401 + index
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 217, 245))
                setPadding(0, dp(4), 0, dp(4))
            })
        }
        content.addView(cornerGroup, marginParams(bottom = 18))
        styleOptionGroup(cornerGroup)

        content.addView(sectionLabel("WIDGET STYLE PREVIEW"))
        widgetPreviewContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(widgetPreviewContainer, marginParams(bottom = 20))
        renderWidgetPreviews()

        content.addView(sectionLabel("APP UPDATES"))
        val updateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF0B0E13.toInt())
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), 0xFF202630.toInt())
            }
        }
        updateStatus = TextView(this).apply {
            text = "Checking for updates…"
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        updateNotes = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.rgb(145, 158, 170))
            setPadding(0, dp(7), 0, dp(8))
            visibility = View.GONE
        }
        updateProgress = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }
        updateButton = Button(this).apply {
            text = "Check for updates"
            setOnClickListener {
                val id = UpdateManager.savedDownloadId(this@MainActivity)
                val state = if (id > 0L) UpdateManager.downloadState(this@MainActivity, id) else null
                when {
                    state?.status == android.app.DownloadManager.STATUS_SUCCESSFUL -> installDownloadedUpdate(id)
                    latestRelease != null -> startUpdateDownload()
                    else -> checkForUpdates(true)
                }
            }
        }
        updateCard.addView(updateStatus)
        updateCard.addView(updateNotes)
        updateCard.addView(updateProgress)
        updateCard.addView(updateButton, marginParams(top = 8))
        content.addView(updateCard, marginParams(top = 4, bottom = 20))

        content.addView(TextView(this).apply {
            text = "SOT Widget reads Android's system screen-interactive events. No always-on foreground service is used."
            textSize = 11f
            setTextColor(Color.rgb(125, 137, 149))
            setPadding(0, dp(24), 0, 0)
        })

        setContentView(scroll)
        animateContent(content)
        trackingGroup.check(101 + WidgetPreferences.trackingMode(this))
        themeGroup.check(201 + WidgetPreferences.theme(this))
        accentGroup.check(301 + WidgetPreferences.accent(this))
        cornerGroup.check(401 + WidgetPreferences.corner(this))
        applyAppTheme()
        renderWidgetPreviews()
        addTactileFeedback(permissionButton)
        addTactileFeedback(appInfoButton)
        addTactileFeedback(updateButton)
        listOf(trackingGroup, themeGroup, accentGroup, cornerGroup).forEach { group ->
            for (index in 0 until group.childCount) addTactileFeedback(group.getChildAt(index))
        }
        refreshScreen()
    }

    private fun restoreUpdateState() {
        val id = UpdateManager.savedDownloadId(this)
        if (id > 0L) {
            activeDownloadId = id
            val state = UpdateManager.downloadState(this, id)
            if (state != null && state.status == android.app.DownloadManager.STATUS_SUCCESSFUL) {
                updateProgress.visibility = View.VISIBLE
                updateProgress.progress = 100
                updateStatus.text = "Update downloaded · ready for verification"
                updateButton.text = "Install update"
                updateButton.isEnabled = true
                updateButton.setOnClickListener { installDownloadedUpdate(id) }
                return
            }
            if (state != null && (state.status == android.app.DownloadManager.STATUS_RUNNING ||
                    state.status == android.app.DownloadManager.STATUS_PENDING ||
                    state.status == android.app.DownloadManager.STATUS_PAUSED)) {
                updateProgress.visibility = View.VISIBLE
                updateButton.text = "Downloading…"
                updateButton.isEnabled = false
                handler.removeCallbacks(updateProgressRunnable)
                handler.post(updateProgressRunnable)
                return
            }
            UpdateManager.clearDownload(this)
            activeDownloadId = -1L
        }
        if (latestRelease == null) checkForUpdates(false)
    }

    private fun checkForUpdates(showChecking: Boolean) {
        if (showChecking) {
            updateStatus.text = "Checking GitHub Releases…"
            updateButton.isEnabled = false
        }
        UpdateManager.checkLatest(this) { release, error ->
            runOnUiThread {
                updateButton.isEnabled = true
                if (error != null) {
                    updateStatus.text = "Couldn't check for updates"
                    updateNotes.text = error
                    updateNotes.visibility = View.VISIBLE
                    updateButton.text = "Try again"
                    latestRelease = null
                } else if (release == null) {
                    latestRelease = null
                    updateStatus.text = "You're up to date"
                    updateNotes.text = "Version ${BuildConfig.VERSION_NAME} · GitHub Releases"
                    updateNotes.visibility = View.VISIBLE
                    updateButton.text = "Check again"
                } else {
                    latestRelease = release
                    updateStatus.text = "Version ${release.versionName} is available"
                    val size = android.text.format.Formatter.formatShortFileSize(this, release.sizeBytes)
                    updateNotes.text = "${size} download · ${release.notes.ifBlank { "Bug fixes and improvements." }.take(420)}"
                    updateNotes.visibility = View.VISIBLE
                    updateButton.text = "Download update"
                }
            }
        }
    }

    private fun startUpdateDownload() {
        val release = latestRelease ?: run {
            checkForUpdates(true)
            return
        }
        try {
            activeDownloadId = UpdateManager.enqueueDownload(this, release)
            updateStatus.text = "Preparing ${release.versionName}…"
            updateButton.text = "Downloading…"
            updateButton.isEnabled = false
            updateProgress.visibility = View.VISIBLE
            updateProgress.progress = 0
            handler.removeCallbacks(updateProgressRunnable)
            handler.post(updateProgressRunnable)
        } catch (error: Exception) {
            updateStatus.text = "Couldn't start the download"
            updateNotes.text = error.message ?: "Please try again."
            updateNotes.visibility = View.VISIBLE
            updateButton.text = "Try again"
            updateButton.isEnabled = true
        }
    }

    private fun refreshUpdateProgress() {
        if (activeDownloadId <= 0L || !::updateProgress.isInitialized) return
        val state = UpdateManager.downloadState(this, activeDownloadId) ?: return
        when (state.status) {
            android.app.DownloadManager.STATUS_PENDING,
            android.app.DownloadManager.STATUS_PAUSED -> {
                updateStatus.text = "Waiting for network…"
                updateProgress.isIndeterminate = true
            }
            android.app.DownloadManager.STATUS_RUNNING -> {
                updateProgress.isIndeterminate = false
                updateProgress.progress = state.progress
                val downloaded = android.text.format.Formatter.formatShortFileSize(this, state.downloadedBytes)
                val total = android.text.format.Formatter.formatShortFileSize(this, state.totalBytes)
                updateStatus.text = "Downloading update · ${state.progress}%  (${downloaded} / ${total})"
            }
            android.app.DownloadManager.STATUS_SUCCESSFUL -> {
                handler.removeCallbacks(updateProgressRunnable)
                updateProgress.isIndeterminate = false
                updateProgress.progress = 100
                updateStatus.text = "Download complete"
                updateNotes.text = "The APK's SHA-256 checksum will be verified before Android's installer opens."
                updateNotes.visibility = View.VISIBLE
                updateButton.text = "Install update"
                updateButton.isEnabled = true
                val completedId = activeDownloadId
                activeDownloadId = -1L
                updateButton.setOnClickListener { installDownloadedUpdate(completedId) }
            }
            android.app.DownloadManager.STATUS_FAILED -> {
                handler.removeCallbacks(updateProgressRunnable)
                activeDownloadId = -1L
                UpdateManager.clearDownload(this)
                updateProgress.isIndeterminate = false
                updateStatus.text = "Download failed"
                updateNotes.text = "Check your connection and try again."
                updateButton.text = "Download again"
                updateButton.isEnabled = true
            }
        }
    }

    private fun installDownloadedUpdate(id: Long) {
        if (android.os.Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            updateStatus.text = "Allow SOT Widget to install its downloaded update"
            updateButton.text = "Allow install permission"
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                updateNotes.text = "Open Android Settings → Special app access → Install unknown apps."
                updateNotes.visibility = View.VISIBLE
            }
            return
        }
        updateButton.isEnabled = false
        updateStatus.text = "Verifying update…"
        Thread {
            val verified = UpdateManager.verifyDownloadedApk(this, id)
            runOnUiThread {
                if (!verified) {
                    updateStatus.text = "Update verification failed"
                    updateNotes.text = "The downloaded APK did not match GitHub's SHA-256 checksum. It was not installed. Download it again."
                    updateNotes.visibility = View.VISIBLE
                    updateButton.text = "Download again"
                    updateButton.isEnabled = true
                    UpdateManager.clearDownload(this)
                    activeDownloadId = -1L
                    latestRelease?.let { updateButton.setOnClickListener { startUpdateDownload() } }
                    return@runOnUiThread
                }
                try {
                    UpdateManager.launchInstaller(this, id)
                    UpdateManager.clearDownload(this)
                    activeDownloadId = -1L
                    updateStatus.text = "Complete the update in Android's installer"
                    updateButton.text = "Installer opened"
                } catch (error: Exception) {
                    updateStatus.text = "Couldn't open Android installer"
                    updateNotes.text = error.message ?: "Try installing again."
                    updateNotes.visibility = View.VISIBLE
                    updateButton.isEnabled = true
                }
            }
        }.start()
    }

    private fun styleOptionGroup(group: RadioGroup) {
        group.setPadding(dp(10), dp(8), dp(10), dp(8))
        group.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFF0B0E13.toInt())
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), 0xFF202630.toInt())
        }
        for (index in 0 until group.childCount) {
            val option = group.getChildAt(index)
            option.minimumHeight = dp(48)
            option.setPadding(dp(12), dp(9), dp(12), dp(9))
            option.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF11161D.toInt())
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), 0xFF252D38.toInt())
            }
            val params = option.layoutParams as? RadioGroup.LayoutParams
                ?: RadioGroup.LayoutParams(
                    RadioGroup.LayoutParams.MATCH_PARENT,
                    RadioGroup.LayoutParams.WRAP_CONTENT
                )
            params.width = RadioGroup.LayoutParams.MATCH_PARENT
            params.bottomMargin = dp(5)
            option.layoutParams = params
        }
    }

    private fun animateContent(container: LinearLayout) {
        SotMotion.enterChildren(this, container, dp(14))
    }

    private fun metricText(value: String) = TextView(this).apply {
        text = value
        textSize = 10f
        setTextColor(Color.rgb(170, 180, 190))
        setPadding(0, dp(2), 0, 0)
    }

    private fun currentDailyProgress(): Float {
        if (!SotCalculator.hasUsageAccess(this)) return 0f
        val today = cachedTodayMillis + (System.currentTimeMillis() - lastReconcileAt).coerceAtLeast(0L)
        return (today / (8f * 60f * 60f * 1000f)).coerceIn(0f, 1f)
    }

    private fun accentColor(): Int = when (WidgetPreferences.accent(this)) {
        WidgetPreferences.ACCENT_EMERALD -> Color.rgb(52, 211, 153)
        WidgetPreferences.ACCENT_VIOLET -> Color.rgb(167, 139, 250)
        WidgetPreferences.ACCENT_AMBER -> Color.rgb(251, 191, 36)
        else -> Color.rgb(0, 217, 245)
    }

    private fun applyHeroTheme() {
        val theme = WidgetPreferences.theme(this)
        val light = theme == WidgetPreferences.LIGHT
        val glass = theme == WidgetPreferences.LIQUID_GLASS
        val pixel = theme == WidgetPreferences.NEO_PIXEL
        val luminous = theme == WidgetPreferences.LUMINOUS
        val bg = when {
            light -> Color.WHITE
            glass -> Color.rgb(27, 38, 49)
            luminous -> Color.rgb(18, 13, 34)
            else -> Color.BLACK
        }
        val border = when {
            light -> Color.rgb(226, 232, 240)
            glass -> 0x66FFFFFF
            pixel -> Color.rgb(42, 255, 210)
            luminous -> Color.rgb(119, 83, 191)
            else -> Color.rgb(31, 31, 31)
        }
        heroCard.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            when {
                glass -> intArrayOf(0xF01B2734.toInt(), 0xE8111822.toInt())
                luminous -> intArrayOf(0xFF28184A.toInt(), 0xFF10172E.toInt(), 0xFF321A48.toInt())
                pixel -> intArrayOf(0xFF071512.toInt(), 0xFF030807.toInt())
                else -> intArrayOf(bg, bg)
            }
        ).apply {
            cornerRadius = dp(if (pixel) 18 else 30).toFloat()
            setStroke(dp(if (pixel) 2 else 1), border)
        }
        val primary = if (light) Color.rgb(15, 23, 42) else Color.WHITE
        val secondary = when {
            light -> Color.rgb(71, 85, 105)
            pixel -> Color.rgb(132, 190, 176)
            luminous -> Color.rgb(207, 190, 235)
            else -> Color.rgb(170, 180, 190)
        }
        heroTitle.setTextColor(primary)
        heroLabel.setTextColor(secondary)
        heroStatus.setTextColor(Color.rgb(34, 197, 94))
        sotValue.setTextColor(primary)
        modeDescription.setTextColor(secondary)
        todayMetric.setTextColor(secondary)
        periodMetric.setTextColor(secondary)
        heroOrb.setAccent(if (pixel) Color.rgb(93, 255, 214) else if (luminous) Color.rgb(193, 126, 255) else accentColor())
    }


    private fun applyAppTheme() {
        if (!::screenContent.isInitialized) return
        val theme = WidgetPreferences.theme(this)
        val light = theme == WidgetPreferences.LIGHT
        val bg = when (theme) {
            WidgetPreferences.LIGHT -> Color.rgb(246, 248, 252)
            WidgetPreferences.LIQUID_GLASS -> Color.rgb(8, 15, 24)
            WidgetPreferences.NEO_PIXEL -> Color.rgb(2, 9, 7)
            WidgetPreferences.LUMINOUS -> Color.rgb(13, 9, 25)
            else -> Color.BLACK
        }
        val surface = when (theme) {
            WidgetPreferences.LIGHT -> Color.WHITE
            WidgetPreferences.LIQUID_GLASS -> Color.rgb(25, 37, 51)
            WidgetPreferences.NEO_PIXEL -> Color.rgb(5, 19, 15)
            WidgetPreferences.LUMINOUS -> Color.rgb(29, 20, 48)
            else -> Color.rgb(11, 14, 19)
        }
        val border = when (theme) {
            WidgetPreferences.LIGHT -> Color.rgb(224, 231, 240)
            WidgetPreferences.LIQUID_GLASS -> 0x66FFFFFF
            WidgetPreferences.NEO_PIXEL -> Color.rgb(35, 105, 86)
            WidgetPreferences.LUMINOUS -> Color.rgb(91, 66, 133)
            else -> Color.rgb(35, 42, 52)
        }
        val primary = if (light) Color.rgb(15, 23, 42) else Color.rgb(245, 247, 250)
        val secondary = if (light) Color.rgb(82, 96, 116) else Color.rgb(145, 158, 174)
        screenContent.setBackgroundColor(bg)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        fun style(view: View) {
            when (view) {
                is RadioGroup -> view.background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(surface); cornerRadius = dp(20).toFloat(); setStroke(dp(1), border)
                }
                is RadioButton -> {
                    view.setTextColor(primary)
                    view.buttonTintList = android.content.res.ColorStateList.valueOf(
                        if (theme == WidgetPreferences.NEO_PIXEL) Color.rgb(45, 255, 210)
                        else if (theme == WidgetPreferences.LUMINOUS) Color.rgb(190, 137, 255)
                        else accentColor()
                    )
                    view.background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(if (view.isChecked) {
                            if (theme == WidgetPreferences.NEO_PIXEL) 0xFF0B2921.toInt()
                            else if (theme == WidgetPreferences.LUMINOUS) 0xFF39265B.toInt()
                            else if (light) 0xFFEAF0F8.toInt() else 0xFF17212B.toInt()
                        } else surface)
                        cornerRadius = dp(13).toFloat()
                        setStroke(dp(1), if (view.isChecked) border else Color.TRANSPARENT)
                    }
                }
                is TextView -> if (view !== heroTitle && view !== heroLabel &&
                    view !== heroStatus && view !== sotValue && view !== modeDescription &&
                    view !== todayMetric && view !== periodMetric && view !== accessStatus) {
                    view.setTextColor(if (view.textSize <= 11.5f) secondary else primary)
                }
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) style(view.getChildAt(i))
            }
        }
        style(screenContent)
        if (::accessStatus.isInitialized) {
            accessStatus.setTextColor(if (SotCalculator.hasUsageAccess(this))
                Color.rgb(48, 190, 160) else Color.rgb(230, 166, 70))
        }
        if (::heroCard.isInitialized) applyHeroTheme()
    }

    private fun renderWidgetPreviews() {
        if (!::widgetPreviewContainer.isInitialized) return
        widgetPreviewContainer.removeAllViews()
        val theme = WidgetPreferences.theme(this)
        val light = theme == WidgetPreferences.LIGHT
        val accent = when (theme) {
            WidgetPreferences.NEO_PIXEL -> Color.rgb(45, 255, 210)
            WidgetPreferences.LUMINOUS -> Color.rgb(190, 137, 255)
            else -> accentColor()
        }
        val surface = when (theme) {
            WidgetPreferences.LIGHT -> Color.WHITE
            WidgetPreferences.LIQUID_GLASS -> Color.rgb(28, 42, 57)
            WidgetPreferences.NEO_PIXEL -> Color.rgb(4, 20, 15)
            WidgetPreferences.LUMINOUS -> Color.rgb(35, 23, 57)
            else -> Color.rgb(10, 13, 18)
        }
        val primary = if (light) Color.rgb(15, 23, 42) else Color.WHITE
        val secondary = if (light) Color.rgb(82, 96, 116) else Color.rgb(157, 169, 183)
        fun addPreview(title: String, body: View) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), dp(11), dp(13), dp(11))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(surface); cornerRadius = dp(20).toFloat()
                    setStroke(dp(1), if (light) Color.rgb(224, 231, 240) else 0x33FFFFFF)
                }
                addView(TextView(this@MainActivity).apply {
                    text = title; textSize = 10f; letterSpacing = 0.1f
                    setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(secondary)
                })
                addView(body, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(9) })
            }
            widgetPreviewContainer.addView(card, marginParams(bottom = 8))
        }
        val compact = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(surface); cornerRadius = dp(28).toFloat(); setStroke(dp(1), accent)
            }
            addView(View(this@MainActivity).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(accent)
                }
            }, LinearLayout.LayoutParams(dp(8), dp(8)))
            addView(TextView(this@MainActivity).apply {
                text = "  TODAY · LIVE"; textSize = 9f; setTextColor(secondary)
            })
            addView(TextView(this@MainActivity).apply {
                text = "  04:28:16"; textSize = 17f
                setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(primary)
            })
        }
        addPreview("COMPACT PILL  ·  2 × 1", compact)
        val ring = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            addView(HeroProgressView(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
                setAccent(accent); setProgress(0.56f, false)
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
                addView(TextView(this@MainActivity).apply {
                    text = "SCREEN ON TIME"; textSize = 9f; setTextColor(secondary)
                })
                addView(TextView(this@MainActivity).apply {
                    text = "04:28:16"; textSize = 21f
                    setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(primary)
                })
                addView(TextView(this@MainActivity).apply {
                    text = "56% OF DAILY GOAL"; textSize = 9f; setTextColor(secondary)
                })
            })
        }
        addPreview("NEON RING  ·  2 × 2", ring)
        val live = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(8), dp(10), dp(8))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = "SOT WIDGET"; textSize = 10f
                    setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(primary)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(this@MainActivity).apply {
                    text = "● ACTIVE"; textSize = 9f; setTextColor(accent)
                })
            })
            addView(TextView(this@MainActivity).apply {
                text = "04:28:16"; textSize = 24f
                setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(primary)
                setPadding(0, dp(6), 0, dp(4))
            })
            addView(TextView(this@MainActivity).apply {
                text = "TODAY  04:28:16     SINCE CHARGE  09:42:03"
                textSize = 9f; setTextColor(secondary)
            })
        }
        addPreview("LIVE ACTIVITY CARD  ·  4 × 2", live)
    }

    private fun addTactileFeedback(view: View) {
        SotMotion.installPressFeedback(this, view)
    }

    private fun sectionLabel(value: String) = TextView(this).apply {
        text = value
        textSize = 10f
        letterSpacing = 0.14f
        setTextColor(Color.rgb(145, 158, 170))
        setPadding(0, 0, 0, dp(5))
    }

    private fun refreshScreen() {
        val mode = SotCalculator.usageAccessMode(this)
        val allowed = mode == android.app.AppOpsManager.MODE_ALLOWED
        accessStatus.text = if (allowed) "●  Usage Access: Granted" else "○  Usage Access: Not granted"
        accessStatus.setTextColor(if (allowed) Color.rgb(48, 213, 200) else Color.rgb(255, 183, 77))
        permissionDetails.text = when (mode) {
            android.app.AppOpsManager.MODE_IGNORED ->
                "Android is currently ignoring Usage Access for this app."
            android.app.AppOpsManager.MODE_ERRORED ->
                "Android is denying Usage Access for this app."
            android.app.AppOpsManager.MODE_DEFAULT ->
                "Android has not enabled the Usage Access app-op for this app."
            else -> if (allowed) "Android's Usage Access app-op is enabled. Screen-time tracking can read system interactive events."
                else "Android returned app-op mode $mode. Open system settings to review access."
        }
        permissionButton.visibility = if (allowed) View.GONE else View.VISIBLE
        appInfoButton.visibility = if (allowed) View.GONE else View.VISIBLE
        refreshLiveValue()
        refreshBatteryCard()
        loadWeeklyTrend()
        loadAppUsage()
        WidgetUpdater.refresh(this)
    }

    private fun openSystemSettings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                })
            } catch (_: Exception) {
                accessStatus.text = "Unable to open Android Settings"
            }
        }
    }



    private fun loadAppUsage() {
        if (!::appUsageContainer.isInitialized) return
        if (!SotCalculator.hasUsageAccess(this)) {
            renderAppUsage(emptyList(), false)
            return
        }
        renderAppUsage(emptyList(), true)
        Thread {
            val result = try { SotCalculator.todayAppUsage(this, 6) } catch (_: Exception) { emptyList() }
            runOnUiThread {
                if (::appUsageContainer.isInitialized) renderAppUsage(result, true)
            }
        }.start()
    }

    private fun renderAppUsage(items: List<SotCalculator.AppUsage>, access: Boolean) {
        if (!::appUsageContainer.isInitialized) return
        appUsageContainer.removeAllViews()
        val theme = WidgetPreferences.theme(this)
        val light = theme == WidgetPreferences.LIGHT
        val surface = when (theme) {
            WidgetPreferences.LIGHT -> Color.WHITE
            WidgetPreferences.LIQUID_GLASS -> Color.rgb(25, 37, 51)
            WidgetPreferences.NEO_PIXEL -> Color.rgb(5, 19, 15)
            WidgetPreferences.LUMINOUS -> Color.rgb(29, 20, 48)
            else -> Color.rgb(11, 14, 19)
        }
        val primary = if (light) Color.rgb(15, 23, 42) else Color.rgb(245, 247, 250)
        val secondary = if (light) Color.rgb(82, 96, 116) else Color.rgb(145, 158, 174)
        val accent = accentColor()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(surface); cornerRadius = dp(20).toFloat()
                setStroke(dp(1), if (light) Color.rgb(224, 231, 240) else 0x33FFFFFF)
            }
        }
        if (!access) {
            card.addView(TextView(this).apply {
                text = "Usage Access is needed to show app-wise foreground time."
                textSize = 12f; setTextColor(secondary)
            })
        } else if (items.isEmpty()) {
            card.addView(TextView(this).apply {
                text = "No app usage recorded yet today."
                textSize = 12f; setTextColor(secondary)
            })
        } else {
            val maxDuration = items.maxOf { it.totalMillis }.coerceAtLeast(1L)
            items.forEachIndexed { index, item ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, if (index == 0) 0 else dp(12), 0, dp(10))
                }
                val labels = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                labels.addView(TextView(this@MainActivity).apply {
                    text = item.appName; textSize = 13f
                    setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(primary)
                    maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                labels.addView(TextView(this@MainActivity).apply {
                    text = formatDuration(item.totalMillis); textSize = 12f
                    setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(secondary)
                })
                row.addView(labels)
                val track = android.widget.FrameLayout(this).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(if (light) 0xFFE8EDF4.toInt() else 0xFF26313D.toInt())
                        cornerRadius = dp(5).toFloat()
                    }
                }
                val fill = View(this).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(accent); cornerRadius = dp(5).toFloat()
                    }
                }
                track.addView(fill, android.widget.FrameLayout.LayoutParams(
                    0, dp(5), Gravity.START or Gravity.CENTER_VERTICAL
                ).apply {
                    width = (resources.displayMetrics.widthPixels - dp(74)) *
                        (item.totalMillis.toFloat() / maxDuration).coerceIn(0f, 1f).toInt()
                })
                row.addView(track, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(5)
                ).apply { topMargin = dp(8) })
                card.addView(row)
            }
        }
        card.addView(TextView(this).apply {
            text = "Foreground time today · separate from total screen-on time"
            textSize = 10f; setTextColor(secondary); setPadding(0, dp(7), 0, 0)
        })
        appUsageContainer.addView(card)
    }

    private fun formatClockDuration(milliseconds: Long): String {
        val seconds = milliseconds / 1000L
        val hours = seconds / 3600L
        val minutes = (seconds % 3600L) / 60L
        val remainder = seconds % 60L
        return String.format(java.util.Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, remainder)
    }

    private fun formatDuration(milliseconds: Long): String {
        val totalSeconds = milliseconds / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        return if (hours > 0L) String.format(java.util.Locale.getDefault(), "%dh %02dm", hours, minutes)
        else String.format(java.util.Locale.getDefault(), "%dm", minutes)
    }

    private fun loadWeeklyTrend() {
        if (!::weeklyTrend.isInitialized) return
        val allowed = SotCalculator.hasUsageAccess(this)
        if (!allowed) {
            weeklyTrend.setData(emptyList(), accentColor(), false)
            return
        }
        weeklyTrend.setData(emptyList(), accentColor(), true)
        Thread {
            val result = try { SotCalculator.weeklyTotals(this, 7) } catch (_: Exception) { emptyList() }
            runOnUiThread {
                if (::weeklyTrend.isInitialized) weeklyTrend.setData(result, accentColor(), true)
            }
        }.start()
    }

    private fun refreshBatteryCard() {
        if (!::batteryTelemetry.isInitialized) return
        val sample = BatteryIntelligence.recordSample(this)
        val power = sample.powerWatts?.let { String.format(java.util.Locale.getDefault(), "%.1f W", it) } ?: "—"
        val voltage = if (sample.voltageMv > 0) String.format(java.util.Locale.getDefault(), "%.2f V", sample.voltageMv / 1000f) else "—"
        val current = sample.currentMa?.let { "$it mA" } ?: "Unavailable"
        val temperature = sample.temperatureC?.let { String.format(java.util.Locale.getDefault(), "%.1f°C", it) } ?: "Unavailable"
        val peakEver = BatteryIntelligence.peakEver(this)
        val peakSession = if (sample.isCharging) BatteryIntelligence.peakThisSession(this) else BatteryIntelligence.peakLastSession(this)
        val peakEverText = if (peakEver > 0f) String.format(java.util.Locale.getDefault(), "%.1f W", peakEver) else "Collecting data"
        val peakSessionText = if (peakSession > 0f) String.format(java.util.Locale.getDefault(), "%.1f W", peakSession) else "—"
        val cycle = if (sample.cycleCount >= 0) sample.cycleCount.toString() else "Not exposed"
        val chargeCounter = sample.chargeCounterUah?.let { String.format(java.util.Locale.getDefault(), "%.0f mAh", it / 1000f) } ?: "Unavailable"
        batteryTelemetry.text = buildString {
            append(if (sample.isCharging) "⚡ CHARGING" else "◉ ON BATTERY"); append("   ·   "); append(if (sample.level >= 0) "${sample.level}%" else "—"); append("\n")
            append("POWER     $power       VOLTAGE     $voltage\n")
            append("CURRENT   $current     TEMP        $temperature\n")
            append("PEAK EVER   $peakEverText\nSESSION PEAK   $peakSessionText\n")
            append("BATTERY HEALTH   ${sample.healthLabel}\nCYCLE COUNT   $cycle       CHARGE COUNTER   $chargeCounter")
        }
        val light = WidgetPreferences.theme(this) == WidgetPreferences.LIGHT
        val surface = when (WidgetPreferences.theme(this)) { WidgetPreferences.LIGHT -> Color.WHITE; WidgetPreferences.LIQUID_GLASS -> Color.rgb(25,37,51); WidgetPreferences.NEO_PIXEL -> Color.rgb(5,19,15); WidgetPreferences.LUMINOUS -> Color.rgb(29,20,48); else -> Color.rgb(11,14,19) }
        batteryTelemetry.setTextColor(if (light) Color.rgb(30,41,59) else Color.rgb(225,232,240))
        batteryTelemetry.background = android.graphics.drawable.GradientDrawable().apply { setColor(surface); cornerRadius=dp(22).toFloat(); setStroke(dp(1), if(light) Color.rgb(224,231,240) else 0x33FFFFFF) }
    }
    private fun refreshChargeCycleCard() {
        if (!::chargeCycleStatus.isInitialized) return
        val snapshot = ChargeTracker.snapshot(this)
        val duration = if (snapshot.isCharging && snapshot.startedAt > 0L)
            (System.currentTimeMillis() - snapshot.startedAt).coerceAtLeast(0L)
            else snapshot.lastDurationMillis
        chargeCycleStatus.text = if (snapshot.isCharging) "● CHARGING NOW" else "LAST CHARGE SESSION"
        chargeCycleDuration.text = if (snapshot.isCharging || snapshot.lastChargeAt > 0L)
            formatClockDuration(duration) else "—"
        val battery = if (snapshot.batteryPercent >= 0) " · Battery ${snapshot.batteryPercent}%" else ""
        val cycle = "Charge cycles  ${snapshot.cycleCount}"
        val detail = when {
            snapshot.isCharging && snapshot.startedAt > 0L ->
                "Connected since " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(snapshot.startedAt))
            snapshot.lastChargeAt > 0L ->
                "Last unplugged " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(snapshot.lastChargeAt))
            else -> "A cycle is recorded whenever power is connected and disconnected"
        }
        chargeCycleDetails.text = cycle + battery + "\n" + detail
    }

    private fun refreshLiveValue() {
        if (!::sotValue.isInitialized) return
        val mode = WidgetPreferences.trackingMode(this)
        val now = System.currentTimeMillis()
        val allowed = SotCalculator.hasUsageAccess(this)
        val chargingNow = mode == WidgetPreferences.SINCE_LAST_CHARGE && WidgetPreferences.isCharging(this)

        if (mode != cachedMode || now - lastReconcileAt >= 30_000L || chargingNow != cachedWasCharging) {
            cachedSotMillis = if (allowed) SotCalculator.currentMillis(this, mode) else 0L
            cachedTodayMillis = if (allowed) SotCalculator.todayMillis(this) else 0L
            cachedSinceBootMillis = if (allowed) SotCalculator.currentMillis(this, WidgetPreferences.SINCE_RESTART) else 0L
            cachedSinceChargeMillis = if (allowed && WidgetPreferences.lastCharge(this) != 0L && !WidgetPreferences.isCharging(this))
                SotCalculator.currentMillis(this, WidgetPreferences.SINCE_LAST_CHARGE) else 0L
            cachedMode = mode
            cachedWasCharging = chargingNow
            lastReconcileAt = now
        }
        val elapsedSinceReconcile = if (chargingNow) 0L else (now - lastReconcileAt).coerceAtLeast(0L)
        val liveValue = if (allowed) cachedSotMillis + elapsedSinceReconcile else 0L

        val minuteBucket = liveValue / 60_000L
        sotValue.text = when {
            mode == WidgetPreferences.SINCE_LAST_CHARGE && WidgetPreferences.isCharging(this) -> "Charging"
            mode == WidgetPreferences.SINCE_LAST_CHARGE && WidgetPreferences.lastCharge(this) == 0L -> "—"
            else -> SotCalculator.formattedTime(liveValue)
        }
        if (minuteBucket != lastAnimatedMinute) {
            lastAnimatedMinute = minuteBucket
            heroOrb.setProgress(currentDailyProgress(), true)
            if (android.provider.Settings.Global.getFloat(
                    contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
                ) > 0f) {
                sotValue.animate().cancel()
                sotValue.scaleX = 0.985f
                sotValue.scaleY = 0.985f
                sotValue.alpha = 0.82f
                sotValue.animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(220L).start()
            }
        }
        todayMetric.text = "Today  " + SotCalculator.formattedTime(if (allowed) cachedTodayMillis + elapsedSinceReconcile else 0L)
        val sinceMode = if (mode == WidgetPreferences.SINCE_RESTART) WidgetPreferences.SINCE_RESTART else WidgetPreferences.SINCE_FULL_CHARGE
        val sinceLabel = if (sinceMode == WidgetPreferences.SINCE_RESTART) "Since boot" else "Since charge"
        val sinceValue = when {
            sinceMode == WidgetPreferences.SINCE_LAST_CHARGE && WidgetPreferences.isCharging(this) -> "Charging"
            sinceMode == WidgetPreferences.SINCE_LAST_CHARGE && WidgetPreferences.lastCharge(this) == 0L -> "—"
            else -> SotCalculator.formattedTime(if (allowed) (if (sinceMode == WidgetPreferences.SINCE_RESTART) cachedSinceBootMillis else cachedSinceChargeMillis) + elapsedSinceReconcile else 0L)
        }
        periodMetric.text = "$sinceLabel  $sinceValue"
        modeDescription.text = when (mode) {
            WidgetPreferences.SINCE_RESTART -> "Time accumulated since the latest device boot"
            WidgetPreferences.SINCE_LAST_CHARGE -> when {
                WidgetPreferences.isCharging(this) -> "Charging now · screen-on time resumes when power is disconnected"
                WidgetPreferences.lastCharge(this) == 0L -> "Connect and disconnect power once to begin this period"
                else -> "Time accumulated since the charger was last disconnected"
            }
            else -> "Live total since 12:00 AM"
        }
    }

    private fun marginParams(top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

class HeroProgressView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f * density
        color = 0x33222222
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f * density
        strokeCap = Paint.Cap.ROUND
    }
    private var progress = 0f
    private var accent = Color.CYAN
    private var animator: ValueAnimator? = null

    fun setAccent(color: Int) {
        accent = color
        arc.color = color
        arc.setShadowLayer(9f * density, 0f, 0f, color)
        invalidate()
    }

    fun setProgress(value: Float, animate: Boolean) {
        val target = value.coerceIn(0f, 1f)
        animator?.cancel()
        if (!animate) {
            progress = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = 650L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 7f * density
        val rect = RectF(pad, pad, width - pad, height - pad)
        canvas.drawArc(rect, 0f, 360f, false, track)
        canvas.drawArc(rect, -90f, 360f * progress, false, arc)
        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            alpha = 30
        }
        canvas.drawCircle(width / 2f, height / 2f, width.coerceAtMost(height) * 0.27f, centerPaint)
    }
}
