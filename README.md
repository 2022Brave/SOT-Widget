# SOT Widget

A lightweight Android 15+ screen-on-time tracker and resizable home-screen widget.

## Requirements

- Android 15 / API 35 or newer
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
- **Since full charge:** screen-on time since the most recently recorded 100% charge while connected to power.

Usage Access is required to read Android's screen-interactive event history. The full-charge marker is recorded when the app or its scheduled widget refresh observes a full battery while plugged in. OEM background restrictions and a short charge/unplug cycle can delay or prevent detection, so this mode should be treated as best-effort rather than a hardware battery log.

## Live behaviour

The app's counter refreshes every second while it is visible. The widget uses Android's native Chronometer view to advance the displayed duration while the screen is on, then reconciles its value when the user unlocks the device, taps the widget, or a scheduled refresh runs.

Android controls home-screen widget sizing and grid increments. The widget can be resized from the launcher; visual shape and additional responsive layouts are being expanded in subsequent development steps.

## Battery and background behaviour

No always-on foreground service is used. WorkManager refreshes the widget every 15 minutes while a widget is installed. A boot receiver restores refresh scheduling, and power connection events help initialise full-charge tracking. Actual scheduling can be deferred by Android and OEM battery policies, including One UI and ColorOS.
