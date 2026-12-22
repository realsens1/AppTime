# AppTime
An offline-first Android app usage tracker.

## Features
- Daily, weekly, monthly, yearly, and all-time usage totals
- Per-app usage rankings\n- Weekly insights with a seven-day chart, most/least active days, weekday/weekend averages, and per-day app breakdown
- Customizable accent colors and compact or spacious app cards
- Ten additional settings for dashboard visibility, sorting, app limits, labels, progress bars, refresh behavior, haptics, and animations
- Quick navigation between overview, weekly insights, and app breakdown
- Configurable time display: smart, hours, minutes, or seconds
- Local Room database that survives restarts
- Background synchronization
- Attempts an initial import from February 2, 2026 using records Android still retains
- No account and no analytics backend

## Install
1. Download the latest APK from [GitHub Releases](https://github.com/realsens1/AppTime/releases).
2. Install it on Android.
3. Open AppTime and grant Usage Access.
4. Return to AppTime and tap Refresh.

## History limitation
Android controls UsageStats retention. AppTime can only import history the operating system still exposes. It cannot recover records Android has already deleted. Imported records are stored locally from then on.

## Build
GitHub Actions builds an APK on pushes to main. Versioned releases are published only when a `v*` tag is pushed, so older releases are not overwritten.

## Stack
Kotlin, Jetpack Compose, Android UsageStatsManager, Room, WorkManager. Minimum Android 8.0 (API 26); targets Android 15 (API 35).
