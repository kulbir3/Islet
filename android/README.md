# Islet for Android (early version)

A Dynamic Island for your music. A black pill sits at the top of the screen while something plays.
Tap it and it opens into a player card with cover, title, artist, synced lyrics, a seek bar and
previous / play / next buttons.

It works with any music app that shows a media notification: Spotify, YouTube Music, Apple Music,
VLC, a browser, and so on.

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
- Notifications, timer, file shelf and the other Windows features
