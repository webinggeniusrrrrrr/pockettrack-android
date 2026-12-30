# PocketTrack

PocketTrack is an offline-first personal expense tracker by Erocore Technologies.

## Included in this starter build
- Income and expense entry
- Transaction list and delete
- Balance, income and expense summary
- Monthly budget target and progress
- Category totals report
- Light/dark theme toggle
- Local persistence using Android SharedPreferences
- AdMob test banner integration

## Android details
- Application ID: `com.erocore.pockettrack`
- Minimum SDK: 23
- Target SDK: 35
- Kotlin + Jetpack Compose
- AdMob sample application and banner IDs are test IDs only.

## Build
Open this folder in Android Studio, or run `gradle assembleDebug` with Gradle 8.9 and JDK 17.
GitHub Actions builds and uploads a debug APK on pushes to `main`.

## Before public release
This is an initial development build. Test on physical devices, add edit/search/CSV backup and restore flows, validate monthly date filtering, prepare a privacy policy, and replace AdMob test IDs with your own approved production configuration. Do not publish the debug APK as a production release.
