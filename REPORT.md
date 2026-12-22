# Vela 2.1.0 preview and test report

[Download the APK](https://github.com/Deeplearning186/Vela/releases/download/v2.1.0/Vela-2.1.0.apk) · [Use Vela](README.md) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v2.1.0) · [Previous report](https://github.com/Deeplearning186/Vela/blob/v2.0.1/REPORT.md)

## Miniature forest studio

The new editor uses 13 original Blender renders for its tools, sprout, cat, lamp, clock and scenery. The assets total 188,990 bytes. The APK grew by 201,165 bytes from the 2.0.1 preview. The wallpaper service and saved data formats are unchanged.

## Automated checks

All 62 tests passed. Android tests ran on an Android 15 emulator.

| Check | Result | Coverage |
| --- | --- | --- |
| [JVM tests](app/src/test/java/app/vela/wallpaper) | 23 passed | Playback recovery, power rules, photo memory limits, schedules, edits, color and framing |
| [Android tests](app/src/androidTest/java/app/vela/wallpaper) | 39 passed | Picker results, active imports, playlist state, relinking, media import, backup, video and photo rendering |
| Android lint | 0 errors, 13 warnings | Tooling, backup configuration, resource qualifiers, storage and Kotlin style suggestions |

## Visual and upgrade checks

- Installed the signed APK over 2.0.1 with a previously imported 4K H.264 video applied. Confirmed the video was still active after sleep and wake, and its library entry remained available.
- Checked the editor in portrait and landscape, including a 320 dp wide portrait window with 130% text. Adjusted the compact effects panel so **Cancel** and **Done** fit and all four touch controls remain legible.
- Checked the sprout, library, day and night switch, disabled interface animations, weather selection, color looks and schedule. See the [day](docs/vela.png), [night](docs/night.png), [effects](docs/effects.png), [looks](docs/looks.png) and [schedule](docs/playlists.png) screenshots.
- Verified APK signatures v2 and v3 and compared the signing certificate with the 2.0.1 preview.

These checks used a virtual Android 15 device. Frame rates, battery consumption and launcher behavior on physical phones have not been measured.

## Build identification

| Property | Value |
| --- | --- |
| Application ID | `app.vela.wallpaper` |
| Version | 2.1.0, version code 7 |
| Minimum and target SDK | 26 and 36 |
| Build tools | JDK 17, Gradle 8.13, Android Gradle Plugin 8.11.1 |
| APK | `Vela-2.1.0.apk`, 6,979,301 bytes |
| Signing | APK v2 and v3 with the same Android debug certificate as the 2.0.1 preview |
| SHA-256 | `e3213298cecbd2163bb7cdfc4a1abd7c7bde8170139ad0472c44713e144cf75a` |

Compare the [published checksum](https://github.com/Deeplearning186/Vela/releases/download/v2.1.0/Vela-2.1.0.apk.sha256) with the output of `sha256sum Vela-2.1.0.apk` on Linux or `Get-FileHash .\Vela-2.1.0.apk -Algorithm SHA256` in PowerShell.
