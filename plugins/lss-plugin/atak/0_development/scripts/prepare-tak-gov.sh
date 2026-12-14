#!/usr/bin/env bash
# Makes the source zip for the TAK.gov Third Party Pipeline (https://tak.gov/).
#
#   scripts/prepare-tak-gov.sh
#
# Output: ../1_tak_gov_approve/<timestamp>_ATAK-Plugin-<name>-<version>/ATAK-Plugin-<name>-<version>.zip
# The zip has one root folder, <name>; TAK.gov names the APKs after it.
set -euo pipefail

cd "$(dirname "$0")/.."
DEV_DIR="$PWD"

NAME=$(sed -n 's/^rootProject.name = "\(.*\)"/\1/p' settings.gradle)
VERSION=$(sed -n 's/^ *ext.PLUGIN_VERSION = "\(.*\)"/\1/p' app/build.gradle)
[ -n "$NAME" ] && [ -n "$VERSION" ] || { echo "Can't read rootProject.name or PLUGIN_VERSION" >&2; exit 1; }
LABEL="ATAK-Plugin-$NAME-$VERSION"
TS=$(date +%Y%m%d-%H%M%S)
OUT_DIR="$DEV_DIR/../1_tak_gov_approve/${TS}_$LABEL"

# --- TAK.gov requirements ----------------------------------------------------
fail() { echo "Not ready for TAK.gov: $1" >&2; exit 1; }
grep -q 'android:name="com.atakmap.app.component"' app/src/main/AndroidManifest.xml || fail "AndroidManifest.xml lacks the com.atakmap.app.component activity"
grep -q "name : 'civ'" app/build.gradle || fail "no civ flavor, so no assembleCivRelease"
grep -q "atak-gradle-takdev" app/build.gradle || fail "atak-gradle-takdev plugin not used"
grep -q 'PluginTemplate' app/proguard-gradle-repackage.txt && fail "proguard still repackages as PluginTemplate"

# --- Version comes from git: warn about uncommitted changes -------------------
GIT_TOP=$(git rev-parse --show-toplevel)
if [ -n "$(git status --porcelain -- .)" ]; then
    echo "WARNING: development/ has uncommitted changes. TAK.gov gets them, but the"
    echo "         version name and code come from the last commit: $(git log -1 --format='%h %s')"
fi

# --- Stage: <name>/ = development without local-only files, plus .git ---------
STAGE=$(mktemp -d)
trap 'rm -rf "$STAGE"' EXIT
mkdir "$STAGE/$NAME"
tar -cf - \
    --exclude=./devtools --exclude=./local.properties \
    --exclude=./build --exclude=./app/build --exclude=./.gradle \
    --exclude=./.idea --exclude='*.iml' --exclude='*.apk' --exclude='*.mp4' \
    . | tar -xf - -C "$STAGE/$NAME"
cp -a "$GIT_TOP/.git" "$STAGE/$NAME/.git"

# --- Zip ---------------------------------------------------------------------
mkdir -p "$OUT_DIR"
ZIP="$OUT_DIR/$LABEL.zip"
python3 - "$STAGE" "$NAME" "$ZIP" <<'PY'
import os, sys, zipfile
stage, name, out = sys.argv[1:4]
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for root, dirs, files in os.walk(os.path.join(stage, name)):
        dirs.sort()
        for f in sorted(files):
            p = os.path.join(root, f)
            info = zipfile.ZipInfo.from_file(p, os.path.relpath(p, stage))
            info.compress_type = zipfile.ZIP_DEFLATED
            with open(p, "rb") as fh:
                z.writestr(info, fh.read())  # keeps the executable bit of gradlew
PY

echo "==> $ZIP"
ls -la "$ZIP"
echo "==> Upload it at https://tak.gov/ (Third Party Pipeline)."
