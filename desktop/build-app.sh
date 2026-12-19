#!/bin/bash
# Builds the Mac app (Islet.Desktop) and wraps it in build/Islet-<arch>.app, which macOS needs
# to ask for permission to talk to Spotify and Music.
#
#   ./build-app.sh                 release build for this Mac
#   RID=osx-x64 ./build-app.sh     for Intel Macs (osx-arm64 for Apple Silicon)
#   CONFIG=Debug ./build-app.sh    debug build
#
# Needs the .NET 10 SDK: https://dotnet.microsoft.com/download
set -euo pipefail
cd "$(dirname "$0")"

CONFIG="${CONFIG:-Release}"
RID="${RID:-}"
if [ -z "$RID" ]; then
    case "$(uname -m)" in
        arm64) RID=osx-arm64 ;;
        *) RID=osx-x64 ;;
    esac
fi

PUBLISH="build/publish-$RID"
APP="build/Islet-$RID.app"

rm -rf "$PUBLISH" "$APP"
dotnet publish Islet.Desktop/Islet.Desktop.csproj -c "$CONFIG" -r "$RID" --self-contained true -o "$PUBLISH"

mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp -R "$PUBLISH/." "$APP/Contents/MacOS/"
cp Info.plist "$APP/Contents/Info.plist"
cp ../macos/Resources/AppIcon.icns "$APP/Contents/Resources/AppIcon.icns"
chmod +x "$APP/Contents/MacOS/Islet"
codesign --force --deep --sign - "$APP"

echo "Built $APP ($CONFIG, $RID)"
echo "Run it with:  open $APP"
