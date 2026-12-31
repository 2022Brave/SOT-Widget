# Physical device validation
Samsung Galaxy S24+ and OPPO Find X10: record app build, OS, launcher, display rate, brightness, charger and ambient conditions.
- Add and resize all widgets in each typography and glass/AMOLED/light style. Verify labels, timer, filters and touch actions.
- Drag both sliders, release, scroll-cancel, use keyboard/TalkBack, test RTL and disabled animations.
- Connect, charge, full, unplug; all styles; background/resume and rotate. Real sensor text must remain accurate.
- Compare 60 Hz and highest refresh setting; run each render mode for 60 seconds with diagnostics; collect CPU draw cadence, mean/max and over-budget count. CPU draws are not presented FPS.
- Compare 10-minute idle baseline and each mode at matched brightness, repeat after cool-down; log battery, thermal status and PSS. Do not deliberately overheat.
- Upgrade signed OTA, confirm preferences and widgets persist.
Physical results pending; CI is not device validation.

## Additional reliability acceptance (next signed build)
- Confirm installed semantic version, numeric build, APK upgrade retaining existing preferences/history, and launcher. Save actual screenshots at 1.0× and large font scale, in light/dark wallpaper, all widget tiers and selected themes. Add via launcher picker and app pin flow where supported, cancel configuration, replace/reconfigure, resize in both axes, remove one of two identical instances; verify independent choices on One UI and ColorOS.
- OPPO CPH2911/API 37: reproduce 17→20% AC charge, record raw extras and property readings; verify 3 mV / 0 µA / unsupported average cannot appear as a wattage. Confirm negative current and connected/unknown status never claim charger speed or idle. USB/AC/wireless, pause, full, disconnect, attach during screen-off; test observer off/on. Repeat Samsung. Record actual source only where Android supplies it.
- Verify exact session boundary and recorded SOT against stopwatch and screen transitions, midnight, timezone edit, manual wall-time edit and restore, boot, lock/unlock, process death and battery optimization; check all widgets/analytics/CSV. Long gaps must show partial/unavailable, not fabricated time. Clock edits break calendar discharge links but same-boot session elapsed remains consistent.
- Performance: Android Studio profiler or adb dumpsys batterystats, gfxinfo, meminfo, Perfetto where available; match brightness, radio/network, workload and charger. Record 30–60 min screen-off idle app baseline vs enabled widget and opt-in monitor; count background jobs, CPU, wakeups, memory, startup and frame timeline on each actual display mode. Record thermal status; compare repeated runs only under similar conditions. No wake locks/exact alarm added. Avoid excessive refreshes; WorkManager fallback may be delayed by Doze.
- Attach dated screenshot/recording and diagnostic data (redact identifiers) under the audit record. CI is not evidence of physical compatibility; current rendered-screen and device validation remain pending.
