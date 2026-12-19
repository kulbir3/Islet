# Islet macOS feature parity

The C# macOS edition is a desktop app built with Avalonia. macOS protections and missing public APIs mean some Windows PC features need a macOS-specific design rather than a direct port.

## Implemented in the macOS branch

- Desktop window with Overview, Now Playing, Listening Stats, Timer & Focus, Clipboard, File Shelf, Colour Studio, System, Settings and Mac Features.
- Apple Music and Spotify playback detection and controls, including seek, shuffle, repeat and system output volume.
- Album artwork lookup/cache, synced lyrics, listening history, Top 10 lists and CSV export.
- Timer/focus countdown and Islet notifications.
- Manual clipboard history, file shelf, colour palette and launch at login.
- macOS system information.
- Automatic screenshot detection while the Mac Features window is open. It watches the standard Desktop and Pictures folders for newly created screenshot-named image files.
- File-lock inspection using macOS `lsof`.
- Bluetooth battery information when macOS reports battery values through `system_profiler`.
- Weather lookup through Open-Meteo and Bikram Sambat date lookup through Trisambat calendar data (internet required).
- Display brightness adjustment through the optional Homebrew `brightness` command.
- Animated playback-style visualizer and a full-screen album-art screensaver using the current Music/Spotify track artwork.
- A draggable floating Dynamic Island demo with compact/expanded animated states.

## macOS limitations (not falsely claimed as implemented)

- **System-output audio capture:** macOS does not expose a general public system-audio loopback API to ordinary apps. The included visualizer is an animated playback-style visual, not a live audio waveform. True loopback needs a signed virtual audio driver and user setup.
- **System-wide notification monitoring:** macOS does not provide a supported public API for reading every other app's notifications. Islet can send its own notifications, but cannot intercept the system notification stream.
- **Microphone/camera live-use indicators:** macOS owns the orange/green privacy indicators. Third-party apps cannot reliably query the global live-use state through a supported public API. Islet links to macOS Privacy & Security settings instead.
- **Brightness:** requires the optional `brightness` CLI (`brew install brightness`); availability can vary by Mac and display.
- **Screenshot detection:** currently watches Desktop and Pictures only, and runs while the Mac Features window remains open. A custom screenshot save location is not detected yet.
- **Dynamic Island:** the new draggable window demonstrates compact/expanded animation. It is not yet the full Windows state machine with all tiny/line/circle modes, persistent edge docking and every media/notification state.
- Windows-only taskbar, shell, Win32 and WPF integrations have no direct macOS equivalent.

## Privacy and permissions

- Screenshot detection is opt-in and starts only when the user presses its button.
- File-lock checks inspect the path the user enters.
- Weather and calendar requests send the entered city/date to their public services.
- Music control uses Apple Events and may require Automation permission.
- Clipboard access uses `pbpaste` / `pbcopy`.
- macOS continues to manage camera/microphone indicators and notification privacy.
- Local Islet data is stored under `~/Library/Application Support/Islet`.

