package com.personal.sotwidget

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var accessStatus: TextView
    private lateinit var sotValue: TextView
    private lateinit var themeGroup: RadioGroup

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        if (::accessStatus.isInitialized) refreshScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(36), dp(24), dp(24))
            setBackgroundColor(Color.rgb(5, 7, 10))
        }

        root.addView(TextView(this).apply {
            text = "SOT WIDGET"
            textSize = 12f
            letterSpacing = 0.18f
            setTextColor(Color.rgb(0, 217, 245))
        })

        root.addView(TextView(this).apply {
            text = "Your screen time.\nNo guesswork."
            textSize = 29f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(14), 0, dp(22))
        })

        accessStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.LTGRAY)
        }
        root.addView(accessStatus)

        val permissionButton = Button(this).apply {
            text = "Grant Usage Access"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                })
            }
        }
        root.addView(permissionButton, marginParams(top = 12, bottom = 26))

        root.addView(TextView(this).apply {
            text = "TODAY'S SCREEN-ON TIME"
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(Color.rgb(145, 158, 170))
        })

        sotValue = TextView(this).apply {
            textSize = 34f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(8), 0, dp(28))
        }
        root.addView(sotValue)

        root.addView(TextView(this).apply {
            text = "WIDGET APPEARANCE"
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(Color.rgb(145, 158, 170))
            setPadding(0, 0, 0, dp(8))
        })

        themeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setOnCheckedChangeListener { _, checkedId ->
                val selected = when (checkedId) {
                    2 -> WidgetPreferences.LIGHT
                    3 -> WidgetPreferences.LIQUID_GLASS
                    else -> WidgetPreferences.AMOLED
                }
                WidgetPreferences.setTheme(this@MainActivity, selected)
                WidgetUpdater.refresh(this@MainActivity)
            }
        }

        listOf("AMOLED Dark", "Light Mode", "Liquid Glass Transparent").forEachIndexed { index, label ->
            themeGroup.addView(RadioButton(this).apply {
                id = index + 1
                text = label
                textSize = 15f
                setTextColor(Color.WHITE)
                buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 217, 245))
                setPadding(0, dp(5), 0, dp(5))
            })
        }
        root.addView(themeGroup)

        root.addView(TextView(this).apply {
            text = "The widget uses Android Usage Access to read screen interactive events. No service runs in the background."
            textSize = 12f
            setTextColor(Color.rgb(125, 137, 149))
            setPadding(0, dp(28), 0, 0)
        })

        setContentView(root)
        themeGroup.check(WidgetPreferences.theme(this) + 1)
        refreshScreen()
    }

    private fun refreshScreen() {
        val allowed = SotCalculator.hasUsageAccess(this)
        accessStatus.text = if (allowed) "●  Usage Access is enabled" else "○  Usage Access is not enabled"
        accessStatus.setTextColor(if (allowed) Color.rgb(48, 213, 200) else Color.rgb(255, 183, 77))
        sotValue.text = SotCalculator.formattedTime(
            if (allowed) SotCalculator.todayMillis(this) else 0L
        )
        WidgetUpdater.refresh(this)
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
