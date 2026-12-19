# Islet for macOS (C#)

This is the native desktop port of Islet, built with C# and Avalonia UI. It is kept separate from the Android and Swift implementations.

## Requirements

- macOS 13 or later
- .NET 10 SDK
- Xcode Command Line Tools

## Run

From this directory:

```bash
dotnet restore Islet.Mac/Islet.Mac.csproj
dotnet run --project Islet.Mac/Islet.Mac.csproj
```

## Current implementation

- Avalonia desktop application shell and dark theme
- Desktop navigation and Dynamic Island preview
- Initial Apple Music play/pause and next-track bridge through macOS AppleScript

## Porting approach

The Windows edition uses WPF, WinForms, Windows notifications, taskbar integration, system watchers and Windows-specific APIs. Those APIs cannot be reused as-is on macOS. Features are being moved into shared C# services with macOS implementations behind platform interfaces.

The port will preserve the PC edition's feature set where macOS allows equivalent behaviour. Windows-only integrations (for example, Windows taskbar embedding and Windows file-lock inspection) need a macOS-native design rather than a line-for-line translation.

## Feature parity checklist

- [x] Desktop app foundation and navigation
- [x] Initial Apple Music controls
- [ ] System-wide Now Playing and media controls
- [ ] Dynamic Island positioning, expansion and animations
- [ ] Artwork lookup, palette extraction and synced lyrics
- [ ] Listening statistics and recap
- [ ] Audio visualizer and screensaver
- [ ] macOS notifications and privacy indicators
- [ ] Volume and display brightness controls
- [ ] Timer and focus sessions
- [ ] File shelf and screenshot intake
- [ ] Clipboard history with secure local storage
- [ ] Colour picker
- [ ] Settings, themes and performance profiles
- [ ] Menu bar integration and launch at login
