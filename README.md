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
- **Since last charge:** screen-on time since the last recorded charging session ended.

Usage Access is required to read Android's screen-interactive event history. The last-charge marker is recorded when charging stops or the cable is disconnected. OEM background restrictions and a short charge/unplug cycle can delay or prevent detection, so this mode should be treated as best-effort rather than a hardware battery log.

## Live behaviour

The app's counter refreshes every second while it is visible. The widget uses Android's native Chronometer view to advance the displayed duration while the screen is on, then reconciles its value when the user unlocks the device, taps the widget, or a scheduled refresh runs.

Android controls home-screen widget sizing and grid increments. The widget can be resized from the launcher; visual shape and additional responsive layouts are being expanded in subsequent development steps.

## Battery and background behaviour

No always-on foreground service is used. WorkManager refreshes the widget every 15 minutes while a widget is installed. A boot receiver restores refresh scheduling, and power connection events help reconcile charging sessions. Actual scheduling can be deferred by Android and OEM battery policies, including One UI and ColorOS.

## Signed release candidate and device acceptance

Run **Publish SOT Widget Release** from the Actions tab, selecting the integration branch and version 2.1.0. Leave **Publish** unchecked (if offered). The workflow runs tests, builds with the existing release signing key, checks the package/version/minimum SDK, verifies the current production APK checksum and compares signing certificates. Download the **SOT-Widget-Signed-2.1.0** artifact only if the workflow passes. This is a private-to-the-workflow artifact according to repository Actions access, not an OTA release. Do not uninstall the existing app before testing an in-place update.

For Samsung One UI and OPPO ColorOS, first use the separate launcher preview if you want to keep your production install unchanged. On both phones check:

- Usage Access, daily SOT, charge/restart periods, midnight rollover and reboot.
- Place all three widgets, resize the card, switch periods independently, change themes and confirm persistence.
- Switch all five app tabs, tap charts, test light/dark themes, enlarged fonts, gesture navigation and reduced motion.
- In Settings > Display & Motion, compare highest-refresh and system-adaptive mode. Enable the manufacturer's high-refresh setting where appropriate. Android controls the actual display rate.
- Verify battery and charging data, including unavailable readings and power restrictions. Background sampling is best-effort, not continuous.
- Keep at least one device on v2.0.5 for an end-to-end in-app OTA test once v2.1.0 is published. A signed 2.1.0 candidate already installed will not see a same-version OTA.

Production publication requires a version tag included in main, or explicitly selecting Publish on main. A candidate run does not create a GitHub Release. Do not publish until the device checks are satisfactory.
