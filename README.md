# Vela

Vela turns a video on your phone into a silent, looping Android live wallpaper. The new **Meadow** wallpaper opens on a sunlit cottage with falling leaves, swallows and a curl of chimney smoke. You can also choose **Moonrise**, **Aurora** or **Solstice**. All four animations work offline.

[**Download Vela 1.2.0 APK**](https://github.com/Deeplearning186/Vela/releases/download/v1.2.0/Vela-1.2.0.apk) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v1.2.0) · [Test report](REPORT.md)

Version **1.2.0** introduces a light woodland theme with forest green controls and warm cream backgrounds. This preview uses the same Android debug certificate as version 1.0.0. It requires Android 8.0 or later and a device that supports live wallpapers.

<img src="docs/vela.png" alt="Vela showing Meadow and the four built-in wallpapers" width="300"> <img src="docs/looks.png" alt="The color editor with five live looks" width="300">

## Use Vela

1. Tap a scene under **Wallpapers** or use **Import** to choose a video from your phone. Tap the heart to save a favorite. **View all** opens the library, where you can search by name or filter by favorites and imports.
2. Choose **Trim** to set the loop, **Frame** to crop or fit the video, or **Speed** to adjust playback from 0.5× to 2×. The preview shows how long a loop will take at the selected speed.
3. Try a color preset under **Looks**. Use **Dim** to darken the video by up to 70% for easier reading. **Done** saves an edit for that video. **Cancel** discards it. The undo arrow reverses your last saved edit before you switch videos.
4. Expand the preview to see the screen’s aspect ratio. Tap **Show clock** to check legibility and tap the video to hide the controls. The clock is a preview overlay. Your phone controls the actual lock screen.
5. Tap **Set wallpaper** and confirm in Android. Your phone determines which home and lock screen options are available. After that, **Update wallpaper** applies your changes to all screens using Vela. Draft edits stay in Vela until you apply them.
6. When the current wallpaper matches the editor, tap **Change screens** to reopen Android’s picker. You can also use **Settings → Choose wallpaper screens** while editing a different draft. To remove the live wallpaper, choose another wallpaper in Android.

> **Seeing a still image?** Battery Saver pauses the wallpaper by default. To keep it moving while Battery Saver is on, open Vela’s settings and turn off **Pause in Battery Saver**.

## Playback and power

- Android 8.0 or later with live wallpaper support is required. There is no app-imposed resolution cap. Actual playback, including 3840 × 2160, depends on the device's codec, profile, bitrate and frame-rate support. Try a local H.264 MP4 if a file will not play.
- Media3 prefers hardware decoders. Fill uses the direct codec-to-surface path for ordinary unrotated video with the Original look and no dimming. Color adjustments, Fit and quarter-turn rotation use an additional GPU pass. HDR colors and brightness may vary between the editor and the wallpaper. Audio, text and metadata tracks are disabled.
- The service releases its player when Android hides the wallpaper, the screen switches off or the surface disappears. It keeps the playback position in memory. Battery Saver freezes the frame by default. Severe thermal conditions also pause playback on Android 10 and later.
- The wallpaper uses no wake lock or periodic polling. The editor updates the scrubber only during playback. A lower-resolution, lower-frame-rate source can reduce power use if the display does not need the extra detail.

## Local files and privacy

Vela has no Internet permission, account, analytics or broad photo library access. It retains read access to the files you select. When the provider cannot persist access, Vela makes a private copy if there is room. Removing a video from the library releases that grant or deletes the private copy. The original stays untouched. Keep linked files available locally. A missing file can trigger a fallback to Meadow.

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
- Original animation renderers for [Meadow](tools/artwork/meadow.py), [Moonrise](tools/artwork/moonrise.py), [Aurora](tools/artwork/aurora.py) and [Solstice](tools/artwork/solstice.py) with optional regeneration instructions
- [Meadow painting and animation notes](tools/artwork/meadow.md)
- [Fraunces font license](app/src/main/assets/licenses/Fraunces-OFL.txt) from [Google Fonts](https://github.com/google/fonts/tree/main/ofl/fraunces)
- [Manrope font license](app/src/main/assets/licenses/Manrope-OFL.txt) from [Google Fonts](https://github.com/google/fonts/tree/main/ofl/manrope)
