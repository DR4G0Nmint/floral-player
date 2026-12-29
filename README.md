# Floral

Floral is a native Android music player built with Kotlin and Jetpack Compose. It focuses on Opus playback, an app-owned music library, lyrics, playlists and custom artwork.

- Package name: `com.dragon.floral`
- Minimum Android version: Android 8.0 (API 26)
- Target Android version: Android 17 (API 37)

## Features

- **Opus-first playback** with Android Media3 (ExoPlayer). Supported formats: `.opus`, `.mp3`, `.wav`.
- **Own music folder**: imported files are copied into the app folder, so the library stays clean.
- **Song packs**: each song can have a `<song>.floral` ZIP file beside it with metadata, lyrics and artwork.
- **AcoustID recognition**: "Recognize with AcoustID" in a song's menu fingerprints the file locally with Chromaprint (MediaCodec) and looks it up on [AcoustID](https://acoustid.org). If a confident match exists, the title, artist and album from MusicBrainz are written to the song's pack; if not, the song is left untouched. Online lyrics fetching also tries AcoustID first and uses the matched name for the LRCLIB search.
- **Lyrics**: read from the song pack, a loose `.lrc` file, or Opus tags. Import LRC files, edit lyrics, or fetch them from [LRCLIB](https://lrclib.net). Fetching only saves a match when it is close enough.
- **Step Iris animation**: the five-petal loader is used for lyrics/loading spinners and as the small mark on the AMOLED screen.
- **Living flower**: the header mark is alive through motion, not a face. It sways and breathes when idle, swirls and bounces with a wave of petals while music plays, and folds its petals to rest while paused.
- **Playlists**: create, rename, delete playlists and add songs from any track menu.
- **Custom artwork**: choose cover images per song. Images are resized and saved into the song pack.
- **YouTube playlist import**: the app bundles yt-dlp and FFmpeg, so it extracts best-quality Opus audio without an external install. Before each import it fetches the latest stable yt-dlp from GitHub (and falls back to the bundled copy if offline), because YouTube rejects old yt-dlp versions with HTTP 403. A dialog shows the song count, download progress, ETA and errors, with a Cancel button. You can tap outside the dialog to keep using the app; a small notice at the top keeps showing progress and opens the dialog again. A second import cannot start until the first one is cancelled or finishes.
- **Now Playing**: artwork, seek bar, shuffle, repeat, queue, lyrics panel, sleep timer and favorites.
- **AMOLED idle screen and real AOD**: after 15 seconds without touch while music plays, the app fades to a black screen with minimal controls. Swipe up to show the song's lyrics on the black screen and swipe down to hide them; tap anywhere to wake the full interface. When the screen turns off while music is playing, Floral opens its own always-on display over the lock screen at minimum brightness (this replaces the system lock/AOD while music plays). The cover art is about 90% desaturated there, and the AOD mark stays static to save battery. Tap the AOD to wake the app.
- **Splash animation**: a solid adaptive splash shows the five-petal mark running Step Iris while the library loads. When ready, the mark turns one step, scales out and fades while a five-petal portal opens in the splash mask and reveals the app settling into place.
- **Fullscreen and cutouts**: content is padded away from camera cutouts and notches while the background still draws edge to edge.
- **Background playback**: the media notification appears as soon as playback starts and stays available, including while the app is in the foreground. Playback continues when the app is removed from recents.
- **Permissions**: the app asks for audio and notification permissions, full file access (`MANAGE_EXTERNAL_STORAGE`) and unrestricted battery use.

## Library location

```
/storage/emulated/0/Android/data/com.dragon.floral/files/Music/Floral
```

The app only indexes `.opus`, `.mp3` and `.wav` files in this folder.

## Song pack format

For a song like `Track.opus`, the pack is `Track.opus.floral`. It is a ZIP file:

| Entry | Purpose |
| --- | --- |
| `meta.json` | Song metadata (title, artist, album, timestamps) |
| `lyrics.lrc` | Saved lyrics (synced or plain text) |
| `artwork.jpg` | Custom cover image |

Unknown entries are kept when the pack is updated.

## Build

Requirements:

- Android SDK with API 37 platform
- JDK 17
- Gradle wrapper included in the project

Build a debug APK:

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Build a release APK:

```bash
./gradlew :app:assembleRelease
```

The release APK is written to `app/build/outputs/apk/release/app-release.apk`. It is minified and resource-shrunk with R8 and includes only the `arm64-v8a` native libraries. The release APK is about 54 MB, and about 47 MB of that is the bundled Python runtime and FFmpeg that make in-app YouTube import work; the app code itself is a few megabytes. The release build is signed with the debug signing config so it can be installed for testing; set a real release keystore before publishing.

Install on a connected device:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

### AcoustID key

`AcoustIdClient.APP_KEY` currently uses the public example key from the AcoustID documentation. Register an application at <https://acoustid.org/new-application> and replace that value before distributing the app; AcoustID lookups also require a user key from 1 January 2027.

## Project structure

```
app/src/main/java/com/dragon/floral/
├── MainActivity.kt              # Splash screen, fullscreen, Compose entry
├── data/                        # Library, packs, lyrics, AcoustID, metadata, preferences
├── playback/                    # Media3 service, controller, notification
└── ui/                          # Compose screens, theme, components
app/src/main/res/                # Icons, splash animation, themes, colors
```

## License

No license is set for this project.
