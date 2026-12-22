# Vela 2.0.1 preview and test report

[Download the APK](https://github.com/Deeplearning186/Vela/releases/download/v2.0.1/Vela-2.0.1.apk) · [Use Vela](README.md) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v2.0.1) · [Previous report](https://github.com/Deeplearning186/Vela/blob/v2.0.0/REPORT.md)

## Why Meadow appeared

On an Android 15 emulator, Vela 2.0.0 played a 4K H.264 test video imported in an earlier version, then showed Meadow after about eight seconds. The log showed a Media3 video renderer failure with OpenGL error `0x506`. The source file was still available. The service responded to every playback failure by opening Meadow, so the visible wallpaper could disagree with the saved selection.

Older imports also lacked frame-rate measurements. Version 2.0.0 requested a frame-drop effect for every such video. The test clip used Fit at 0.75× speed, which itself uses graphics processing. The log identifies a graphics failure without isolating which effect triggered it. Version 2.0.1 skips frame limiting when the rate is unknown and retries the selected file after playback errors. Repeated failures use simpler rendering until a new session.

## Automated checks

All 62 tests passed. Android tests ran on an Android 15 emulator.

| Check | Result | Coverage |
| --- | --- | --- |
| [JVM tests](app/src/test/java/app/vela/wallpaper) | 23 passed | Unknown frame rates, retry limits, backoff, pause rules, photo memory limits, schedules, edits, color and framing |
| [Android tests](app/src/androidTest/java/app/vela/wallpaper) | 39 passed | Reapplying and removing active imports, picker cancellation and late confirmation, playlist state, relinking, media import, backups, direct playback, trim and photo-to-video surface reuse |
| Android lint | 0 errors, 13 warnings | Tooling, backup configuration, resource qualifiers, storage and Kotlin style suggestions |

## Manual checks

- Reproduced the switch on 2.0.0 twice. Installed the signed 2.0.1 APK over a failing 2.0.0 installation that retained a 4K import from 1.0.0. The video returned automatically without reimport or reapplication.
- Observed the same video before automatic screen-off and after waking. The wallpaper region was identical across two screenshots two seconds apart in Battery Saver. It changed again when Battery Saver was disabled.
- Opened the active import’s bin, canceled removal and reselected the same item. **Reapply wallpaper** restarted the selection without a trip through Android’s wallpaper picker.
- Temporarily replaced the test video’s contents with invalid data on a disposable emulator. The service retried after 400 ms, 1.5 s and 4 s, then stopped. The launcher retained the prior frame, the editor displayed a warning and reapplying the restored video resumed playback.

A missing file can leave a blank surface if Android has no previous frame. Physical devices, manufacturer-specific screen-off behavior, thermal throttling and third-party launchers remain unverified.

## Build identification

| Property | Value |
| --- | --- |
| Application ID | `app.vela.wallpaper` |
| Version | 2.0.1, version code 6 |
| Minimum and target SDK | 26 and 36 |
| Build tools | JDK 17, Gradle 8.13, Android Gradle Plugin 8.11.1 |
| APK | `Vela-2.0.1.apk`, 6,778,136 bytes |
| Signing | APK v2 and v3 with the same Android debug certificate as the 2.0.0 preview |
| SHA-256 | `0ab250a65fdb45a79277bf141fbdd2ffb163c57bc34a0d387336836e215da091` |

Compare the [published checksum](https://github.com/Deeplearning186/Vela/releases/download/v2.0.1/Vela-2.0.1.apk.sha256) with the output of `sha256sum Vela-2.0.1.apk` on Linux or `Get-FileHash .\Vela-2.0.1.apk -Algorithm SHA256` in PowerShell.
