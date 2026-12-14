#!/usr/bin/env bash
# Takes the signed APK out of the zip downloaded from TAK.gov and puts it in
# 3_final_release/<folder>/ with a RELEASE.md (versions, signature, checksums).
#
#   scripts/release-from-tak-gov.sh -m "What changed"                 # newest zip in ../2_tak_gov_appproved_apk/
#   scripts/release-from-tak-gov.sh -m "What changed" <downloaded.zip>
#
# <folder> is the name of the folder the zip is in, e.g.
# 20261214-145625_ATAK-Plugin-lss-lizdeika-0.0.0
set -euo pipefail

cd "$(dirname "$0")/.."
ATAK_DIR="$(cd .. && pwd)"

CHANGES=""
if [ "${1:-}" = "-m" ]; then
    CHANGES="${2:-}"
    shift 2 || true
fi
[ -n "$CHANGES" ] || { echo 'Say what changed: -m "Initial test plugin"' >&2; exit 2; }

ZIP="${1:-}"
if [ -z "$ZIP" ]; then
    ZIP=$(ls -t "$ATAK_DIR"/2_tak_gov_appproved_apk/*/*.zip 2>/dev/null | head -1 || true)
    [ -n "$ZIP" ] || { echo "No zip in 2_tak_gov_appproved_apk/<folder>/" >&2; exit 1; }
fi
ZIP=$(realpath "$ZIP")
FOLDER=$(basename "$(dirname "$ZIP")")
OUT="$ATAK_DIR/3_final_release/$FOLDER"

APK_NAME=$(unzip -Z1 "$ZIP" | grep -E '\-civ-release\.apk$' | head -1)
[ -n "$APK_NAME" ] || { echo "No *-civ-release.apk in $ZIP" >&2; exit 1; }
unzip -p "$ZIP" build.log | grep -q 'BUILD SUCCESSFUL' || { echo "build.log has no BUILD SUCCESSFUL" >&2; exit 1; }

mkdir -p "$OUT"
unzip -o -q -j "$ZIP" "$APK_NAME" -d "$OUT"
APK="$OUT/$APK_NAME"

# --- APK facts ---------------------------------------------------------------
BT=$(ls -d "${ANDROID_HOME:-$HOME/android-sdk}"/build-tools/* | sort -V | tail -1)
BADGING=$("$BT/aapt2" dump badging "$APK")
VERSION_NAME=$(echo "$BADGING" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1)
MIN_SDK=$(echo "$BADGING" | sed -n "s/^minSdkVersion:'\(.*\)'/\1/p")
LABEL=$(echo "$BADGING" | sed -n "s/^application-label:'\(.*\)'/\1/p")
PLUGIN_VERSION=${VERSION_NAME%% *}
ATAK_VERSION=$(echo "$VERSION_NAME" | sed -n 's/.*\[\(.*\)\].*/\1/p')
case "$MIN_SDK" in
    21) ANDROID="5.0" ;; 23) ANDROID="6.0" ;; 24) ANDROID="7.0" ;; 26) ANDROID="8.0" ;;
    28) ANDROID="9" ;; 29) ANDROID="10" ;; 30) ANDROID="11" ;; *) ANDROID="API $MIN_SDK" ;;
esac

cat > "$OUT/RELEASE.md" <<EOF
# $LABEL $PLUGIN_VERSION

- Plugin version: $PLUGIN_VERSION
- ATAK: $ATAK_VERSION CIV (Google Play)
- Android: $ANDROID+

## Changes

- $CHANGES
EOF

echo "==> $OUT"
ls -la "$OUT"
