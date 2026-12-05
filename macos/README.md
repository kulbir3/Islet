# Islet for macOS (early version)

A Dynamic Island for the Mac. It sits at the top of the screen (growing out of the notch if you have one),
shows what's playing, and opens into a card when you hover over it. Written in Swift and SwiftUI, no
dependencies.

## What works

- Now Playing from **Spotify** and **Apple Music**: title, artist, cover, play/pause, skip, seek
- Synced lyrics from [LRCLIB](https://lrclib.net)
- Pops open for a few seconds when a new song starts
- Colours taken from the album cover
- Menu bar icon with *Launch at Login* and *Quit*

## What doesn't work yet

- Web players (YouTube Music, SoundCloud, ...). macOS only gives these out through a private API
- The bars are animated, not tied to the real audio
- Notifications, timer, file shelf, clipboard, colour picker, stats and the other Windows features

## Build

Needs macOS 14 or newer and Xcode (or just the command line tools).

```bash
cd macos
./build-app.sh
open build/Islet.app
```

The first time a song plays, macOS asks if Islet may control Spotify / Music. Say yes.
If you said no by mistake: System Settings → Privacy & Security → Automation.

For a quick run without the app bundle, use `swift run`. Note that the permission prompt may
not show up that way, so use the app bundle for real use.
