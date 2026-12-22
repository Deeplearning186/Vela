# Vela 2.0.0 preview and test report

[Download the APK](https://github.com/Deeplearning186/Vela/releases/download/v2.0.0/Vela-2.0.0.apk) · [Use Vela](README.md) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v2.0.0) · [Previous report](https://github.com/Deeplearning186/Vela/blob/v1.3.0/REPORT.md)

All 47 automated tests passed. The Android tests and manual checks used an Android 15 emulator. Physical sensor response, battery savings, sustained frame rates, HDR accuracy and third-party launcher compatibility remain unmeasured.

## Automated checks

| Check | Result | Coverage |
| --- | --- | --- |
| [JVM tests](app/src/test/java/app/vela/wallpaper) | 18 passed | Schedule boundaries, shuffle, manual skips, playlist validation, adaptive quality, heat and power rules, timing, color transforms and framing |
| [Android tests](app/src/androidTest/java/app/vela/wallpaper) | 29 passed | Imports, orientation, thumbnail bounds, folder traversal, deduplication, cancellation, upgrades, queue persistence, backup validation and restore, rendering, silent playback and photo-to-video surface reuse |
| Android lint | 0 errors, 13 warnings, 1 hint | Tooling, backup configuration, resource qualifiers, storage and Kotlin style suggestions |

## Manual checks

- Updated an existing 1.3.0 installation with Meadow and an imported 4K clip. The library stayed available.
- Imported a folder with a photo and a duplicate video. Vela added the photo and skipped the video. Confirmed that the copy appeared in the storage total.
- Enabled Dark mode, changed quality and set the low battery threshold. Confirmed the preferences persisted after a restart.
- Applied a photo with blossoms and a clock through Android’s wallpaper picker. Checked ripples in the editor and the clock and blossoms on the home screen.
- Created a collection with one photo and one video. Double-tapping switched between both items in each direction. Saved a three-period schedule with shuffle.
- Installed the signed build over the populated test library. Verified the saved schedule, Next action and double-tap switch on the home screen. A clean install opened Meadow with one wallpaper in the library.

## Build identification

| Property | Value |
| --- | --- |
| Application ID | `app.vela.wallpaper` |
| Version | 2.0.0, version code 5 |
| Minimum and target SDK | 26 and 36 |
| Build tools | JDK 17, Gradle 8.13, Android Gradle Plugin 8.11.1 |
| APK | `Vela-2.0.0.apk`, 6,761,752 bytes |
| Signing | APK v2 and v3 with the same Android debug certificate as the 1.3.0 preview |
| SHA-256 | `08ccf8e12df3b31c7d3154939738270bbebe09f57fd4715e07c1acce1313cbf5` |

Compare the [published checksum](https://github.com/Deeplearning186/Vela/releases/download/v2.0.0/Vela-2.0.0.apk.sha256) with the output of `sha256sum Vela-2.0.0.apk` on Linux or `Get-FileHash .\Vela-2.0.0.apk -Algorithm SHA256` in PowerShell.
