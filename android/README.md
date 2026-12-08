<p align="center"><img src="art/islet-icon-512.png" alt="Islet logo" width="128"></p>

# Islet for Android (early version)

**The logo:** the island pill from Islet on the PC, filled with the blue-to-violet of PixelPlay and holding PixelPlay's note disc, with Islet's equalizer bars beside it. The pill has the lit top edge of the Glass theme. It is the launcher icon (with a one-colour version for themed icons on Android 13+), the logo on the Home tab, the notification icon, and the macOS app icon. The source for all of them is one script, `art/make_logo.py`.

A Dynamic Island for your music. A black pill sits at the top of the screen while something plays.
Tap it and it opens into a player card with cover, title, artist, synced lyrics, a seek bar and
previous / play / next buttons.

It works with any music app that shows a media notification: Spotify, YouTube Music, Apple Music,
VLC, a browser, and so on.

## Look

Rounded cards, a floating glass navbar, big titles in Lexend, and a player tinted by the cover with a
wavy seek bar. The island has the same four themes as Islet on the PC: **Midnight**, **Graphite**,
**Album tint** and **Glass**. Pick one on the Home tab, where a live preview shows how it looks and
the real island changes straight away.

## YouTube Music and downloads

Islet can also search YouTube Music, play songs itself, and download them. It is the same code as
the YouTube support in PixelPlay.

- Three tabs: **Home** (the island, its theme and set-up), **YouTube Music** (search) and **Library**
- Search songs, or paste a public playlist link to open it
- Tap a song to play it; the island shows it like any other player
- Download one song or a whole playlist; files go to `Music/Islet`
- **Playlists:** make your own, add songs with the playlist button next to any song, play, rename, delete and download them
- **Library:** Playlists and Songs tabs: your playlists, your downloaded songs (they play without internet), and a button to the Downloads page
- **Lyrics:** tap the mini player to open the full player. It shows synced lyrics that follow the song (tap a line to jump there), static lyrics when no synced ones exist, a sync offset for songs that don't line up, and a manual search for wrong matches. Lyrics come from LRCLIB and are saved on the device after the first lookup
- The Downloads page lists active, finished, failed and cancelled downloads, with progress, cancel and retry
- Long downloads run as several 16 MiB range requests and carry on from the last byte after an error

YouTube access depends on [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0),
so distributing this app means following the GPL-3.0 terms too. YouTube changes its internals often: if songs stop loading, updating that
dependency is the first thing to try.

## Set up

1. Install the APK and open **Islet**.
2. Turn on **Display over other apps**.
3. Turn on **Notification access** for Islet. Islet only reads what is playing; it does not read your messages.
4. Play a song.

On Android 13 and newer, an app installed from a file can have the notification-access switch
greyed out. Open the app's info page, tap the three dots at the top right, choose
**Allow restricted settings**, and try again.

## Build

The GitHub Action builds `Islet-android-debug.apk` and `Islet-android-release.apk` on every change to
`android/`. To build on your own machine you need JDK 17 and the Android SDK (Android Studio has both):

```bash
cd android
./gradlew assembleDebug      # app/build/outputs/apk/debug/
./gradlew assembleRelease    # app/build/outputs/apk/release/
```

### Release signing

If these four repository secrets exist, the release APK is signed with your key:
`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
Without them it is signed with a cached debug key. That still installs, but if the key is ever lost
you have to uninstall the old version first.

## Not done yet

- Bars are animated, not tied to the real audio
- It also shows over full-screen video and in landscape
- Downloaded songs don't get the cover embedded into the file (PixelPlay does)
- Notifications, timer, file shelf and the other Windows features
