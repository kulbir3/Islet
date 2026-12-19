# Where this code comes from

`Islet.Core` is the platform-independent part of the Windows app at github.com/Prathambist/Islet
(settings, timer, lyrics, listening stats, clipboard history, the Nepali date and the rest),
copied into this repository and changed only where it touched Windows or WPF:

- `System.Windows.Media.Color` → `Islet.Color`, `BitmapSource` → `Islet.CoverImage` (plain pixels)
- DPAPI → `SecretProtector` (AES-GCM, the key kept in the macOS Keychain by the Mac app)
- the Windows-only notification, taskbar, Bluetooth and window code stays on the Windows side

The Nepali month table comes from the open-source nepali-datetime project, as in the Windows app.
`tests/Islet.Core.Tests/Ported` are the Windows app's own unit tests, run through a small stand-in
for xunit so they need no packages.
