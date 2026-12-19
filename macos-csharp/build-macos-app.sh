#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
PROJECT="$ROOT/Islet.Mac/Islet.Mac.csproj"
RUNTIME="${1:-osx-arm64}"
APP_NAME="Islet"
PUBLISH="$ROOT/build/publish"
APP="$ROOT/build/$APP_NAME.app"

case "$RUNTIME" in
  osx-arm64|osx-x64) ;;
  *) echo "Usage: $0 [osx-arm64|osx-x64]" >&2; exit 2 ;;
esac

dotnet publish "$PROJECT" -c Release -r "$RUNTIME" --self-contained true -p:UseAppHost=true -o "$PUBLISH"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS"
cp -R "$PUBLISH/." "$APP/Contents/MacOS/"

cat > "$APP/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleName</key><string>Islet</string>
  <key>CFBundleDisplayName</key><string>Islet</string>
  <key>CFBundleIdentifier</key><string>com.islet.mac</string>
  <key>CFBundleVersion</key><string>1.0.0</string>
  <key>CFBundleShortVersionString</key><string>1.0.0</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleExecutable</key><string>Islet</string>
  <key>LSMinimumSystemVersion</key><string>13.0</string>
  <key>NSAppleEventsUsageDescription</key><string>Islet uses Apple Events to read and control supported music players.</string>
  <key>NSHighResolutionCapable</key><true/>
  <key>LSApplicationCategoryType</key><string>public.app-category.music</string>
</dict>
</plist>
PLIST

chmod +x "$APP/Contents/MacOS/Islet"
echo "Created: $APP"
echo "Open it with: open \"$APP\""
