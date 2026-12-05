# SOT Widget

A lightweight Android 15+ home-screen widget that measures daily screen-on time from Android's system interactive events.

## Requirements

- Android 15 / API 35 or newer
- JDK 17
- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21
- Gradle 8.10.2

## Build

No Gradle Wrapper is required:

```bash
gradle assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

The GitHub Actions workflow builds on pushes to `main` and supports manual dispatch. It uploads the APK as the `SOT-Widget-APK` artifact.

## First launch

1. Install and open **SOT Widget**.
2. Tap **Grant Usage Access** and enable access for SOT Widget in Android Settings.
3. Add the SOT Widget home-screen widget.
4. Select AMOLED Dark, Light Mode, or Liquid Glass Transparent in the app.

Usage Access is required for the screen interactive event history. Android does not grant it automatically.

## Measurement

The calculator reads `SCREEN_INTERACTIVE` and `SCREEN_NON_INTERACTIVE` events from `UsageStatsManager.queryEvents()`, querying from 12 hours before local midnight to the current time. It clips sessions to today's midnight boundary and uses `PowerManager.isInteractive` to include an active session.

## Background behavior

There are no foreground services, background services, or screen-on broadcast receivers. A unique WorkManager periodic task refreshes the widget every 15 minutes while a widget is installed. Tapping the widget requests an immediate refresh.
