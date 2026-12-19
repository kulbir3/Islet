# Islet for Mac, in C#

The Windows app's logic, running on a Mac, with an [Avalonia](https://avaloniaui.net) window on top.
It sits beside the native Swift app in `../macos`; use whichever you like.

```
desktop/
  Islet.Core/        the Windows app's platform-independent code (settings, timer, lyrics, stats,
                     clipboard history, file shelf, weather, the Nepali date, ...) as a plain .NET library
  Islet.Mac/         what it needs from macOS: Spotify and Music through AppleScript, volume, Keychain,
                     the pasteboard, screenshots, launch at login, and the island's state and behaviour
  Islet.Desktop/     the Avalonia app: the island window, its pages, the menu bar icon and Settings
  tests/             361 tests: the Windows app's own, plus new ones for the Mac code
```

## Build

On a Mac with the [.NET 10 SDK](https://dotnet.microsoft.com/download):

```sh
cd desktop
./build-app.sh            # build/Islet-osx-arm64.app (or -x64 on an Intel Mac)
open build/Islet-*.app
```

The **Desktop** GitHub Action does the same for both kinds of Mac and uploads a `.zip` of each.

Run the tests anywhere (Linux, macOS, Windows), with nothing to download:

```sh
dotnet run --project desktop/tests/Islet.Core.Tests
```

The app is not notarised: the first time, right-click it and choose Open. macOS asks to let Islet
control Spotify and Music; say yes.

## What works, and what can't

Ported from the Windows app: the island with its five music views and five themes, the idle clock with
weather and the Nepali date, the timer and focus sessions, the file shelf (drop files, screenshots land
there), clipboard history, listening stats, synced lyrics, scroll-to-change-volume, and Settings.

Not on a Mac, because macOS has no way to do it for an app:

- Windows notifications on the island (Discord, WhatsApp, Messenger), "do not disturb", and Bluetooth
  battery levels
- Music from web players (YouTube Music, SoundCloud): macOS keeps those behind a private API. Spotify
  and Apple Music work.
- The taskbar position, and finding which program has a file locked

Not done yet: the full-screen album screensaver, "Wrapped", dragging files back out of the shelf (a click shows the file in Finder),
the colour picker, the real audio visualizer (the bars move, but not to the sound), and updates.

On a Mac with a notch, the island's middle stays empty so it sits around the notch; the notch's width is
estimated from the menu bar's height.

## Where the code comes from

See [NOTICE.md](NOTICE.md).
