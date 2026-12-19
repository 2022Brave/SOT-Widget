package com.personal.sotwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView

class WidgetConfigActivity : Activity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var opacityLabel: TextView
    private lateinit var opacitySlider: SeekBar
    private lateinit var modeGroup: RadioGroup
    private lateinit var themeGroup: RadioGroup
    private lateinit var accentGroup: RadioGroup
    private lateinit var cornerGroup: RadioGroup
    private lateinit var glassFinishGroup: RadioGroup
    private lateinit var typographyGroup: RadioGroup
    private var historyPeriodGroup: RadioGroup? = null
    private val chromeTheme by lazy { WidgetPreferences.theme(this) }
    private val chromeColors by lazy { SotTheme.colors(chromeTheme) }
    private val chromeAccent by lazy { SotTheme.readableAccent(chromeTheme, WidgetPreferences.accent(this)) }
    private lateinit var glassFinishSection: LinearLayout
    private lateinit var showBatteryToggle: CheckBox
    private lateinit var showRingToggle: CheckBox
    private lateinit var previewCard: LinearLayout
    private var compactPreview = false
    private var previewKind = "compact"
    private lateinit var previewSurface: View
    private var telemetryPreview: String? = null
    private var chargingStyleGroup: RadioGroup? = null
    private var dashboardFocusGroup: RadioGroup? = null
    private var dashboardFocusLabel: TextView? = null
    private var chargingArtToggle: CheckBox? = null
    private var chargingArtPreview: android.widget.ImageView? = null

    override fun onResume() {
        super.onResume()
        DisplayRefreshPolicy.apply(this)
    }

    override fun onPause() {
        if (::opacityLabel.isInitialized) MotionPolicy.reset(opacityLabel)
        DisplayRefreshPolicy.clear(this)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_CANCELED, result)
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider
        if (provider == null || provider.packageName != packageName) {
            finish()
            return
        }

        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = chromeTheme == WidgetPreferences.LIGHT
            isAppearanceLightNavigationBars = chromeTheme == WidgetPreferences.LIGHT
        }
        window.statusBarColor = chromeColors.canvas
        window.navigationBarColor = chromeColors.canvas
        compactPreview = provider.className == SotCompactWidgetProvider::class.java.name
        telemetryPreview = when (provider.className) {
            BatteryInsightsWidgetProvider::class.java.name -> "Battery"
            ChargingInsightsWidgetProvider::class.java.name -> "Charging"
            else -> null
        }
        previewKind = when (provider.className) {
            SotRingWidgetProvider::class.java.name -> "ring"
            SotCardWidgetProvider::class.java.name -> "card"
            BatteryInsightsWidgetProvider::class.java.name -> "battery"
            ChargingInsightsWidgetProvider::class.java.name -> "charging"
            else -> "compact"
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
            setBackgroundColor(chromeColors.canvas)
        }
        root.addView(TextView(this).apply {
            text = "WIDGET SETTINGS"
            textSize = 10f
            letterSpacing = 0.14f
            setTextColor(chromeAccent)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "Customize widget"
            textSize = 24f
            setTextColor(chromeColors.primary)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, dp(7), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "Changes apply to this widget only."
            textSize = 12f
            setTextColor(chromeColors.secondary)
            setPadding(0, 0, 0, dp(16))
        })

        previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        previewCard.setPadding(dp(6), dp(6), dp(6), dp(6))
        // Synthetic wallpaper swatch makes transparency and edge reflections visible
        // without requesting access to the user's actual wallpaper.
        previewCard.background=GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF213F66.toInt(),0xFF17233C.toInt(),0xFF493757.toInt())).apply {
            cornerRadius=dp(24).toFloat()
        }
        val previewLayout = when (previewKind) {
            "ring" -> R.layout.widget_preview_ring
            "card" -> R.layout.widget_preview_card
            "battery" -> R.layout.widget_preview_battery
            "charging" -> R.layout.widget_preview_charging
            else -> R.layout.widget_preview_compact
        }
        previewSurface = android.widget.RemoteViews(packageName, previewLayout).apply(this, previewCard)
        val height = when (previewKind) { "compact" -> 64; "ring" -> 180; "card" -> 160; else -> 136 }
        previewCard.addView(previewSurface, LinearLayout.LayoutParams(-1, dp(height)))
        root.addView(TextView(this).apply {
            text = "WIDGET PREVIEW · SAMPLE DATA"
            textSize = 10f
            setTextColor(chromeColors.secondary)
        }, params(0, 6))
        root.addView(previewCard, params(0, 14))

        modeGroup = makeRadioGroup(
            listOf(
                "Since midnight" to WidgetPreferences.SINCE_MIDNIGHT,
                "Since phone restart" to WidgetPreferences.SINCE_RESTART,
                "Since last charge" to WidgetPreferences.SINCE_FULL_CHARGE
            ),
            WidgetPreferences.trackingMode(this, widgetId)
        )
        if (telemetryPreview == null) root.addView(section("SCREEN-TIME PERIOD", modeGroup), params(0, 10))
        else {
            val period = makeRadioGroup(listOf("Last 24 hours" to 1, "Last 7 days" to 7, "Last 30 days" to 30),
                WidgetPreferences.telemetryPeriod(this, widgetId, if (previewKind == "charging") 30 else 1))
            historyPeriodGroup = period
            root.addView(section("HISTORY PERIOD", period), params(0, 10))
        }

        themeGroup = addChoiceGroup("WIDGET THEME", SotTheme.choices, WidgetPreferences.theme(this, widgetId), root)
        accentGroup = addChoiceGroup("ACCENT COLOUR", listOf(
            "Electric cyan" to WidgetPreferences.ACCENT_CYAN,
            "Emerald" to WidgetPreferences.ACCENT_EMERALD,
            "Violet" to WidgetPreferences.ACCENT_VIOLET,
            "Amber" to WidgetPreferences.ACCENT_AMBER
        ), WidgetPreferences.accent(this, widgetId), root)
        cornerGroup = addChoiceGroup("CORNER STYLE", listOf(
            "Soft" to WidgetPreferences.CORNER_SOFT,
            "Rounded" to WidgetPreferences.CORNER_ROUNDED,
            "Pill" to WidgetPreferences.CORNER_PILL
        ), WidgetPreferences.corner(this, widgetId), root)

        glassFinishGroup = makeRadioGroup(listOf("Classic glass" to WidgetPreferences.GLASS_STANDARD,
            "Clear crystal" to WidgetPreferences.GLASS_CLEAR, "Smoked prism" to WidgetPreferences.GLASS_SMOKED,
            "Frosted silver" to WidgetPreferences.GLASS_FROSTED, "Aurora prism" to WidgetPreferences.GLASS_AURORA),
            WidgetPreferences.glassFinish(this, widgetId))
        glassFinishSection = section("LIQUID GLASS FINISH", glassFinishGroup)
        glassFinishSection.addView(TextView(this).apply {
            text = "Clear glass works best on dark wallpapers. Use smoked glass or higher opacity for more contrast. Launcher glass is translucent, not live wallpaper refraction."
            textSize = 12f; setTextColor(chromeColors.secondary)
        })
        root.addView(glassFinishSection, params(0, 10))
        typographyGroup = addChoiceGroup("METRIC TYPOGRAPHY",listOf(
            "Classic · medium sans" to WidgetPreferences.TYPE_CLASSIC,
            "Editorial · refined sans" to WidgetPreferences.TYPE_EDITORIAL,
            "Digital · monospaced" to WidgetPreferences.TYPE_DIGITAL
        ),WidgetPreferences.typography(this,widgetId),root)

        val visibility = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        showBatteryToggle = CheckBox(this).apply {
            text = "Show battery and charging details"
            textSize = 13f
            setTextColor(chromeColors.primary)
            buttonTintList = android.content.res.ColorStateList.valueOf(chromeAccent)
            isChecked = WidgetPreferences.showBattery(this@WidgetConfigActivity, widgetId)
        }
        showRingToggle = CheckBox(this).apply {
            text = "Show daily goal visualization"
            textSize = 13f
            setTextColor(chromeColors.primary)
            buttonTintList = android.content.res.ColorStateList.valueOf(chromeAccent)
            isChecked = WidgetPreferences.showRing(this@WidgetConfigActivity, widgetId)
        }
        visibility.addView(showBatteryToggle)
        visibility.addView(showRingToggle)
        if (telemetryPreview == null) root.addView(section("VISIBLE METRICS", visibility), params(0, 10))

        val opacityContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(8))
        }
        opacityLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(chromeColors.primary)
            fontFeatureSettings = "tnum"
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
        opacitySlider = ElasticSeekBar(this).apply {
            contentDescription = "Widget background opacity"
            max = 65
            progress = WidgetPreferences.opacity(this@WidgetConfigActivity, widgetId) - 35
            progressTintList = android.content.res.ColorStateList.valueOf(chromeAccent)
            thumbTintList = android.content.res.ColorStateList.valueOf(chromeAccent)
        }
        opacityLabel.text = "Background opacity · \${opacitySlider.progress + 35}%"
        opacitySlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                opacityLabel.text = "Background opacity · \${progress + 35}%"
                // Opacity changes only the backdrop; don't recreate chart or art bitmaps.
                updatePreviewOpacity()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                MotionPolicy.sliderPress(opacityLabel, true)
            }
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                MotionPolicy.sliderPress(opacityLabel, false)
            }
        })
        opacityContent.addView(opacityLabel)
        opacityContent.addView(opacitySlider)
        root.addView(section("TRANSPARENCY", opacityContent), params(0, 12))

        if (previewKind == "card") {
            val group = makeRadioGroup(listOf("Balanced · trends and apps" to WidgetPreferences.DASHBOARD_BALANCED,
                "Trends · larger weekly chart" to WidgetPreferences.DASHBOARD_TRENDS,
                "Apps · more room for app usage" to WidgetPreferences.DASHBOARD_APPS),
                WidgetPreferences.dashboardFocus(this,widgetId))
            dashboardFocusGroup=group
            val content=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; addView(group) }
            dashboardFocusLabel=TextView(this).apply { textSize=12f; setTextColor(chromeColors.secondary) }
                .also { content.addView(it) }
            root.addView(section("EXPANDED DASHBOARD CONTENT",content),params(0,10))
            group.setOnCheckedChangeListener { _,_ -> renderPreview() }
        }
        if (previewKind == "charging") {
            val art = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val group = makeRadioGroup(listOf("Follow app style" to 0) +
                ChargingStyle.values().mapIndexed { i, style -> style.label to (i + 1) },
                WidgetPreferences.chargingStyleOverride(this, widgetId)?.let { it.ordinal + 1 } ?: 0)
            chargingStyleGroup = group
            art.addView(group)
            chargingArtToggle = CheckBox(this).apply {
                text = "Show charging artwork when expanded"
                setTextColor(chromeColors.primary)
                buttonTintList = android.content.res.ColorStateList.valueOf(chromeAccent)
                textSize = 13f
                isChecked = WidgetPreferences.showChargingArtwork(this@WidgetConfigActivity, widgetId)
            }.also { art.addView(it) }
            chargingArtPreview = android.widget.ImageView(this).apply {
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                contentDescription = "Expanded charging artwork, sample readings"
            }.also { art.addView(it, LinearLayout.LayoutParams(-1, dp(180))) }
            art.addView(TextView(this).apply {
                text = "Sample preview · artwork appears only when the launcher supplies enough space. Tap the widget artwork to open its full-screen style."
                setTextColor(chromeColors.secondary); textSize = 12f
            })
            root.addView(section("CHARGING WIDGET STYLE", art), params(0, 12))
            group.setOnCheckedChangeListener { _, _ -> renderPreview() }
            chargingArtToggle?.setOnCheckedChangeListener { _, _ -> renderPreview() }
        }
        val listener = RadioGroup.OnCheckedChangeListener { _, _ -> renderPreview() }
        modeGroup.setOnCheckedChangeListener(listener)
        themeGroup.setOnCheckedChangeListener(listener)
        accentGroup.setOnCheckedChangeListener(listener)
        cornerGroup.setOnCheckedChangeListener(listener)
        glassFinishGroup.setOnCheckedChangeListener(listener)
        typographyGroup.setOnCheckedChangeListener(listener)
        showBatteryToggle.setOnCheckedChangeListener { _, _ -> renderPreview() }
        showRingToggle.setOnCheckedChangeListener { _, _ -> renderPreview() }
        renderPreview()

        val saveButton = Button(this).apply {
            text = "SAVE WIDGET"
            isAllCaps = false
            textSize = 14f
            setTextColor(if (androidx.core.graphics.ColorUtils.calculateContrast(Color.BLACK, chromeAccent) >=
                androidx.core.graphics.ColorUtils.calculateContrast(Color.WHITE, chromeAccent)) Color.BLACK else Color.WHITE)
            background = GradientDrawable().apply {
                setColor(chromeAccent)
                cornerRadius = dp(14).toFloat()
            }
            minHeight = dp(50)
            setOnClickListener {
                WidgetPreferences.setTrackingMode(this@WidgetConfigActivity, widgetId,
                    selected(modeGroup, WidgetPreferences.SINCE_MIDNIGHT))
                WidgetPreferences.setTheme(this@WidgetConfigActivity, widgetId,
                    selected(themeGroup, WidgetPreferences.AMOLED))
                WidgetPreferences.setAccent(this@WidgetConfigActivity, widgetId,
                    selected(accentGroup, WidgetPreferences.ACCENT_CYAN))
                WidgetPreferences.setCorner(this@WidgetConfigActivity, widgetId,
                    selected(cornerGroup, WidgetPreferences.CORNER_ROUNDED))
                WidgetPreferences.setOpacity(this@WidgetConfigActivity, widgetId, opacitySlider.progress + 35)
                WidgetPreferences.setGlassFinish(this@WidgetConfigActivity, widgetId, selected(glassFinishGroup, WidgetPreferences.GLASS_STANDARD))
                WidgetPreferences.setTypography(this@WidgetConfigActivity,widgetId,selected(typographyGroup,WidgetPreferences.TYPE_CLASSIC))
                WidgetPreferences.setShowBattery(this@WidgetConfigActivity, widgetId, showBatteryToggle.isChecked)
                WidgetPreferences.setShowRing(this@WidgetConfigActivity, widgetId, showRingToggle.isChecked)
                historyPeriodGroup?.let { group ->
                    WidgetPreferences.setTelemetryPeriod(this@WidgetConfigActivity, widgetId,
                        selected(group, if (previewKind == "charging") 30 else 1))
                }
                dashboardFocusGroup?.let { WidgetPreferences.setDashboardFocus(this@WidgetConfigActivity,widgetId,selected(it,0)) }
                chargingStyleGroup?.let { group ->
                    WidgetPreferences.setChargingStyle(this@WidgetConfigActivity, widgetId,
                        ChargingStyle.values().getOrNull(selected(group, 0) - 1))
                }
                chargingArtToggle?.let { WidgetPreferences.setShowChargingArtwork(this@WidgetConfigActivity, widgetId, it.isChecked) }
                // Configuration is responsible for the first update. Reuse the bound provider's
                // update path so Save never queries usage history or refreshes sibling widgets.
                sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
                    component = provider
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId))
                })
                setResult(RESULT_OK, result)
                finish()
            }
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setBackgroundColor(chromeColors.panel)
            addView(saveButton, params(0, 0))
        }
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(chromeColors.canvas)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(footer, LinearLayout.LayoutParams(-1, -2))
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(shell) { view, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(shell)
        androidx.core.view.ViewCompat.requestApplyInsets(shell)
    }

    private fun makeRadioGroup(choices: List<Pair<String, Int>>, selected: Int): RadioGroup {
        val group = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        choices.forEach { (label, value) ->
            group.addView(RadioButton(this).apply {
                id = value + 1
                tag = value
                text = label
                textSize = 13f
                setTextColor(chromeColors.primary)
                buttonTintList = android.content.res.ColorStateList.valueOf(chromeAccent)
                minHeight = dp(44)
                setPadding(0, dp(3), 0, dp(3))
            })
        }
        group.check(selected + 1)
        return group
    }

    private fun addChoiceGroup(
        title: String,
        choices: List<Pair<String, Int>>,
        selected: Int,
        root: LinearLayout
    ): RadioGroup {
        val group = makeRadioGroup(choices, selected)
        root.addView(section(title, group), params(0, 10))
        return group
    }

    private fun section(title: String, content: View): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(chromeColors.panel)
                cornerRadius = dp(17).toFloat()
                setStroke(dp(1), chromeColors.border)
            }
        }
        container.addView(TextView(this).apply {
            text = title
            textSize = 10f
            letterSpacing = 0.12f
            setTextColor(chromeAccent)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(7))
        })
        container.addView(content, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        return container
    }

    private fun selected(group: RadioGroup, fallback: Int): Int =
        (group.findViewById<RadioButton>(group.checkedRadioButtonId)?.tag as? Int) ?: fallback

    private fun updatePreviewOpacity() {
        if (!::previewSurface.isInitialized || !::opacitySlider.isInitialized) return
        val id = if (telemetryPreview == null) R.id.widget_background else R.id.telemetry_background
        previewSurface.findViewById<android.widget.ImageView>(id)?.imageAlpha =
            opacityAlpha(opacitySlider.progress)
    }

    internal fun opacityAlpha(progress: Int): Int = (progress.coerceIn(0, 65) + 35) * 255 / 100

    private fun renderPreview() {
        if (!::previewCard.isInitialized || !::opacitySlider.isInitialized) return
        val theme = selected(themeGroup, WidgetPreferences.AMOLED)
        glassFinishSection.visibility = if (theme == WidgetPreferences.LIQUID_GLASS) View.VISIBLE else View.GONE
        val accent = SotTheme.readableAccent(theme, selected(accentGroup, WidgetPreferences.ACCENT_CYAN))
        val corner = if (compactPreview) WidgetPreferences.CORNER_PILL else selected(cornerGroup, WidgetPreferences.CORNER_ROUNDED)
        val colors = SotTheme.colors(theme)
        val backgroundId = if (telemetryPreview == null) R.id.widget_background else R.id.telemetry_background
        previewSurface.findViewById<android.widget.ImageView>(backgroundId)?.apply {
            setImageResource(SotTheme.widgetBackground(theme, corner, selected(glassFinishGroup, WidgetPreferences.GLASS_STANDARD)))
            imageAlpha = opacityAlpha(opacitySlider.progress)
        }
        fun tint(view: View) {
            if (view is TextView) view.setTextColor(colors.primary)
            if (view is ViewGroup) for (i in 0 until view.childCount) tint(view.getChildAt(i))
        }
        tint(previewSurface)
        val metricTypeface=WidgetTypography.typeface(selected(typographyGroup,WidgetPreferences.TYPE_CLASSIC))
        for(id in WidgetTypography.metricIds) {
            previewSurface.findViewById<TextView>(id)?.typeface=metricTypeface
        }
        val mode = selected(modeGroup, WidgetPreferences.SINCE_MIDNIGHT)
        previewSurface.findViewById<TextView>(R.id.period_label)?.apply {
            text = SotCalculator.modeLabel(mode); setTextColor(accent)
        }
        for (id in listOf(R.id.widget_ring_center, R.id.dashboard_battery_value, R.id.telemetry_title, R.id.telemetry_secondary,
            R.id.widget_refresh, R.id.telemetry_refresh, R.id.snapshot_battery)) {
            previewSurface.findViewById<TextView>(id)?.setTextColor(accent)
        }
        for (id in listOf(R.id.dashboard_goal_bar, R.id.telemetry_gauge)) {
            previewSurface.findViewById<android.widget.ImageView>(id)?.setImageBitmap(sampleGraphic(false, if (id == R.id.telemetry_gauge) .64f else .71f, accent, colors.border))
        }
        for (id in listOf(R.id.widget_ring, R.id.snapshot_goal_ring)) {
            previewSurface.findViewById<android.widget.ImageView>(id)?.setImageBitmap(sampleGraphic(true, .71f, accent, colors.border))
        }
        dashboardFocusGroup?.let { group ->
            dashboardFocusLabel?.text=when(selected(group,0)) {
                WidgetPreferences.DASHBOARD_TRENDS -> "Expanded size: weekly chart takes the available space; tap it for analytics."
                WidgetPreferences.DASHBOARD_APPS -> "Expanded size: app list uses the available space; tap an app for details."
                else -> "Expanded size: weekly summary and app list share the available space."
            }
        }
        chargingArtPreview?.let { image ->
            val show = chargingArtToggle?.isChecked == true
            image.visibility = if (show) View.VISIBLE else View.GONE
            if (show) {
                val style = chargingStyleGroup?.let { ChargingStyle.values().getOrNull(selected(it, 0) - 1) }
                    ?: ChargingExperience.style(this)
                val bitmap = android.graphics.Bitmap.createBitmap(220, 220, android.graphics.Bitmap.Config.ARGB_8888)
                ChargeArtwork(colors, accent).draw(android.graphics.Canvas(bitmap), 220f, 220f, style,
                    ChargingReading(64, ChargingState.CHARGING, 28.4f, "Sample"), 0f, 0f)
                image.setImageBitmap(bitmap)
            } else image.setImageDrawable(null)
        }
        if (telemetryPreview == null) {
            for (id in listOf(R.id.dashboard_battery, R.id.snapshot_battery))
                previewSurface.findViewById<View>(id)?.visibility = if (showBatteryToggle.isChecked) View.VISIBLE else View.GONE
            for (id in listOf(R.id.dashboard_goal, R.id.widget_ring_container, R.id.widget_goal_label, R.id.snapshot_goal))
                previewSurface.findViewById<View>(id)?.visibility = if (showRingToggle.isChecked) View.VISIBLE else View.GONE
            for ((id, value) in listOf(R.id.dashboard_today_filter to WidgetPreferences.SINCE_MIDNIGHT,
                R.id.dashboard_charge_filter to WidgetPreferences.SINCE_FULL_CHARGE, R.id.dashboard_boot_filter to WidgetPreferences.SINCE_RESTART))
                previewSurface.findViewById<TextView>(id)?.setTextColor(if (mode == value) accent else colors.secondary)
        }
    }

    private fun sampleGraphic(ring: Boolean, progress: Float, accent: Int, track: Int): android.graphics.Bitmap {
        val width = if (ring) 160 else 200
        val height = if (ring) 160 else 10
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = track }
        if (ring) {
            val box = android.graphics.RectF(9f, 9f, 151f, 151f)
            paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = 12f; paint.strokeCap = android.graphics.Paint.Cap.ROUND
            canvas.drawOval(box, paint); paint.color = accent
            canvas.drawArc(box, -90f, progress * 360f, false, paint)
        } else {
            canvas.drawRoundRect(0f, 0f, 200f, 10f, 5f, 5f, paint); paint.color = accent
            canvas.drawRoundRect(0f, 0f, 200f * progress, 10f, 5f, 5f, paint)
        }
        return bitmap
    }

    private fun params(top: Int, bottom: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
