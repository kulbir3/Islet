<p align="center"><img src="android/art/islet-icon-512.png" alt="Islet logo" width="128"></p>

<h1 align="center">Islet</h1>

<p align="center">A Dynamic Island for your music, on Android and Mac.</p>

<p align="center">
  <a href="https://github.com/kulbir3/Islet/actions/workflows/android.yml"><img src="https://github.com/kulbir3/Islet/actions/workflows/android.yml/badge.svg" alt="Android build"></a>
  <a href="https://github.com/kulbir3/Islet/actions/workflows/macos.yml"><img src="https://github.com/kulbir3/Islet/actions/workflows/macos.yml/badge.svg" alt="macOS build"></a>
</p>

Islet puts a small black pill at the top of the screen while music plays. Tap it and it opens into a
player with the cover, the title, synced lyrics, a seek bar and the play, skip and previous buttons.
It works with whatever you already listen to, and it has four looks: Midnight, Graphite, Album tint and Glass.

The idea and the look come from [Islet for Windows](https://github.com/Prathambist/Islet) by Prathambist.
This repo holds the Android and Mac versions.

## What is in here

| Folder | What it is | State |
|---|---|---|
| [`android/`](android/) | The Android app, written in Kotlin | Builds and passes its tests on GitHub Actions. Early version. |
| [`macos/`](macos/) | The Mac app, written in Swift | Builds on GitHub Actions. Early version, not tried on a Mac yet. |

## The Android app

- **The island.** An overlay at the top centre of the screen. It shows what is playing in any music app (Spotify, YouTube Music, VLC, a browser and so on) and pops open when a new song starts.
- **Only where it is needed.** Some phones already have an island of their own. In Automatic mode Islet adds its island only on phones that don't. You can force it on in Settings.
- **YouTube Music.** Search songs, open a public playlist by pasting its link, play it, and download it.
- **Downloads.** Songs are saved in `Music/Islet`. The Downloads page shows progress, speed, cancel, retry and history.
- **Library.** Your saved songs, your own playlists, and your albums and artists. Sort by date added, title, artist or duration. Saved songs play with no internet.
- **Home.** Recently added songs, albums and artists, scrolling sideways, with all your songs below.
- **Lyrics.** Synced lyrics that follow the song (tap a line to jump to it), plain lyrics when there are no synced ones, a sync offset, and a manual search for wrong matches. They come from [LRCLIB](https://lrclib.net) and are kept on the phone after the first time.
- **Settings.** Open the Library and tap the gear. The island switch, when to show it, the theme, and the permissions are there.

More detail is in [`android/README.md`](android/README.md).

### Get it

Every change to `android/` is built by GitHub Actions.

1. Open the **Actions** tab, then the latest **Android** run.
2. Download `Islet-android-release` (small, for everyday use) or `Islet-android-debug` (bigger, slower, for testing) from the **Artifacts** list at the bottom of the page. You need to be signed in to GitHub.
3. Unzip it and install the `.apk`. Android needs to be version 10 or newer.

Play Protect may block the install. Islet asks for notification access and for drawing over other apps, and
Play Protect is careful with apps from outside the Play Store that ask for those. Pause "Scan apps with Play
Protect" in the Play Store, install, then turn it back on.

### Set it up

1. Open Islet, go to **Library** and tap the gear in the top right corner.
2. Turn on **Display over other apps**.
3. Turn on **Notification access**. Islet only reads what is playing. It does not read your messages.
4. Play a song.

On Android 13 and newer, an app installed from a file can have the notification-access switch greyed out.
Open the app's info page, tap the three dots at the top right, choose **Allow restricted settings**, and try again.

## The Mac app

A small Swift app. The island hangs from the top of the screen and grows out of the notch if there is one.
It shows what Spotify and Apple Music are playing, with synced lyrics and the cover's colours. See
[`macos/README.md`](macos/README.md).

## Build it yourself

```bash
# Android: needs JDK 17 and the Android SDK (Android Studio has both)
cd android
./gradlew testDebugUnitTest   # the tests
./gradlew assembleDebug       # the debug APK
./gradlew assembleRelease     # the release APK

# Mac: needs macOS 14 or newer and Xcode (or just the command line tools)
cd macos
./build-app.sh
open build/Islet.app
```

The release APK is signed with your own key when these four repository secrets are set:
`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`.
Without them it is signed with a temporary key. That still installs, but if the key changes you have to
uninstall the old version before installing a new one.

## Things to know

- **YouTube.** Searching and downloading go through [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor). YouTube changes often, so if songs stop loading, updating that library is the first thing to try. Downloading from YouTube is against YouTube's terms, so keep it to personal use.
- **Licence.** There is no licence file in this repo yet. NewPipeExtractor is GPL-3.0, so if you pass on a build of the Android app you need to follow the GPL-3.0 terms. The Lexend font is under the SIL Open Font License (see [`android/LICENSES`](android/LICENSES)).
- **Not done yet.** The bars on the island are animated, not tied to the real audio. The Mac app does not see web players. Most of the Windows extras (timer, file shelf, clipboard and so on) are not here.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for development setup, project layout, test commands, and pull request expectations.

## Thanks

- [Islet for Windows](https://github.com/Prathambist/Islet) by Prathambist, for the island and its themes
- PixelPlay, for the look of the app
- [LRCLIB](https://lrclib.net), for the lyrics
- [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), for YouTube
- [Lexend](https://github.com/googlefonts/lexend), for the titles
