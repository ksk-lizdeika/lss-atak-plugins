#!/usr/bin/env bash
# Builds the LSS plugin (debug, ATAK 5.5.1) and copies it, together with the
# developer ATAK 5.5.1 APK, to the phone's Download folder.
#
#   scripts/build-and-upload.sh            build + copy to Download
#   scripts/build-and-upload.sh --install  build + copy + install both APKs
#   scripts/build-and-upload.sh --no-build copy the last build only
#
# Works on Linux and in WSL. In WSL the phone is usually connected to Windows,
# so the Windows adb.exe is used when it is found.
set -euo pipefail

cd "$(dirname "$0")/.."
DEV_DIR="$PWD"
PHONE_DIR=/sdcard/Download

BUILD=1
INSTALL=0
for arg in "$@"; do
    case "$arg" in
        --install) INSTALL=1 ;;
        --no-build) BUILD=0 ;;
        -h|--help) sed -n '2,10p' "$0"; exit 0 ;;
        *) echo "Unknown option: $arg" >&2; exit 2 ;;
    esac
done

# --- Java 17 -----------------------------------------------------------------
if [ -z "${JAVA_HOME:-}" ] && [ -d "$HOME/opt/mamba/envs/atak/lib/jvm" ]; then
    export JAVA_HOME="$HOME/opt/mamba/envs/atak/lib/jvm"
fi
if [ -n "${JAVA_HOME:-}" ]; then
    export PATH="$JAVA_HOME/bin:$PATH"
fi

# --- adb ---------------------------------------------------------------------
ADB="${ADB:-}"
if [ -z "$ADB" ]; then
    WIN_ADB=$(ls /mnt/c/Users/*/AppData/Local/Android/Sdk/platform-tools/adb.exe 2>/dev/null | head -1 || true)
    if [ -n "$WIN_ADB" ]; then
        ADB="$WIN_ADB"
    elif command -v adb >/dev/null; then
        ADB=adb
    else
        echo "adb not found. Install Android platform-tools or set ADB=/path/to/adb" >&2
        exit 1
    fi
fi

# Windows adb.exe needs Windows paths
adb_path() {
    case "$ADB" in
        *.exe) wslpath -w "$1" ;;
        *) echo "$1" ;;
    esac
}

# --- Build -------------------------------------------------------------------
if [ "$BUILD" = 1 ]; then
    echo "==> Building assembleCivDebug"
    java -version 2>&1 | head -1
    ./gradlew assembleCivDebug
fi

PLUGIN_APK=$(ls -t app/build/outputs/apk/civ/debug/*-civ-debug.apk 2>/dev/null | head -1 || true)
ATAK_APK=$(ls -t devtools/dev-atak/ATAK-*-civ-debug.apk 2>/dev/null | head -1 || true)
[ -n "$PLUGIN_APK" ] || { echo "No plugin APK in app/build/outputs/apk/civ/debug/; build first." >&2; exit 1; }
[ -n "$ATAK_APK" ] || { echo "No developer ATAK APK in devtools/dev-atak/." >&2; exit 1; }

# --- Phone -------------------------------------------------------------------
echo "==> Phone"
"$ADB" get-state >/dev/null 2>&1 || { echo "No phone found. Connect it over USB and allow USB debugging." >&2; exit 1; }
"$ADB" devices -l | sed -n '2p'

for apk in "$ATAK_APK" "$PLUGIN_APK"; do
    name=$(basename "$apk")
    echo "==> Copying $name to $PHONE_DIR"
    "$ADB" push "$(adb_path "$DEV_DIR/$apk")" "$PHONE_DIR/$name"
    # Make it show up in the Files app right away
    "$ADB" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE \
        -d "file://$PHONE_DIR/$name" >/dev/null
done

if [ "$INSTALL" = 1 ]; then
    echo "==> Installing developer ATAK"
    "$ADB" install -r --user 0 "$(adb_path "$DEV_DIR/$ATAK_APK")"
    echo "==> Installing LSS plugin"
    "$ADB" install -r --user 0 "$(adb_path "$DEV_DIR/$PLUGIN_APK")"
fi

echo "==> Done. On the phone: Files > Download"
