# Spotpris Widget for Android

Android home-screen widget displaying Nord Pool spot prices using spotpris.nu.

- Default area: SE3
- Rolling chart: upcoming 24 hours of published prices
- Shows the top 3 non-overlapping cheapest contiguous dishwasher windows over the next 24 hours (configurable, 15–360 minutes)
- WorkManager refresh and cached display

## Build

Open in Android Studio with JDK 17 and Android SDK 35, or use the GitHub Actions **Android debug APK** workflow. Download the APK from the workflow's artifacts.

This is an **untested prototype**. Validate the external API response format and the Android build before relying on its recommendations. Prices exclude VAT, taxes, grid fees and retail markups.
