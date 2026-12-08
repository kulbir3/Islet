#!/bin/bash
# Builds Islet and wraps it in build/Islet.app (needed so macOS can ask for
# permission to talk to Spotify / Music).
#
#   ./build-app.sh                     release build for this Mac
#   CONFIG=debug ./build-app.sh        debug build
#   UNIVERSAL=1 ./build-app.sh         Apple Silicon + Intel in one app
set -euo pipefail
cd "$(dirname "$0")"

CONFIG="${CONFIG:-release}"
ARCHS=()
if [ "${UNIVERSAL:-0}" = "1" ]; then
    ARCHS=(--arch arm64 --arch x86_64)
fi

swift build -c "$CONFIG" ${ARCHS[@]+"${ARCHS[@]}"}
BIN="$(swift build -c "$CONFIG" ${ARCHS[@]+"${ARCHS[@]}"} --show-bin-path)/Islet"

APP=build/Islet.app
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp "$BIN" "$APP/Contents/MacOS/Islet"
cp Info.plist "$APP/Contents/Info.plist"
cp Resources/AppIcon.icns "$APP/Contents/Resources/AppIcon.icns"
codesign --force --sign - "$APP"

echo "Built $APP ($CONFIG)"
echo "Run it with:  open $APP"
