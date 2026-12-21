# Vela

Vela turns a video on your phone into a silent, looping Android live wallpaper. Start with **Meadow**, an offline scene of swallows and windblown leaves around a hillside cottage, or import a video of your own.

[**Download Vela 1.3.0 APK**](https://github.com/Deeplearning186/Vela/releases/download/v1.3.0/Vela-1.3.0.apk) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v1.3.0) · [Test report](REPORT.md)

In **1.3.0**, a ginger cat naps among the daisies on the new **My library** card. Tap a heart for a burst of color, or switch between tools while the video stays in place. Turn off **Settings → Interface animations** for a still garden and instant control changes. This setting leaves video playback alone.

**Upgrading from an earlier version** preserves your imported videos, their edits and favorites. Meadow is now the only bundled wallpaper. If your wallpaper or draft used Moonrise, Aurora or Solstice, it switches to Meadow. Videos you imported with those names stay in your library.

This preview uses the same Android debug certificate as version 1.0.0. It requires Android 8.0 or later and a device that supports live wallpapers.

<img src="docs/vela.png" alt="Meadow in the editor above the illustrated garden library card" width="300"> <img src="docs/looks.png" alt="The color editor with five live looks" width="300">

## Use Vela

1. Tap **Import** to choose a video from your phone. Tap the heart to save a favorite. Open **My library** to switch videos, search by name or filter by favorites and imports.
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
- [Meadow animation renderer](tools/artwork/meadow.py) and [animated library illustration](app/src/main/java/app/vela/wallpaper/ui/Garden.kt)
- [Meadow painting and animation notes](tools/artwork/meadow.md)
- [Fraunces font license](app/src/main/assets/licenses/Fraunces-OFL.txt) from [Google Fonts](https://github.com/google/fonts/tree/main/ofl/fraunces)
- [Manrope font license](app/src/main/assets/licenses/Manrope-OFL.txt) from [Google Fonts](https://github.com/google/fonts/tree/main/ofl/manrope)
