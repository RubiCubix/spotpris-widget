# Spotpris Widget for Android

Android home-screen widget displaying Nord Pool spot prices using spotpris.nu.

- Default area: SE3
- Rolling chart: up to 36 hours of published prices
- Finds cheapest contiguous 2-hour dishwasher window (configurable, 15–360 minutes)
- WorkManager refresh and cached display

## Build

Open in Android Studio with JDK 17 and Android SDK 35, or use the GitHub Actions **Android debug APK** workflow. Download the APK from the workflow's artifacts.

This is an **untested prototype**. Validate the external API response format and the Android build before relying on its recommendations. Prices exclude VAT, taxes, grid fees and retail markups.
