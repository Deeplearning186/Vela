# Vela 1.0.0 project and test report

[Download the APK](https://github.com/Deeplearning186/Vela/releases/download/v1.0.0/Vela-1.0.0.apk) · [Installation and build guide](README.md) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v1.0.0)

Vela played a 3840 × 2160 H.264 video as a live wallpaper on an Android 15 emulator. All 11 automated tests passed. The emulator also confirmed that Vela releases its video player when hidden and pauses motion in Battery Saver. Battery drain on physical phones remains unmeasured.

## What the app does

Choose a video through Android’s file picker, trim it to a loop, and adjust the speed from 0.5× to 2×. **Fill** crops the edges to cover the screen. **Fit** keeps the entire frame and adds black bars where needed. The full-screen preview shows the phone’s aspect ratio. Android controls the available home and lock screen destinations.

The included Moonrise scene is a silent, ten-second portrait loop at 1080 × 1920 and 24 frames per second. The [renderer](tools/artwork/moonrise.py) generates the scene and poster without external footage.

## Test results

| Check | Result | What was verified |
| --- | --- | --- |
| [JVM tests](app/src/test/java/app/vela/wallpaper) | 6 passed | Visibility and power policy, aspect ratios, loop bounds, and time and speed labels |
| [Android tests](app/src/androidTest/java/app/vela/wallpaper) | 5 passed | Import and cleanup, rejected files, preview cancellation, saved selections, and muted first-frame decoding |
| 4K playback | Passed | Imported a four-second H.264 MP4 with AAC audio at 3840 × 2160 and 24 fps. Verified Fill and Fit in the system preview and Fit on the home screen. |
| Applying a wallpaper | Passed | Selected home and lock screens in the system picker, then switched from the test clip to Moonrise without opening the picker again. |
| Battery Saver | Passed | Two captures of the same video region matched while paused. The frames changed again after Battery Saver was disabled. |
| Visibility | Passed | Player logs showed release on screen-off and when another app covered the wallpaper. Playback restarted on return. |
| Release build | Passed | Installed the optimized APK and retested Fit after preserving a Media3 constructor needed at runtime. |
| Android lint | 0 errors, 12 warnings | Warnings covered dependency versions, backup configuration, resource qualifiers, and storage checks. |

## Power and privacy

The [wallpaper service](app/src/main/java/app/vela/wallpaper/engine/VideoWallpaperService.kt) responds to Android visibility, screen, power and thermal events. It releases the decoder when the wallpaper is hidden or the screen is off. It uses no wake lock. Media3 prefers hardware decoding and disables audio tracks. Fill can send unrotated video directly to the wallpaper surface. Fit and rotated clips can require extra GPU work.

**If the preview moves but the wallpaper is still**, check Android’s Battery Saver. Vela holds one frame by default while it is on. To keep motion enabled, turn off **Settings → Pause in Battery Saver** in Vela. Severe heat can also pause video on Android 10 and later.

Vela requests no Internet or broad media library permission. It retains access to the selected file or saves a private copy when the provider cannot maintain access. Removing a library item leaves the original video intact.

## Scope and limitations

The manual tests used an Android 15 x86-64 emulator with a 1080 × 2400 display. The 4K test verified decoding and display of a 4K **source**. It did not measure native 4K display output, sustained frame rate or energy use. Codec support, frame rate, HDR behavior and lock screen options vary by device. Physical-device testing across several chipsets would be needed to quantify power consumption.

## Build identification

| Property | Value |
| --- | --- |
| Application ID | `app.vela.wallpaper` |
| Version | 1.0.0, version code 1 |
| Minimum and target SDK | 26 and 36 |
| Build tools | JDK 17, Gradle 8.13, Android Gradle Plugin 8.11.1 |
| APK | `Vela-1.0.0.apk`, 11,933,970 bytes |
| Signing | Android debug certificate for testing, verified with APK signature schemes v2 and v3 |
| SHA-256 | `2f56ba6dd7d47af8fc6213a0056ffae4dec22491f338eeed48c1570812f5a9b8` |

To verify the downloaded APK, compare the value above with the output of `sha256sum Vela-1.0.0.apk` on Linux or `Get-FileHash .\Vela-1.0.0.apk -Algorithm SHA256` in PowerShell.
