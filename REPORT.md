# Vela 1.3.0 preview and test report

[Download the APK](https://github.com/Deeplearning186/Vela/releases/download/v1.3.0/Vela-1.3.0.apk) · [Use Vela](README.md) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v1.3.0) · [Previous test report](https://github.com/Deeplearning186/Vela/blob/v1.2.0/REPORT.md)

All 24 automated tests passed. The optimized APK was installed on an Android 15 emulator. Physical device performance, battery consumption and HDR color accuracy remain unmeasured.

## Verification

| Check | Result | Coverage |
| --- | --- | --- |
| [JVM tests](app/src/test/java/app/vela/wallpaper) | 9 passed | Color and dim transforms, playback speed, loop bounds, aspect ratios and power policy |
| [Android tests](app/src/androidTest/java/app/vela/wallpaper) | 15 passed | Imports, cleanup, same-name imports during migration, favorites, saved edits, motion preference, Meadow metadata and muted first-frame playback with and without color effects |
| Android lint | 0 errors, 4 warnings | Build tool version, backup configuration, resource qualifiers and storage checks |
| Upgrade | Passed | Updated from 1.2.0 with Moonrise active. Meadow replaced it, and the imported 4K clip stayed in the library. A fresh install contained only Meadow. |
| Editor | Passed | Portrait and landscape, 320 dp width with 130% text, library, favorites, settings, full-screen clock and color preview |
| Optimized build | Passed | Confirmed Meadow plays in the Android wallpaper picker and verified APK signatures v2 and v3 |

## Animation checks

The garden draws on its own layer at up to 24 frames per second. Editor controls use the display clock independently. With playback paused and interface animations switched off, two captures of the garden matched and Android recorded no additional editor frames during the sample. Switching animations back on changed the garden while the video stayed paused.

On the software-rendered emulator, Android recorded 75 frames in a three-second sample of the optimized editor with the garden enabled and the video paused. It also reported missed frame deadlines. This check confirms that the animation runs. Timing on physical devices remains unverified.

## Build identification

| Property | Value |
| --- | --- |
| Application ID | `app.vela.wallpaper` |
| Version | 1.3.0, version code 4 |
| Minimum and target SDK | 26 and 36 |
| Build tools | JDK 17, Gradle 8.13, Android Gradle Plugin 8.11.1 |
| APK | `Vela-1.3.0.apk`, 6,675,344 bytes |
| Signing | Same Android debug certificate as the 1.2.0 preview |
| SHA-256 | `1f6224ece936b545e6a84b24daac5107ffdefd7c15c29b45dc4566fb67c2d82b` |

Compare the [published checksum](https://github.com/Deeplearning186/Vela/releases/download/v1.3.0/Vela-1.3.0.apk.sha256) with the output of `sha256sum Vela-1.3.0.apk` on Linux or `Get-FileHash .\Vela-1.3.0.apk -Algorithm SHA256` in PowerShell.
