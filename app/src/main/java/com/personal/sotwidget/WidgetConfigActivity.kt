package com.personal.sotwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.rgb(5, 9, 14))
        }
        root.addView(TextView(this).apply {
            text = "WIDGET PERSONALISATION"
            textSize = 18f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "These settings apply only to this widget on your home screen."
            textSize = 13f
            setTextColor(Color.LTGRAY)
            setPadding(0, pad / 3, 0, pad)
        })

        root.addView(TextView(this).apply {
            text = "SCREEN-TIME PERIOD"
            textSize = 11f
            setTextColor(Color.rgb(0, 217, 245))
        })
        modeGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val modes = listOf(
            "Since midnight" to WidgetPreferences.SINCE_MIDNIGHT,
            "Since phone restart" to WidgetPreferences.SINCE_RESTART,
            "Since last charge" to WidgetPreferences.SINCE_FULL_CHARGE
        )
        modes.forEach { (label, value) ->
            modeGroup.addView(RadioButton(this).apply {
                id = value + 1
                tag = value
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 217, 245))
            })
        }
        modeGroup.check(WidgetPreferences.trackingMode(this, widgetId) + 1)
        root.addView(modeGroup, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        fun addChoiceGroup(title: String, choices: List<Pair<String, Int>>, selected: Int): RadioGroup {
            root.addView(TextView(this).apply {
                text = title
                textSize = 11f
                setTextColor(Color.rgb(0, 217, 245))
                setPadding(0, pad, 0, 0)
            })
            val group = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
            choices.forEach { (label, value) ->
                group.addView(RadioButton(this).apply {
                    id = value + 1
                    tag = value
                    text = label
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 217, 245))
                })
            }
            group.check(selected + 1)
            root.addView(group, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            return group
        }
        themeGroup = addChoiceGroup("WIDGET THEME", listOf(
            "AMOLED dark" to WidgetPreferences.AMOLED,
            "Light" to WidgetPreferences.LIGHT,
            "Liquid Glass" to WidgetPreferences.LIQUID_GLASS
        ), WidgetPreferences.theme(this, widgetId))
        accentGroup = addChoiceGroup("ACCENT COLOUR", listOf(
            "Electric cyan" to WidgetPreferences.ACCENT_CYAN,
            "Emerald" to WidgetPreferences.ACCENT_EMERALD,
            "Violet" to WidgetPreferences.ACCENT_VIOLET,
            "Amber" to WidgetPreferences.ACCENT_AMBER
        ), WidgetPreferences.accent(this, widgetId))
        cornerGroup = addChoiceGroup("CORNER STYLE", listOf(
            "Soft" to WidgetPreferences.CORNER_SOFT,
            "Rounded" to WidgetPreferences.CORNER_ROUNDED,
            "Pill" to WidgetPreferences.CORNER_PILL
        ), WidgetPreferences.corner(this, widgetId))

        root.addView(TextView(this).apply {
            text = "BACKGROUND OPACITY"
            textSize = 11f
            setTextColor(Color.rgb(0, 217, 245))
            setPadding(0, pad, 0, 0)
        })
        opacityLabel = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
        }
        root.addView(opacityLabel)
        opacitySlider = SeekBar(this).apply {
            max = 65
            progress = WidgetPreferences.opacity(this@WidgetConfigActivity, widgetId) - 35
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 217, 245))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 217, 245))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    opacityLabel.text = "${progress + 35}%"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        opacityLabel.text = "${opacitySlider.progress + 35}%"
        root.addView(opacitySlider)

        val saveButton = Button(this).apply {
            text = "SAVE WIDGET"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.rgb(3, 15, 20))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(0, 217, 245))
                cornerRadius = 14 * resources.displayMetrics.density
            }
            minHeight = (48 * resources.displayMetrics.density).toInt()
            setOnClickListener {
                val selected = modeGroup.findViewById<RadioButton>(modeGroup.checkedRadioButtonId)
                val mode = (selected?.tag as? Int) ?: WidgetPreferences.SINCE_MIDNIGHT
                fun selected(group: RadioGroup, fallback: Int): Int =
                    (group.findViewById<RadioButton>(group.checkedRadioButtonId)?.tag as? Int) ?: fallback
                WidgetPreferences.setTrackingMode(this@WidgetConfigActivity, widgetId, mode)
                WidgetPreferences.setTheme(this@WidgetConfigActivity, widgetId, selected(themeGroup, WidgetPreferences.AMOLED))
                WidgetPreferences.setAccent(this@WidgetConfigActivity, widgetId, selected(accentGroup, WidgetPreferences.ACCENT_CYAN))
                WidgetPreferences.setCorner(this@WidgetConfigActivity, widgetId, selected(cornerGroup, WidgetPreferences.CORNER_ROUNDED))
                WidgetPreferences.setOpacity(this@WidgetConfigActivity, widgetId, opacitySlider.progress + 35)
                // Android invokes the widget provider's initial onUpdate after RESULT_OK.
                // Do not run the full renderer before returning control to the launcher.
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                finish()
            }
        }
        root.addView(saveButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = pad
        })
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, 0, 0, pad / 2)
            addView(root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        setContentView(scroll)
    }
}
