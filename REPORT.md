# Vela 1.2.0 preview and test report

[Download the APK](https://github.com/Deeplearning186/Vela/releases/download/v1.2.0/Vela-1.2.0.apk) · [Use Vela](README.md) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v1.2.0) · [Previous test report](https://github.com/Deeplearning186/Vela/blob/v1.0.0/REPORT.md)

All 21 automated tests passed. The optimized APK was installed on an Android 15 emulator. Physical device performance, battery consumption and HDR color accuracy remain unmeasured.

## Verification

| Check | Result | Coverage |
| --- | --- | --- |
| [JVM tests](app/src/test/java/app/vela/wallpaper) | 9 passed | Color and dim transforms, playback speed, loop bounds, aspect ratios and power policy |
| [Android tests](app/src/androidTest/java/app/vela/wallpaper) | 12 passed | Imports and cleanup, favorites, migration, saved edits, bundled video metadata and muted first-frame playback with and without color effects |
| Android lint | 0 errors, 4 warnings | Build tool version, backup configuration, resource qualifiers and storage checks |
| Upgrade | Passed | An existing selection survived the update. A fresh install opened Meadow. |
| Editor | Passed | Portrait and landscape, a narrow window with larger text, library, settings, full-screen clock and color preview |
| Optimized build | Passed | Confirmed Meadow plays in the Android wallpaper picker and verified APK signatures v2 and v3 |

## Build identification

| Property | Value |
| --- | --- |
| Application ID | `app.vela.wallpaper` |
| Version | 1.2.0, version code 3 |
| Minimum and target SDK | 26 and 36 |
| Build tools | JDK 17, Gradle 8.13, Android Gradle Plugin 8.11.1 |
| APK | `Vela-1.2.0.apk`, 25,509,091 bytes |
| Signing | Same Android debug certificate as the 1.0.0 preview |
| SHA-256 | `76c2f001207dccc0051486b28f074cabd54eaf341bcda733336d0c2ef0c093fc` |

Compare the [published checksum](https://github.com/Deeplearning186/Vela/releases/download/v1.2.0/Vela-1.2.0.apk.sha256) with the output of `sha256sum Vela-1.2.0.apk` on Linux or `Get-FileHash .\Vela-1.2.0.apk -Algorithm SHA256` in PowerShell.
