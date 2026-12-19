# Islet for macOS — C# desktop edition

The C# edition is a separate Avalonia desktop app. It does not replace the Android app or the existing Swift macOS target.

## Requirements
- macOS 13+
- .NET 10 SDK
- Xcode Command Line Tools

## Run
From the repository root:

```bash
cd macos-csharp
dotnet restore Islet.Mac/Islet.Mac.csproj
dotnet run --project Islet.Mac/Islet.Mac.csproj
```

## Implemented in this branch
- Avalonia desktop window with Overview, Now Playing, Listening Stats, Timer & Focus, Clipboard, File Shelf, Colour Studio, System and Settings pages.
- Apple Music and Spotify control/query through macOS AppleScript, including play/pause, previous/next, seek, shuffle and repeat.
- Floating, always-on-top Dynamic Island window.
- Synced lyric lookup from LRCLIB, local caching and playback-position highlighting.
- Album artwork lookup through Apple's iTunes Search API with a local image cache.
- Local listening history, top 10 songs/artists/albums and CSV export.
- Countdown/focus timer with macOS notification.
- Clipboard capture-on-demand and copy-back through pbpaste/pbcopy.
- File shelf that copies selected files into Islet's application data folder.
- Colour palette and saved accent preference.
- Launch-at-login LaunchAgent plist support.\n- Basic Mac system dashboard (model, OS, processor, memory, storage, power and uptime).

See [FEATURE-PARITY.md](FEATURE-PARITY.md) for the full list of working features and Windows features still waiting for macOS-native replacements.\n\n## Build a local app bundle
```bash
dotnet publish Islet.Mac/Islet.Mac.csproj -c Release -r osx-arm64 --self-contained true
```
For Intel Macs use `osx-x64`. The publish output is a native .NET app directory; wrap it in a signed/notarized .app bundle before distributing it to other Macs.

## macOS permissions
The first AppleScript action may prompt for Automation permission. Clipboard access uses the macOS pasteboard command-line tools. Islet only captures clipboard text when the user presses **Capture current clipboard**; it does not silently monitor the clipboard. Launch-at-login writes `~/Library/LaunchAgents/com.islet.mac.plist`.

## Platform notes and limits
The Windows edition contains Windows-only integrations (taskbar embedding, Windows notification interception, privacy watchers, file-lock inspection, device battery watchers and Windows shell hooks). Those APIs cannot be copied to macOS. This port provides macOS equivalents where practical; some system-wide features need separate native entitlements or APIs. Album artwork retrieval, word-level lyrics, audio visualization, screenshot interception, brightness control, and a native menu-bar status item are not claimed as complete in this first functional desktop pass.

Listening history, settings, clipboard entries, shelf files, lyrics and artwork caches are stored locally in `~/Library/Application Support/Islet`. Lyrics and artwork searches send the current track's artist/title to LRCLIB and Apple's iTunes Search API.
