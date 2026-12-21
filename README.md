# AppTime
An offline-first Android app usage tracker.

## Features
- Daily, weekly, monthly, yearly, and all-time usage totals
- Per-app usage rankings
- Local Room database that survives restarts
- Periodic background synchronization
- Attempts an initial import from February 2, 2026 using records Android still retains
- No account and no analytics backend

## Install
1. Download AppTime-1.0.0-debug.apk from Releases.
2. Install it on Android.
3. Open AppTime and tap Grant usage access.
4. Enable AppTime in Android Usage Access settings, return, then tap Refresh.

## History limitation
Android controls UsageStats retention. AppTime can only import history the operating system still exposes. It cannot recover records Android has already deleted. Imported records are stored locally from then on.

## Build
GitHub Actions builds the APK on every push to main and publishes it as the v1.0.0 GitHub Release asset.

## Stack
Kotlin, Jetpack Compose, Android UsageStatsManager, Room, WorkManager. Minimum Android 8.0 (API 26); targets Android 15 (API 35).
