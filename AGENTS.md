# Islet — project notes

Islet for Android lives in `android/`. It is one of three related apps, and it follows the other
two:

- **Islet PC** — `Prathambist/Islet` (C#/WinUI, Windows). The ancestor and the reason the app
  exists: the island (pill, circle, small/tiny/line views), Now Playing card, synced lyrics,
  screensaver, statistics, notification bubbles. Island behaviour, view shapes and the settings
  language come from here.
- **PixelPlay** — `kulbir3/pixel` (Kotlin/Compose, Android). The reference for the music app
  underneath: MediaStore library sync, sorting, playlists, folders, playback, download library,
  the rounded-card layout and the floating bottom bar.

The theme is a combination of both and must stay that way: Islet's own colours and type
(`ui/Theme.kt`: Midnight, Surface, Card, CardHigh, Accent, glass rim) with PixelPlay's structure,
spacing and rounded shapes. Do not replace the Islet palette with PixelPlay's, and do not flatten
PixelPlay's layout back into the old list screens.

## Working agreements

- Work branch is `islet.v2`; commits and pushes go to `origin/islet.v2`. `main` is left alone.
- Git identity: `Kulbir <kulbir4721@gmail.com>`.
- Files under `.github/workflows/` can only be pushed by a token with the `workflow` scope. Pushes
  of app code do not need it; if a workflow change is pending, keep it uncommitted rather than
  leaving a commit that blocks every later push.
- Never commit tokens or keys. Clone the two ancestor repos to a temp directory when they are
  needed for reference (never inside this repository). Tokens for them are kept in
  `.git/.ancestor-tokens`, which is not tracked.

## Android library rules (inherited from PixelPlay)

These were learned the hard way there; keep to them in `local/DeviceMusic.kt`:

- Do not filter on `MediaStore.Audio.Media.IS_MUSIC`. Some devices and scanners leave real songs
  flagged as non-music.
- Do not trust `DURATION` alone. A downloaded stream is often indexed with no duration, so a length
  filter silently hides exactly the songs the user just downloaded. Files in this app's own folder
  (`/Music/Islet/`) and MIDI files bypass the floor.
- Ask for `READ_MEDIA_AUDIO` and `POST_NOTIFICATIONS` in one `RequestMultiplePermissions` call on
  Android 13+, `READ_EXTERNAL_STORAGE` below it.
- Refresh the library from a `ContentObserver` on `MediaStore.Audio.Media.EXTERNAL_CONTENT_URI`
  (debounced), not only on app start.
- Album art comes from `content://media/external/audio/albumart/<albumId>`; the cover component falls
  back to a music note when it cannot be loaded.

## Building and checking

- Gradle 8.7 with a JDK 17 and the Android SDK (compileSdk 34). `./gradlew` cannot always download
  its distribution on a restricted network; a local Gradle 8.7 install pointed at an SDK works.
- `:app:assembleDebug` is the usual check. Runtime behaviour (permissions, MediaStore, playback,
  the island overlay) needs a real device or emulator: none is assumed available, so say plainly
  what was not run.
- CI (`.github/workflows/android.yml`) builds a debug and a release APK; a `workflow_dispatch` run on
  `islet.v2` produces both artifacts.
