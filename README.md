# Vela

Vela turns a video on your phone into a silent, looping Android live wallpaper. It includes Moonrise, an original animated mountain lake, so you can try it without importing a file.

[**Download the Android APK**](https://github.com/Deeplearning186/Vela/releases/download/v1.0.0/Vela-1.0.0.apk) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v1.0.0) · [Project and test report](REPORT.md)

Version 1.0.0 is a preview build signed with an Android debug certificate. It requires Android 8.0 or later and a device that supports live wallpapers.

<img src="docs/vela.png" alt="Vela showing the Moonrise video, framing and playback controls" width="320">

## Use Vela

1. Open **Choose video** and select a video through the Android file picker. Tap the library icon to switch back to a saved video.
2. Use **Trim** to choose a loop, **Fill** to crop or fit the frame, and **1×** to adjust speed. Tap the expand icon to see how the framing looks at screen size. The editor card itself has a different aspect ratio.
3. Tap **Set wallpaper** and confirm in Android. Your phone determines which home and lock screen options are available.
4. Once Vela is active, **Update wallpaper** changes the video on all screens already using Vela. Draft edits stay in the app until you apply them. Use **Settings → Choose wallpaper screens** to reopen Android’s picker for the applied video. To remove the live wallpaper, choose another wallpaper in Android.

> **Seeing a still image?** Battery Saver pauses the wallpaper by default. To keep it moving while Battery Saver is on, open Vela’s settings and turn off **Pause in Battery Saver**.

## Playback and power

- Android 8.0 or later with live wallpaper support is required. There is no app-imposed resolution cap. Actual playback, including 3840 × 2160, depends on the device's codec, profile, bitrate and frame-rate support. Try a local H.264 MP4 if a file will not play.
- Media3 prefers hardware decoders. Fill uses the direct codec-to-surface path for ordinary unrotated video. Fit and quarter-turn rotation can require an additional GPU pass. Audio, text and metadata tracks are disabled.
- The service releases its player when Android hides the wallpaper, the screen switches off or the surface disappears. It keeps the playback position in memory. Battery Saver freezes the frame by default. Severe thermal conditions also pause playback on Android 10 and later.
- The wallpaper uses no wake lock or periodic polling. The editor updates the scrubber only during playback. A lower-resolution, lower-frame-rate source can reduce power use if the display does not need the extra detail.

## Local files and privacy

Vela has no Internet permission, account, analytics or broad photo library access. It retains read access to the files you select. When the provider cannot persist access, Vela makes a private copy if there is room. Removing a video from the library releases that grant or deletes the private copy. The original stays untouched. Keep linked files available locally. A missing file can trigger a fallback to Moonrise.

## Build and test

Use JDK 17 and Android SDK Platform 36 with Build Tools 35.0.0. Open this folder in Android Studio or use the included Gradle 8.13 wrapper. Point `ANDROID_HOME` or the untracked `local.properties` file at the SDK.

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
./gradlew connectedDebugAndroidTest
./gradlew assembleRelease
```

On Windows use `gradlew.bat`. The connected tests require an emulator or a phone. Import tests need API 29 or later. The default output directory is `app/build/outputs/apk`. If OneDrive locks intermediate folders, set `vela.buildDir` in `local.properties` to a dedicated build directory outside the synced folder. The release task creates an optimized unsigned APK. Sign it with a private release key before distributing it.

GitHub Actions builds a debug APK and runs lint and JVM tests on pushes and pull requests. The workflow has read-only repository permissions and does not publish releases.

## Project layout

- [Editor and settings](app/src/main/java/app/vela/wallpaper/ui)
- [Video import and saved selections](app/src/main/java/app/vela/wallpaper/data)
- [Wallpaper engine and player](app/src/main/java/app/vela/wallpaper/engine)
- [Original Moonrise renderer](tools/artwork/moonrise.py) with optional regeneration instructions
- [Manrope font license](app/src/main/assets/licenses/Manrope-OFL.txt) from [Google Fonts](https://github.com/google/fonts/tree/main/ofl/manrope)
