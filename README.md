# Spotpris Widget for Android

Android home-screen widget displaying Nord Pool spot prices using spotpris.nu.

- Default area: SE3
- Rolling chart: upcoming 24 hours of published prices
- Shows the top 3 non-overlapping cheapest contiguous dishwasher windows over the next 24 hours (configurable, 15–360 minutes)
- Three green numbered start-time markers; tap any quarter-hour on the chart to show an amber selection marker, the spot price and the average for the configured program (when all prices are available).
- The chart covers 24 hours starting with the current quarter; unpublished prices appear as gaps.
- WorkManager refresh and cached display

## Build

Open in Android Studio with JDK 17 and Android SDK 35, or use the GitHub Actions **Android debug APK** workflow. Download the APK from the workflow's artifacts.

The widget is a prototype. The workflow runs pricing-logic unit tests and builds the debug APK; verify the widget interaction on a physical Android device. Prices exclude VAT, taxes, grid fees and retail markups.
