# Floral

Floral is a native Android music player built with Kotlin and Jetpack Compose. It focuses on Opus playback, an app-owned music library, lyrics, playlists and custom artwork.

- Package name: `com.dragon.floral`
- Minimum Android version: Android 8.0 (API 26)
- Target Android version: Android 17 (API 37)

## Features

- **Opus-first playback** with Android Media3 (ExoPlayer). Supported formats: `.opus`, `.mp3`, `.wav`.
- **Own music folder**: imported files are copied into the app folder, so the library stays clean.
- **Song packs**: each song can have a `<song>.floral` ZIP file beside it with metadata, lyrics and artwork.
- **Lyrics**: read from the song pack, a loose `.lrc` file, or Opus tags. Import LRC files, edit lyrics, or fetch them from [LRCLIB](https://lrclib.net). Fetching only saves a match when it is close enough.
- **Playlists**: create, rename, delete playlists and add songs from any track menu.
- **Custom artwork**: choose cover images per song. Images are resized and saved into the song pack.
- **YouTube playlist import**: the app bundles yt-dlp and FFmpeg, so it extracts best-quality Opus audio without an external install.
- **Now Playing**: artwork, seek bar, shuffle, repeat, queue, lyrics panel, sleep timer and favorites.
- **AMOLED idle screen**: after 15 seconds without touch while music plays, the app fades to a black screen with minimal controls.
- **Splash animation**: animated flower mark with a mask-style exit into the library.
- **Fullscreen**, greeting with the user's name, and a rotating header mark.
- **Background playback**: a media notification and playback continue when the app is removed from recents.
- **Permissions**: the app asks for audio and notification permissions and requests unrestricted battery use.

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

Install on a connected device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Project structure

```
app/src/main/java/com/dragon/floral/
├── MainActivity.kt              # Splash screen, fullscreen, Compose entry
├── data/                        # Library, packs, lyrics, metadata, preferences
├── playback/                    # Media3 service, controller, notification
└── ui/                          # Compose screens, theme, components
app/src/main/res/                # Icons, splash animation, themes, colors
```

## License

No license is set for this project.
