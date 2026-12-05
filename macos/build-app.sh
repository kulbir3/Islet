#!/bin/bash
# Builds Islet and wraps it in build/Islet.app (needed so macOS can ask for
# permission to talk to Spotify / Music).
#
# UNIVERSAL=1 ./build-app.sh   builds for both Apple Silicon and Intel
set -euo pipefail
cd "$(dirname "$0")"

if [ "${UNIVERSAL:-0}" = "1" ]; then
    swift build -c release --arch arm64 --arch x86_64
    BIN="$(swift build -c release --arch arm64 --arch x86_64 --show-bin-path)/Islet"
else
    swift build -c release
    BIN="$(swift build -c release --show-bin-path)/Islet"
fi

APP=build/Islet.app
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS"
cp "$BIN" "$APP/Contents/MacOS/Islet"
cp Info.plist "$APP/Contents/Info.plist"
codesign --force --sign - "$APP"

echo "Built $APP"
echo "Run it with:  open $APP"
