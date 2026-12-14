# LSS ATAK plugin

## 0. Prerequisites

- Java 17 (`JAVA_HOME`)
- Android SDK: platform 36, build-tools, platform-tools (`adb`)
- `0_development/devtools/`: ATAK SDK 5.5.1 and the developer ATAK 5.5.1 APK (not in git)
- `0_development/local.properties`: copy from `template.local.properties`
- Phone: USB debugging on

## 1. Build and upload

```bash
lss-atak-plugins/plugins/lss-plugin/atak/0_development/scripts/build-and-upload.sh
```

### On the phone

My Files → Download

<img src="readme_assets/phone-downloads.png" alt="Download folder" width="240">

Select both → More → Move to Secure Folder

<img src="readme_assets/phone-move-to-secure-folder.png" alt="Move to Secure Folder" width="240">

Secure Folder → My Files → Downloads → select both → Install

<img src="readme_assets/phone-secure-folder-install.png" alt="Secure Folder Downloads" width="240">

ATAK → Plugins → LSS - Lizdeika: Loaded

<img src="readme_assets/phone-atak-plugin-loaded.png" alt="LSS plugin loaded" width="480">

## 2. Upload to https://tak.gov/

```bash
lss-atak-plugins/plugins/lss-plugin/atak/0_development/scripts/prepare-tak-gov.sh
```

Output:

```
lss-atak-plugins/plugins/lss-plugin/atak/1_tak_gov_approve/<timestamp>_ATAK-Plugin-lss-lizdeika-<version>/ATAK-Plugin-lss-lizdeika-<version>.zip
```

Login to https://tak.gov/

<img src="readme_assets/tak-gov-login.png" alt="tak.gov logged in" width="720">

https://tak.gov/ → Resources → Third Party Pipeline

<img src="readme_assets/tak-gov-third-party-pipeline.png" alt="Third Party Pipeline" width="720">

Drag and drop `ATAK-Plugin-lss-lizdeika-<version>.zip` → SUBMIT

<img src="readme_assets/tak-gov-drag-and-drop.png" alt="Drag and drop the zip" width="480">

Status: Success → download

<img src="readme_assets/tak-gov-download.png" alt="Download the signed build" width="720">

## 3. Release

Put the downloaded zip in `2_tak_gov_appproved_apk/<timestamp>_ATAK-Plugin-lss-lizdeika-<version>/`

```bash
lss-atak-plugins/plugins/lss-plugin/atak/0_development/scripts/release-from-tak-gov.sh -m "What changed"
```

Output: APK + `RELEASE.md`

```
lss-atak-plugins/plugins/lss-plugin/atak/3_final_release/<timestamp>_ATAK-Plugin-lss-lizdeika-<version>/
```

## 4. Test

Secure Folder → Settings → Apps → uninstall ATAK and LSS - Lizdeika

Settings → Apps → uninstall LSS - Lizdeika

Install ATAK 5.6.0 from Google Play, or the APK from `3_final_release/`

Install the plugin APK from `3_final_release/<timestamp>_ATAK-Plugin-lss-lizdeika-<version>/`:

```bash
adb install ATAK-Plugin-lss-lizdeika-<version>-<commit>-5.6.0-civ-release.apk
```
