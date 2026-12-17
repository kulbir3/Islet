# Contributing to Islet

Contributions are welcome. Keep changes focused, document user-visible behavior, and run the smallest relevant test or build command before opening a pull request.

## Repository layout

| Path | Purpose |
|---|---|
| `android/` | Android app written in Kotlin and Jetpack Compose |
| `macos/` | Native macOS app written in Swift and SwiftUI |
| `.github/workflows/` | Android and macOS build workflows |
| `android/app/src/test/` | Android unit tests |
| `android/LICENSES/` | Third-party license notices included with the Android app |

The Android and macOS apps share the Islet concept but have separate implementations.

## Development prerequisites

### Android

- JDK 17
- Android SDK
- Android 10 or newer on a device for end-to-end testing

Android Studio provides the JDK and SDK setup needed for Gradle builds.

### macOS

- macOS 14 or newer
- Xcode Command Line Tools or Xcode
- Swift 5.9 or newer

## Building and testing

### Android

Run commands from the repository root:

```bash
cd android
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew assembleRelease
```

The unit test suite covers island detection and layout, sorting and duplicate handling, song metadata, and lyrics matching. Debug and release APKs are written under `android/app/build/outputs/apk/`.

### macOS

Run commands from the repository root:

```bash
cd macos
./build-app.sh
open build/Islet.app
```

Use a debug build during development:

```bash
CONFIG=debug ./build-app.sh
open build/Islet.app
```

To package both Apple Silicon and Intel architectures:

```bash
UNIVERSAL=1 ./build-app.sh
```

There is currently no macOS test target. Exercise playback integration in the packaged app so macOS automation permissions are available.

## Android permissions

The Android app needs notification-listener access to discover playing media and `SYSTEM_ALERT_WINDOW` to display the island overlay.

- Notification access: app info, **Permissions** or **Notification access**
- Overlay access: app info, **Display over other apps**
- Music files access: optional; used to detect compatible local audio files

When testing an APK installed outside the Play Store, Android 13 or newer may hide notification access behind **Allow restricted settings** in the app's menu.

## macOS permissions

The macOS app uses AppleScript to control Spotify and Apple Music. macOS may prompt for automation access. If a prompt was denied, grant access under **System Settings > Privacy & Security > Automation**.

Use `open build/Islet.app` rather than `swift run` when testing permissions, because the packaged app is needed for complete integration behavior.

## CI

GitHub Actions builds Android changes on Ubuntu and macOS changes on macOS:

- `.github/workflows/android.yml`
- `.github/workflows/macos.yml`

Android CI runs `testDebugUnitTest` once, then builds debug and release APKs. macOS CI builds debug and release universal apps and packages ZIP and DMG artifacts.

## Pull requests

Before opening a pull request:

1. Rebase or merge the latest `main` branch.
2. Run the relevant Android tests or macOS build.
3. Describe the behavior change and include setup steps for permissions or devices.
4. Include screenshots or a short recording for visible UI changes.
5. Keep third-party dependency and licensing changes explicit.

Do not commit local SDK paths, keystores, signing credentials, downloaded media, generated build products, or personal configuration.
