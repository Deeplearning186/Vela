# Vela

Vela turns your photos and videos into silent, animated Android wallpapers. Start with **Meadow**, a cottage in the hills, or bring your own library. Everything works offline.

[**Download Vela 2.1.0 APK**](https://github.com/Deeplearning186/Vela/releases/download/v2.1.0/Vela-2.1.0.apk) · [Release notes](https://github.com/Deeplearning186/Vela/releases/tag/v2.1.0) · [Test report](REPORT.md)

This preview uses the same Android debug signing certificate as 2.0.1. Install it over the previous preview to keep your library. Vela requires Android 8.0 or later and a device with live wallpaper support.

<img src="docs/vela.png" alt="The daylit Vela editor" width="236"> <img src="docs/night.png" alt="The library and lantern after dark" width="236"> <img src="docs/effects.png" alt="Illustrated weather effects" width="236">

## Explore the miniature studio

Tap the smiling sprout beside **Vela** to make it jump. Press and move your finger across **My library** to tilt the bookshelf. A tabby naps on the books, and the lantern comes on when you enable **Dark mode** in Settings. These details stay in the editor, leaving your chosen wallpaper untouched.

The six tools are original 3D miniatures. Open **Effects** to scroll through illustrated weather presets. A check mark on a tool shows which settings are active. Turn off **Interface animations** for a still interface.


## Make a wallpaper

1. Tap **Import** to choose one or more photos and videos, or select **Import a folder** to copy supported media from a folder and its subfolders. Vela skips duplicates and keeps completed imports if you cancel a batch.
2. Open **Effects** to add leaves, blossoms, rain, snow, fireflies, clouds or sunlight. Adjust intensity and speed, or select **None**. Photos start with falling leaves. Under **Touch & clock**, try tilt depth, ripples, fingertip particles and a live clock. Tilt needs compatible motion sensors. Touch interactions depend on your launcher.
3. Use **Frame** to fit or crop, **Looks** to change colors and **Dim** to improve legibility. Videos also support **Trim** and **Speed** from 0.5× to 2×. **Done** saves the edit, **Cancel** discards it and the undo arrow reverts the last saved change.
4. Expand the preview and tap anywhere on the scene to hide its controls. **Show clock** simulates a lock-screen clock. Enable the clock in **Effects** to include it in the actual wallpaper.
5. Tap **Set wallpaper** and confirm in Android. Home and lock screen options depend on your phone. Use **Update wallpaper** to apply edits and **Reapply wallpaper** to restart the same selection. To change where Vela appears, open **Settings → Choose wallpaper screens**.

## Organize and rotate wallpapers

- Open **My library** to search, filter or favorite wallpapers. Tap **Select**, pick items and choose **Collection** to name a group. Open its filter to edit or delete the collection. Deleting the group leaves the media in your library.
- Use the bin beside an import to remove it. If it’s your current wallpaper, you can confirm **Use Meadow and remove**, or cancel and apply a different wallpaper first.
- To reuse a style, first open the source wallpaper in the editor. In **My library → Select**, choose the targets and tap **Copy style**. This copies framing, color, dimming, effects and compatible video speed settings. Each video keeps its own trim.
- Tap the playlist icon next to Settings. Use **One list** for a single source, or **Schedule** to pick a collection, all wallpapers or favorites for each of three periods. Set their start hours in local time. Night runs until the next morning.
- Pick a change interval from one minute to one day, or use **Manual**. Scheduled period changes still run in manual mode. Enable **Shuffle** for randomized order and **Double-tap to skip** on compatible launchers. Tap **Start playlist**. Use **Next** to skip a wallpaper. **Stop** keeps the last item shown. **All wallpapers** includes Meadow. Choose Favorites or a collection to rotate through your own media only. **Use only this wallpaper** exits rotation and applies the current draft.

## Settings

- **Dark mode** switches the editor to deep forest greens. **Interface animations** controls the garden, editor transitions and fades between wallpapers. **Autoplay previews** controls playback when you open an item.
- **Playback & power** offers Eco (15 fps), Balanced (30 fps) and Ultra (60 fps) targets. A lower target reduces drawing and overlay resolution. Video frame rate depends on the original file, playback speed and hardware. Vela does not interpolate additional video frames.
- **Automatic quality** switches to Eco during Battery Saver, when the phone runs warm on supported Android versions, or below the selected unplugged battery threshold. Set the threshold to zero to disable the percentage rule. **Pause in Battery Saver** takes priority and freezes the wallpaper.
- **Storage & backup** shows how much space private copies use. **Export settings** writes a local JSON file with settings, edits, favorites, collections and playlists. Backups contain media names and file references. Store them privately. On another device, import the media first and then use **Restore settings**. Vela matches available items and reports missing ones. The backup does not contain the photos or videos.

## Playback and privacy

Vela requires no account, internet permission or broad gallery access. It retains access to individual files where possible. Folder imports and files that cannot be linked are copied into private storage. Removing an item releases the link or deletes the private copy. Your original files stay untouched.

Media3 prefers hardware video decoders and supports 4K when the device can decode the source. Effects, frame limiting, Fit and some rotations use additional GPU processing. HDR appearance can vary. Vela disables audio, text and metadata tracks.

The service releases playback resources while hidden or when the display is off. Playlist timing is recalculated when the wallpaper becomes visible, without background alarms. Severe thermal conditions pause playback on Android 10 and later. Videos imported by older versions may lack frame-rate data. Vela skips frame limiting for those videos.

If playback fails, Vela retries the same item up to three times. Later attempts use Fill without video effects or frame limiting, or a lower resolution for photos. The saved settings, trim and speed stay intact. If you see a playback warning, use **Reapply wallpaper** to retry your settings. If the linked file moved or lost access, import it again. Vela can reconnect moved files when their saved content fingerprints match. A file that is still missing may leave the surface blank until you restore it or choose another wallpaper.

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
- [Media import, playlists and saved selections](app/src/main/java/app/vela/wallpaper/data)
- [Wallpaper engine and player](app/src/main/java/app/vela/wallpaper/engine)
- [Blender models and render instructions for the 3D miniatures](tools/artwork/studio.md)
- [Meadow animation renderer](tools/artwork/meadow.py) and [animated library illustration](app/src/main/java/app/vela/wallpaper/ui/Garden.kt)
- [Meadow painting and animation notes](tools/artwork/meadow.md)
- [Fraunces font license](app/src/main/assets/licenses/Fraunces-OFL.txt) from [Google Fonts](https://github.com/google/fonts/tree/main/ofl/fraunces)
- [Manrope font license](app/src/main/assets/licenses/Manrope-OFL.txt) from [Google Fonts](https://github.com/google/fonts/tree/main/ofl/manrope)
