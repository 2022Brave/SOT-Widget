# SOT Widget

A lightweight Android 12+ screen-on-time tracker and resizable home-screen widget.

## Requirements

- Android 12 / API 31 or newer
- JDK 17
- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21
- Gradle 8.10.2

## Build

No Gradle Wrapper is included:

```bash
gradle assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions uploads it as the `SOT-Widget-APK` artifact.

## Test widget placement on your phone

Download the **SOT-Widget-Launcher-Preview** artifact from the Actions run for the commit you want to test. Extract the ZIP and install `app-launcherPreview.apk`. **SOT Widget Preview** uses its own package (`com.personal.sotwidget.preview`), preferences and charging history, so it installs alongside the signed release. To build it locally, run `gradle assembleLauncherPreview`.

1. Open **SOT Widget Preview** and grant Usage Access to that app.
2. In the launcher widget picker, choose **SOT Widget Preview**. Add Compact Pill, Neon Ring and Live Activity Card. After each Save, check that the selected period and timer appear.
3. Resize the card from tall to short and wide. Check that it switches layouts and that the period and refresh controls work. Cycle the period on one instance and check that the others keep their periods.

## First launch

1. Install and open **SOT Widget**.
2. Grant Usage Access in Android Settings.
3. Add the resizable SOT Widget to the home screen.
4. Choose a tracking period and widget appearance in the app.

## Tracking periods

- **Since midnight:** screen-on time from local midnight.
- **Since restart:** screen-on time from the current device boot.
- **Since last charge:** screen-on time since the last observed physical unplug.

Usage Access is required to read Android's screen-interactive event history. The app, launcher widgets, weekly chart and CSV use the same screen-event interpretation. An unavailable history appears as **No records**, not zero usage. Recorded totals with gaps may be incomplete; period comparisons require complete observed coverage. No interval is extrapolated across a reboot or from a contradictory current screen state. App usage in analytics, the expanded card and CSV uses recorded foreground activity intervals clipped to the selected local dates. An observed matching pause/stop, screen-off or shutdown closes an interval; a range cutoff, unrelated event or startup does not close a missing endpoint. Unresolved intervals (including open activities today) and missing historical events are excluded, so app totals can be incomplete and overlap across packages in split-screen. Android retains detailed events only for a limited time. The last-charge marker is recorded on observed physical unplug, not when a still-connected battery becomes full or pauses. OEM background restrictions and a short charge/unplug cycle can delay or prevent detection, so this mode should be treated as best-effort rather than a hardware battery log.

## Live behaviour

The app's counter refreshes every second while it is visible, with one shared usage-event reconciliation for its three periods. It also reconciles at local midnight and after wall-clock or time-zone changes. The widget uses Android's native Chronometer only when recorded screen state and current device state agree that the display is interactive. It reconciles on the available launcher and scheduled refresh opportunities; background timing is best-effort.

Android controls home-screen widget sizing and grid increments. The widget can be resized from the launcher; visual shape and additional responsive layouts are being expanded in subsequent development steps.

## Battery and background behaviour

Battery history retains recorded points (up to a 30-day display window and 6,000 local samples). Newly recorded points have same-boot elapsed time, capture order and continuity markers. Earlier samples remain visible as unlinked observations. Drain and new equivalent-cycle increments skip unknown or contradictory power observations, boot changes, wall-clock changes and long gaps; older accumulated cycle estimates are retained. Date-bucket rates are estimates, not continuous battery measurements.

Default observation is best-effort: WorkManager targets a 15-minute minimum period even without placed widgets, and may be deferred by Android and OEM power policy. Modern Android limits manifest delivery of implicit power broadcasts.
 
For a charging test, open Charging or Settings > Background Charge Observation and explicitly start a two-hour observation window. This runs a notification-visible, stoppable foreground service receiving public battery and connection broadcasts, without polling, wake locks, auto-starting after reboot, or changing battery-optimization settings. Android 13+ notification permission and an enabled observation channel are required by the app. Stop from the notification or the app. The elapsed deadline is enforced on delivered events and awake-time callbacks; sleeping/OEM-stopped processes can delay or interrupt capture. No claim of uninterrupted samples or wall-charger wattage. Charge-session durations and qualifying observed rates use same-boot elapsed time, including sleep, not wall-clock differences. If continuity cannot be established after reboot or process loss without an available boot count, the previous record is marked interrupted at its last observed checkpoint (state or level changes, otherwise at most once per minute); a new observed session starts only on explicit charging. Older wall-clock durations remain identified as legacy estimates and do not enter verified rate comparisons. Session history and CSV include observed pause status, endpoint temperatures and recorded end reason. This private OTA uses the [Android 14+ special-use foreground-service declaration](https://developer.android.com/develop/background-work/services/fgs/service-types#special-use); any future Play submission needs review of that use case.

## Signed release candidate and device acceptance

Run **Publish SOT Widget Release** from the Actions tab, selecting the integration branch and version 2.1.0. Leave **Publish** unchecked (if offered). The workflow runs tests, builds with the existing release signing key, checks the package/version/minimum SDK, verifies the current production APK checksum and compares signing certificates. Download the **SOT-Widget-Signed-2.1.0** artifact only if the workflow passes. This is a private-to-the-workflow artifact according to repository Actions access, not an OTA release. Do not uninstall the existing app before testing an in-place update.

For Samsung One UI and OPPO ColorOS, first use the separate launcher preview if you want to keep your production install unchanged. On both phones check:

- Usage Access, daily SOT, charge/restart periods, midnight rollover and reboot. Compare a known screen-off interval before and after reboot, deny/regrant Usage Access, and check that absent history does not display a fabricated zero or running timer in the app, widgets, weekly chart or export.
- Place all five widgets, resize the card, switch periods independently, change themes and confirm persistence. In app analytics, test a known foreground interval spanning midnight, split-screen, screen-off and restart. Compare recorded app time in the seven-date widget, dashboard and CSV; an interval missing a closing observation or an unavailable historical day must not display a fabricated zero or extend to the range end.
- Switch all five app tabs, tap charts, test light/dark themes, enlarged fonts, gesture navigation and reduced motion.
- In Settings > Display & Motion, compare highest-refresh and system-adaptive mode. Enable the manufacturer's high-refresh setting where appropriate. Android controls the actual display rate.
- Verify battery and charging data, including unavailable readings and power restrictions. Background sampling is best-effort, not continuous. With notifications enabled, start the optional observation window, lock the phone, plug/unplug, replug and pause/full where available. Verify session history and no invented power or endpoint. While connected, change the wall clock forward and backward (then restore automatic time), and reboot while plugged in; the session duration must not jump with the wall clock, and pre-reboot history must not borrow a new boot's battery endpoint. Stop from the notification; confirm no restart after force-stop or reboot. Repeat with battery saver and notification permission denied.
- Keep at least one device on v2.0.5 for an end-to-end in-app OTA test once v2.1.0 is published. A signed 2.1.0 candidate already installed will not see a same-version OTA.

Production publication requires a version tag included in main, or explicitly selecting Publish on main. A candidate run does not create a GitHub Release. Do not publish until the device checks are satisfactory.

### In-app update recovery

Downloads continue through Android DownloadManager while the app is closed. Open Settings → Software updates to see progress, cancel, or install a completed download. Completed downloads are deliberately installed from the app, not a download-complete notification. The update reader accepts only stable semantic tags and the repository's exact APK URL, declared size (up to 128 MiB), and SHA-256. Before launching Android's installer, it copies the selected download into private cache, checks the copied bytes, package name, version and exact installed signer set, and grants read-only access to that same file. Old pending downloads without a declared size still require their saved digest and version. If a provider temporarily fails or verification is interrupted by leaving the app, retry from Settings; a failed checksum or mismatched package is discarded. Device-test the install permission prompt, cancel/retry, app rotation/backgrounding during verification, and successful in-place upgrade without uninstalling.


## Design and engineering standards

Start with [AGENTS.md](AGENTS.md), [PRODUCT.md](PRODUCT.md), [DESIGN.md](DESIGN.md), [MOTION.md](MOTION.md), [ANTI_PATTERNS.md](ANTI_PATTERNS.md) and [DESIGN_AUDIT.md](DESIGN_AUDIT.md). Physical verification is tracked in [the device validation matrix](docs/physical-device-validation-v2.6.md). A passing build is neither an OTA release nor a physical-device or design-validation result.
