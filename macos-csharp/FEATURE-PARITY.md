# Islet macOS feature parity

The C# macOS edition is a native desktop app built with Avalonia. It has a regular resizable app window and an optional floating Dynamic Island window. It is a separate macOS implementation: Windows-only WPF, Win32, taskbar and audio APIs are not copied into the Mac build.

## Available in the current macOS branch

- Desktop window with Overview, Now Playing, Listening Stats, Timer & Focus, Clipboard, File Shelf, Colour Studio, System and Settings pages.
- Floating always-on-top Dynamic Island preview, which can be enabled or disabled.
- Apple Music and Spotify playback detection and play/pause/previous/next controls.
- Seek, shuffle, repeat and system output volume controls.
- Album artwork lookup through the iTunes Search API, with local artwork caching.
- Synced lyrics through LRCLIB, local caching and current-line highlighting.
- Local listening history, daily/all-time listening time, top 10 songs/artists/albums and CSV export.
- Countdown and focus timer with macOS notifications.
- Manual clipboard capture, history, copy-back and clear.
- File shelf with file picker, local copies and open action.
- Colour palette, custom accent colour and HEX copy.
- Launch at login through a macOS LaunchAgent.
- Basic macOS system information (OS version, model, processor, memory, storage, power and uptime).
- Local JSON settings and data under the user's Application Support folder.

## Still to port or replace with macOS-native APIs

These features exist in the Windows PC edition but are not yet implemented in the C# macOS edition:

- Full Dynamic Island state machine, animated compact/circle/tiny/line modes, drag-to-position and top/bottom placement.
- Idle clock, weather and Nepali Bikram Sambat date modes.
- Live audio-loopback visualizer and album-art screensaver.
- Automatic clipboard monitoring, encrypted/pinned clipboard entries and retention cleanup.
- Drag-and-drop shelf, automatic screenshot capture and screenshot previews.
- On-screen colour picker that samples any pixel.
- File-lock inspection and process lookup.
- System-wide notification interception and per-app notification badges.
- Microphone/camera privacy indicators and Do Not Disturb integration.
- Brightness overlay/control, Bluetooth battery indicators and volume HUD replacement.
- Full-screen app detection/hide rules, taskbar integration and Windows shell/tray behaviours.
- Spotify OAuth Like integration, daily recap image and automatic update/signature flow.

## macOS integration notes

- Apple Music/Spotify control uses Apple Events. macOS may ask the user to grant Automation permission.
- Clipboard access uses `pbpaste` and `pbcopy`.
- Notifications use AppleScript's `display notification`.
- Some capabilities require user-granted Accessibility, Screen Recording, Automation or other macOS permissions. Islet should request only the permission needed for a feature.
- The current app is not yet at full feature parity with the Windows PC release. The list above is the implementation status, not a claim that every PC feature already works on macOS.
