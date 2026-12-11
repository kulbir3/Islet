<p align="center"><img src="art/islet-icon-512.png" alt="Islet logo" width="128"></p>

# Islet for Android

A Dynamic Island for your music. A black pill sits at the top of the screen while something plays.
Tap it and it opens into a player card with the cover, title, artist, synced lyrics, a seek bar and
previous, play and next buttons. It works with any music app that shows a media notification.

## The app

Three tabs:

- **Home.** Your saved songs: *Recently Added* (columns of three that scroll sideways), *Albums* and *Artists* (rows that scroll sideways), and all songs by title. It reads the phone's own music storage, so it works with no internet.
- **YouTube Music.** Search songs or paste a public playlist link. Tap a song to play it. Download one song or a whole playlist.
- **Library.** Chips for *Songs*, *Playlists*, *Albums* and *Artists*. In Songs there is Shuffle, a button that jumps to the song that is playing, and a sort menu (date added, title, artist, duration, each both ways). The two round buttons at the top right open **Downloads** and **Settings**.

Tap the mini player to open the full player: a wavy seek bar, shuffle and repeat, and a lyrics page.

### Saved songs

Downloads go to `Music/Islet`. The Library and Home read that folder straight from the phone, so songs that are
already there show up even if the download list was cleared, and the same song is never listed twice. Covers are
saved on the phone too. Tapping a saved song plays its file, with no internet.

Optional: on the Settings page, **Music files** lets Islet find songs saved by an earlier install.

### Lyrics

Synced lyrics follow the song and you can tap a line to jump to it. Songs with only plain lyrics show those. A
sync offset fixes songs that don't line up, and a manual search fixes wrong matches. Lyrics come from
[LRCLIB](https://lrclib.net) and are kept on the phone after the first lookup.

### The island

An overlay at the top centre of the screen, not part of the app's own screens. It shows whatever is playing,
from any app, and opens for a few seconds when a new song starts.

- **Only where it is needed.** Some phones have an island of their own (Xiaomi HyperOS 3 and newer, ColorOS or OxygenOS 14 and newer, OriginOS 15 and newer, MagicOS 8 and newer). In **Automatic** mode Islet adds its island only on phones without one. This is a guess from the phone maker and system version, so **Always show** in Settings overrides it.
- **Four looks,** the same as Islet on the PC: **Midnight**, **Graphite**, **Album tint** and **Glass**.

### Settings

Library, then the gear in the top right corner. It holds the island switch, when to show it, the theme, and the
permissions (display over other apps, notification access, and the optional music files access).

## Set up

1. Install the APK and open **Islet**.
2. Open **Library**, tap the gear, and turn on **Display over other apps**.
3. Turn on **Notification access**. Islet only reads what is playing; it does not read your messages.
4. Play a song.

On Android 13 and newer, an app installed from a file can have the notification-access switch greyed out. Open
the app's info page, tap the three dots at the top right, choose **Allow restricted settings**, and try again.

Needs Android 10 or newer.

## Build

The GitHub Action runs the unit tests and builds `Islet-android-debug.apk` and `Islet-android-release.apk` on every
change to `android/`. To build on your own machine you need JDK 17 and the Android SDK (Android Studio has both):

```bash
cd android
./gradlew testDebugUnitTest  # sorting, duplicates, island detection, layout sizes
./gradlew assembleDebug      # app/build/outputs/apk/debug/
./gradlew assembleRelease    # app/build/outputs/apk/release/
```

### Release signing

If these four repository secrets exist, the release APK is signed with your key:
`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
Without them it is signed with a cached debug key. That still installs, but if the key is ever lost
you have to uninstall the old version first.

## The logo

The island pill from Islet on the PC, filled with the blue-to-violet of PixelPlay and holding PixelPlay's note disc,
with Islet's equalizer bars beside it. The pill has the lit top edge of the Glass theme. It is the launcher icon (with a
one-colour version for themed icons on Android 13 and newer), the logo on the Home tab, the notification icon, and the
macOS app icon. They are all made by one script, `art/make_logo.py`.

## YouTube

Search, playlists and downloads use [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0), so
passing on a build means following the GPL-3.0 terms. YouTube changes its internals often: if songs stop loading,
updating that dependency is the first thing to try. Long downloads are fetched as several 16 MiB range requests and carry
on from the last byte after an error.

## Not done yet

- The bars are animated, not tied to the real audio
- The island also shows over full-screen video and in landscape
- Downloaded songs don't get the cover embedded into the file
- Every download has the album name "YouTube Music", so Albums mostly shows one album
- Notifications, timer, file shelf and the other Windows features
