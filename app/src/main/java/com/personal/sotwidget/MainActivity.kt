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
    private var activePulseAnimator: ObjectAnimator? = null
    private var heroRotationAnimator: ObjectAnimator? = null

    private var cachedMode = -1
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
        ChargeTracker.recordIfFullAndPlugged(this)
        cachedMode = -1
        if (::accessStatus.isInitialized) refreshScreen()
        handler.removeCallbacks(liveTicker)
        handler.post(liveTicker)
        activePulseAnimator?.start()
        heroRotationAnimator?.start()
        if (::heroOrb.isInitialized) heroOrb.setProgress(currentDailyProgress(), true)
    }

    override fun onPause() {
        handler.removeCallbacks(liveTicker)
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
        listOf("Since midnight", "Since phone restart", "Since last full charge").forEachIndexed { index, label ->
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
                    else -> WidgetPreferences.AMOLED
                }
                android.transition.TransitionManager.beginDelayedTransition(content,
                    android.transition.AutoTransition().apply { duration = 240L })
                WidgetPreferences.setTheme(this@MainActivity, selected)
                applyHeroTheme()
                WidgetUpdater.refresh(this@MainActivity)
            }
        }
        listOf("Obsidian AMOLED", "Light", "Liquid Glass").forEachIndexed { index, label ->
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
        addTactileFeedback(permissionButton)
        addTactileFeedback(appInfoButton)
        listOf(trackingGroup, themeGroup, accentGroup, cornerGroup).forEach { group ->
            for (index in 0 until group.childCount) addTactileFeedback(group.getChildAt(index))
        }
        refreshScreen()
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
        val animationsEnabled = android.provider.Settings.Global.getFloat(
            contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) > 0f
        if (!animationsEnabled) return
        for (index in 0 until container.childCount) {
            val child = container.getChildAt(index)
            child.alpha = 0f
            child.translationY = dp(10).toFloat()
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((index * 28L).coerceAtMost(420L))
                .setDuration(300L)
                .start()
        }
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
        val bg = if (light) Color.WHITE else if (glass) Color.rgb(27, 38, 49) else Color.BLACK
        val border = if (light) Color.rgb(226, 232, 240) else if (glass) 0x66FFFFFF else Color.rgb(31, 31, 31)
        heroCard.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            if (glass) intArrayOf(0xF01B2734.toInt(), 0xE8111822.toInt()) else intArrayOf(bg, bg)
        ).apply {
            cornerRadius = dp(30).toFloat()
            setStroke(dp(1), border)
        }
        val primary = if (light) Color.rgb(15, 23, 42) else Color.WHITE
        val secondary = if (light) Color.rgb(71, 85, 105) else Color.rgb(170, 180, 190)
        heroTitle.setTextColor(primary)
        heroLabel.setTextColor(secondary)
        heroStatus.setTextColor(Color.rgb(34, 197, 94))
        sotValue.setTextColor(primary)
        modeDescription.setTextColor(secondary)
        todayMetric.setTextColor(secondary)
        periodMetric.setTextColor(secondary)
        heroOrb.setAccent(accentColor())
    }

    private fun addTactileFeedback(view: View) {
        view.setOnTouchListener { target, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN ->
                    target.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90L).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    target.animate().scaleX(1f).scaleY(1f).setDuration(180L)
                        .setInterpolator(android.view.animation.OvershootInterpolator()).start()
            }
            false
        }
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

    private fun refreshLiveValue() {
        if (!::sotValue.isInitialized) return
        val mode = WidgetPreferences.trackingMode(this)
        val now = System.currentTimeMillis()
        val allowed = SotCalculator.hasUsageAccess(this)

        if (mode != cachedMode || now - lastReconcileAt >= 30_000L) {
            cachedSotMillis = if (allowed) SotCalculator.currentMillis(this, mode) else 0L
            cachedTodayMillis = if (allowed) SotCalculator.todayMillis(this) else 0L
            cachedSinceBootMillis = if (allowed) SotCalculator.currentMillis(this, WidgetPreferences.SINCE_RESTART) else 0L
            cachedSinceChargeMillis = if (allowed && WidgetPreferences.lastFullCharge(this) != 0L)
                SotCalculator.currentMillis(this, WidgetPreferences.SINCE_FULL_CHARGE) else 0L
            cachedMode = mode
            lastReconcileAt = now
        }
        val elapsedSinceReconcile = (now - lastReconcileAt).coerceAtLeast(0L)
        val liveValue = if (allowed) cachedSotMillis + elapsedSinceReconcile else 0L

        val minuteBucket = liveValue / 60_000L
        sotValue.text = if (mode == WidgetPreferences.SINCE_FULL_CHARGE &&
            WidgetPreferences.lastFullCharge(this) == 0L) "—" else SotCalculator.formattedTime(liveValue)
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
        val sinceValue = if (sinceMode == WidgetPreferences.SINCE_FULL_CHARGE && WidgetPreferences.lastFullCharge(this) == 0L) "—"
            else SotCalculator.formattedTime(if (allowed) (if (sinceMode == WidgetPreferences.SINCE_RESTART) cachedSinceBootMillis else cachedSinceChargeMillis) + elapsedSinceReconcile else 0L)
        periodMetric.text = "$sinceLabel  $sinceValue"
        modeDescription.text = when (mode) {
            WidgetPreferences.SINCE_RESTART -> "Time accumulated since the latest device boot"
            WidgetPreferences.SINCE_FULL_CHARGE -> if (WidgetPreferences.lastFullCharge(this) == 0L)
                "Connect the phone to power at 100% to begin this period"
            else "Time accumulated since the last recorded full charge"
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
