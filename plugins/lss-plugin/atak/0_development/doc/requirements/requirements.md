# LSS Plugin – Complete Requirements

- **Status:** Draft v24 (smaller "LSS - Lizdeika" title and lower header for more card space, cards 5% lower: 72 dp, icons 32 dp; panel split back to 1.4 : 1, 5 cards per row, icons 34 dp, cards 76 dp high, placed marker opens its property window, 4 cards per row, cards another 20% smaller, icons 42 dp, card names and console 12 sp; map goes to the placed marker with ATAK's focus highlight; LOGIN QR result goes to the console, no result screen; console font same as card names; HOSTILE card renamed ENEMY, no green frame on success, toolbar icon = solid disc with symbols cut out, because ATAK tints toolbar icons white; plugin list = white disc with black emblem, picture icons, ATAK Point Dropper icons for markers, DOWNLOADED FILES removed from the panel, portrait full-screen QR scanner, 10 action cards in 5 columns, TOC log cards, markers at own position, LSS emblem icon)
- **Target:** ATAK-CIV 5.6.0 (Google Play build)
- **Development target:** self-built developer ATAK 5.5.1.10 in Samsung Secure Folder (§16)
- **Distribution:** TAK.gov Third Party Pipeline
- **Based on:** Official TAK plugintemplate (`atak-gradle-takdev` 3.+)
- **Package:** `com.lizdeika.atak.lss`

---

## 0. Review notes (decisions taken)

- **Grid: 5 cards per row.** 10 action cards in 2 full rows; the empty cells of the last row keep every card the same width. Rows grow automatically when cards are added in `LssButtons.java`.
- **DOWNLOADED FILES removed from the panel** (user decision). There is no card and no button for it. LOGIN QR still stores, extracts and records every file internally (`lss-index.json`), so the manager (§7) can be shown again later without changing the pipeline.
- **Card content.** Each card shows only a **picture icon** (no words in the icon) and the name under it. Marker cards use **the same icons as ATAK's Point Dropper** (loaded from ATAK at runtime); the other cards use Material-style vector icons. The description stays in the configuration (accessibility text). The status is shown as the **border colour**; the history opens with a **long press**.
- **Marker cards place at the own position** (the self marker / GPS), not at a map tap. Without a GPS fix nothing is placed and the card turns red. After placing, the map goes to the new marker, highlights it and **opens the marker's property (details) window**, so name, type, remarks etc. can be edited right away.
- **Marker card icons are coloured** (yellow / green / red / blue, orange for equipment) with a tinted fill, so they are easy to tell apart.
- **MeshCore antenna symbol.** Uses CoT type `a-f-G-E-S` (friendly ground equipment, sensor) with callsign prefix "MeshCore". Change it in `LssButtons.java` if another symbol is wanted.
- **LSS toolbar / plugin icon.** Made from the original emblem artwork (`doc/temp/images.jpg`): only the black parts are kept (ring, eye, eagle, circuit lines), everything else is fully transparent (alpha 0); the aspect ratio is kept (square).
  - Master: `doc/temp/lss_icon_black.png` (black parts only, rest transparent).
  - Reversed versions: the ring and the inside of the disc are solid, and the eye, eagle and circuit lines are cut out (transparent); outside the disc is transparent. File: `doc/temp/lss_icon_black_reverse.png`.
  - **Plugin list / APK icon** (`ic_launcher.png`): the black emblem on an **opaque white disc** (`doc/temp/lss_icon_white_disc.png`); only outside the disc is transparent.
  - **Toolbar / tool button** (`lss_tool_icon.png`): ATAK tints toolbar icons to one colour (white), so only the alpha shape counts. The icon is the **reversed** emblem: a solid disc with the eye, eagle and circuit lines cut out (`doc/temp/lss_icon_black_reverse.png`). After tinting it shows as a white disc with the emblem in the background colour.
  - Sizes: `res/drawable-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/` (48/72/96/144/192 px).
- **Console.** Only a COPY icon; no filters and no CLEAR button. The log is **deleted when the plugin is unloaded**.
- **Paths.** Android paths are case-sensitive and ATAK's folders are lower-case. `ATAK/TOOLS/LSS/` is implemented as `atak/tools/lss/` under ATAK's root (ATAK `FileSystemUtils`).
- **QR technology.** ATAK has no QR API for plugins. The plugin bundles ZXing core (pure Java, Apache 2.0) and uses Camera2 inside the panel. No Play Services.
- **Manual URL entry.** Fallback when the camera is denied or the QR is damaged; also used for testing.
- **ATAK data packages.** A ZIP with `MANIFEST/manifest.xml` is imported **as a whole** through ATAK's import (`USER_HANDLE_IMPORT_FILE_ACTION`), so server connection, certificates and map sources are applied by ATAK itself. Other ZIPs are imported file by file.
- **Data package repair (found on the real server package).**
  - The t22.sauliai.lt package lists `certs/config.pref` and `certs/*.p12` in its manifest, but stores them at the ZIP root.
  - ATAK silently skips manifest entries it can't find (checked in the ATAK source), so the login (server + certificates) would be lost.
  - LSS repairs this: each missing manifest entry is matched by filename. A fixed copy goes to `atak/tools/lss/work/` and is handed to ATAK. The original ZIP is kept unchanged.
  - The server should still be fixed to put the files under `certs/`.
- **Server login check.** After a data package with a `cot_streams` connection is imported, LSS watches ATAK's server list (max 60 s) and reports "server added" and "connected" in the card status and console.
- **Security.**
  - HTTPS only; confirm the host before downloading.
  - Limits: 200 MB download, 1 GB extracted, 2,000 entries.
  - Path-traversal protection; nothing is executed.
  - Passwords, full URLs (they carry tokens) and private keys are never logged; only the host and the file names are logged.
- **Card tap vs. long press.** A tap runs the action; a long press opens the card's history.
- **DELETE** removes the staged file only. Data already imported into ATAK is removed with ATAK's own tools.
- **Persistence.** JSON files under `atak/tools/lss/`: `lss-index.json` (files), `lss-cards.json` (card status and history), `lss-log.jsonl` (console).
- **Build acceptance (#24).** The 5.6.0 SDK is tak.gov-only. Locally the release build is verified against 5.5.1; the 5.6.0 build is proven by the pipeline.

---

## 1. Goal

The ATAK-CIV plugin **LSS** opens a panel containing:
- 10 action cards, 5 per row, with picture icons and individual execution statuses (border colour).
- A global SYSTEM CONSOLE showing logs from all cards.

The panel is field-friendly, responsive and uses ATAK's dark style.

## 2. Plugin integration

- **FR-1.1** Toolbar button **"LSS - Lizdeika"** in ATAK's tool / overflow menu, with the LSS emblem icon (white disc, black ring, eye above an eagle); the same icon is shown in ATAK's plugin list. The same title is the plugin name in ATAK's plugin list and the panel header.
- **FR-1.2** Tapping LSS opens the LSS drop-down panel.
- **FR-1.3** Tapping LSS again closes the panel.
- **FR-1.3a** Header: compact, to leave more space for the cards. Title "LSS - Lizdeika" 14 sp bold (was 18 sp); header min height 32 dp (was 48 dp); the BACK button on sub-screens is 40 dp high.
- **FR-1.4** ATAK Back closes a sub-screen first (scanner, files, history), then the panel.
- **FR-1.5** Official ATAK 5.x plugin architecture (`IPlugin`, `AbstractPlugin`, `DropDownReceiver`).

## 3. Main interface – card grid

- **FR-2.1** 5 cards per row (`LssButtons.COLUMNS = 5`): 10 action cards in 2 rows (if cards are added, empty cells of the last row keep the width).
- **FR-2.2** All cards have exactly the same size and the same structure:
  - Cards are small, **5 per row** (user decision):
    - Fixed height 72 dp (128 → 102 → 82 → 76 → 72 dp; the last step 5% lower).
    - Width: 95% of one fifth of the row; the cards of a row are centred (row weightSum = 5 / 0.95, `CARD_SCALE` in `LssDropDownReceiver`).
    - Inner padding 3 dp, gap 3 dp.
  - A fixed icon area: a 32 dp picture icon, centred (smaller icons, user decision; 5% smaller with the card height).
  - The name under the icon, always 2 lines high, so all cards line up.
- **FR-2.3** Spacing: 8 dp panel padding, 6 dp gap around each card, 8 dp padding inside each card.
- **FR-2.4** Picture icons only, no words inside the icon; the card name (12 sp, 2 lines) is under the icon.
  - Marker cards (SENSOR CAMERA, UNKNOWN, NEUTRAL, ENEMY, FRIEND) show ATAK's own Point Dropper drawables `sensor`, `unknown`, `neutral`, `hostile`, `friendly`, looked up by name in ATAK at runtime (works across ATAK versions).
  - If ATAK does not have one of them, a built-in vector fallback is used (yellow quatrefoil, green square, red diamond, blue rectangle, camera).
  - Other cards use single-colour vector icons (Material icons, Apache 2.0), tinted light blue; equipment (MeshCore) is orange.
- **FR-2.5** The status is shown as the border colour:
  - Grey (thin): IDLE
  - Blue: RUNNING
  - SUCCESS: no frame colour (same thin grey border as IDLE); success is shown in the console and the card history (user decision: no green frame)
  - Red: FAILED
  - Dimmed card: DISABLED
- **FR-2.6** Names, icons, descriptions and actions are defined in one central configuration (`LssButtons.java`).
- **FR-2.7** Vertical scrolling; portrait and landscape; dark style; visible pressed state.

## 4. Card definitions

- **Layout:**
  - Row 1: LOGIN QR, CALLSIGN, LEAVE TOC, BACK TO TOC, SENSOR CAMERA
  - Row 2: MESHCORE ANTENNA, UNKNOWN, NEUTRAL, ENEMY, FRIEND
- **Card 1 – LOGIN QR** (top-left)
    - Icon: QR code
    - Description: Scan a QR code and download an ATAK ZIP package.
    - Action:
      1. Scan the QR code.
      2. Validate the URL.
      3. Download and save the original ZIP.
      4. Extract the ZIP and identify every file.
      5. Import into ATAK.
      6. Check the server login.
      7. Record every file in the internal file index.
      8. Report results in the SYSTEM CONSOLE.
- **Card 2 – CALLSIGN**
  - Icon: person
  - Description: Change this device callsign.
  - Action:
    1. A dialog shows the current callsign in an edit field (pre-selected).
    2. Allowed: letters, digits, space, `.`, `_`, `-`; 1–40 characters; extra spaces are collapsed.
    3. SAVE writes ATAK's `locationCallsign` preference (the same mechanism as ATAK's own settings screen). ATAK then updates the self marker and the callsign sent to the server.
    4. The console logs "old -> new". CANCEL or an unchanged name changes nothing.
- **Card 3 – LEAVE TOC** (icon: door with arrow out) and **Card 4 – BACK TO TOC** (icon: arrow into door)
  - Action: only a console / card-history entry ("LEAVE TOC logged by <callsign>"), plus a short toast. Nothing is sent to other users.
- **Card 5 – SENSOR CAMERA** (icon: ATAK Point Dropper `sensor`)
  - Places an ATAK camera sensor point (CoT `b-m-p-s-p-loc`) at the own position; callsign "Sensor Camera N". Its field of view is edited with ATAK's normal sensor details.
- **Card 6 – MESHCORE ANTENNA** (icon: antenna tower, orange)
  - Places a friendly ground equipment marker (CoT `a-f-G-E-S`) at the own position; callsign "MeshCore N".
- **Cards 7–10 – affiliation markers** at the own position, ATAK default callsigns:
  - UNKNOWN (ATAK icon `unknown`, yellow): CoT `a-u-G`
  - NEUTRAL (ATAK icon `neutral`, green): CoT `a-n-G`
  - ENEMY (ATAK icon `hostile`, red): CoT `a-h-G` (hostile affiliation; the card is called ENEMY)
  - FRIEND (ATAK icon `friendly`, blue): CoT `a-f-G`
- **Marker placement rules (cards 5–10):**
  - Position = the self marker (GPS). Without a valid position: toast "No own position yet (no GPS fix)", card FAILED, nothing placed.
  - Created through ATAK's `PlacePointTool.MarkerCreator`, so the markers are normal ATAK markers (shared like any other marker, editable, deletable).
  - After placing, the map goes to the new marker and opens its property window:
    - ATAK's own "go to" with select (`MapTouchController.goTo(marker, true)`): pans/zooms to the marker, shows ATAK's focus highlight, opens the marker's radial menu and its **details / property window** (ATAK's standard marker editor: callsign, type, colour, remarks, etc.).
    - The property window is ATAK's own drop-down; it replaces the LSS panel while open, and LSS is reopened from the toolbar.
    - Fallback if "go to" is not possible: `ATAKUtilities.scaleToFit` on the marker (no window).
    - Toast: "<callsign> placed – opening its properties".
    - The console logs the callsign and coordinates, then "Map moved to <callsign>, property window opened".

## 5. Individual card status

- **FR-3.1** Statuses:
  - IDLE
  - RUNNING
  - SUCCESS
  - FAILED
  - DISABLED
- **FR-3.2** The status (border colour) updates immediately when an action starts or ends. The latest result is shown in the card history and in the console.
- **FR-3.3** The status persists across panel close and ATAK restart. A RUNNING status found at startup becomes FAILED ("interrupted by restart").
- **FR-3.4** A long press on a card opens its history.
- **FR-3.5** Every status change is written to the SYSTEM CONSOLE.

## 6. LOGIN QR – camera, download, import

### FR-4 QR scanner

- Ask for camera permission through the ATAK activity if it isn't granted. If it's denied, show the reason plus **ENTER URL**.
- The scanner is **full screen**: the panel grows to the whole screen, the header and console are hidden, and only the camera preview and two large buttons (**CANCEL**, **ENTER URL**, 72 dp high) are shown.
- The scanner always runs in **portrait**: the screen is locked to portrait while it is open. ATAK's previous orientation setting is restored when the scanner closes (Cancel, Back, result, panel close or plugin unload).
- The preview keeps its aspect ratio (center crop) and follows the screen rotation.
- The camera is closed on Cancel, Back, panel close or after a result.
- The QR content must be one `https://` URL. Invalid content is reported, and **SCAN AGAIN** is offered.
- Confirm "Download from <host>?" before downloading.

### FR-5 Download and ZIP storage

- Background thread, with progress and **CANCEL**.
- Timeouts: 15 s connect, 30 s read. At most 5 redirects, HTTPS only. Maximum size 200 MB.
- Downloads go to a `.part` file, renamed when complete. Nothing is left behind on failure.
- The original ZIP is saved in `atak/tools/lss/downloads/` with a sanitised, unique name; it is never overwritten.
- A SHA-256 hash is recorded. If the same package was already downloaded, ask **IMPORT AGAIN / CANCEL**.
- ZIP integrity check: the file must open as a ZIP, otherwise the package is INVALID.

### FR-6 ZIP extraction

- Extract to `atak/tools/lss/imported/<zip-name>/`, keeping the folder structure.
- Path traversal (`..`, absolute paths) is rejected.
- Limits: 2,000 entries and 1 GB extracted.
- Nothing is executed (`.apk`, scripts stay plain files).
- Unsupported files are kept.
- Progress and results go to the console.

### FR-7 ATAK import

- **Data package** (`MANIFEST/manifest.xml`):
  - Repair the paths if needed (§0).
  - Import the whole ZIP through ATAK.
  - Files listed in the manifest are marked IMPORTED. Files not listed are marked UNSUPPORTED ("not in manifest").
- **Plain ZIP:** each file whose type ATAK can import is handed to ATAK's import and marked IMPORTED. Others are marked UNSUPPORTED.
- Type detection uses content (magic bytes: ZIP, PDF, PNG, JPEG, TIFF, JP2, SQLite, XML root `<event>` / `<kml>` / `<preferences>` / `<customMapSource>`), falling back to the extension.
- ATAK-importable types (from ATAK's import sorters):
  - Packages: `zip`, `dpk`
  - Overlays: `kml`, `kmz`, `gpx`, `cot`, `drw`, `lpt`, `gml`, `geojson`, `shp`
  - Configuration and certificates: `pref`, `p12`
  - Maps, imagery and elevation: `xml` (CoT / map source), `sqlite`, `gpkg`, `mbtiles`, `jpg`, `jpeg`, `tif`, `tiff`, `jp2`, `ntf`, `dt1`, `dt2`, `dt3`
- **Server login check:**
  - Read the `connectString` from the package's `.pref` without reading passwords.
  - Watch ATAK's servers for up to 60 s.
  - Report the result as one of: CONNECTED, ADDED (not connected yet), or NOT FOUND.

## 7. DOWNLOADED FILES manager (removed from the panel)

- **Status:** not shown in the UI (user decision). The code (`ui/FileListView.java`) and the file index stay, so it can be re-enabled by adding the card back in `LssDropDownReceiver.buildGrid()`. The rules below apply when it is shown again.

- **FR-8** (when re-enabled) A card of the same size as the other cards:
  - Name: DOWNLOADED FILES
  - Icon: folder
  - Description: View and manage all files downloaded through LOGIN QR.
  - It opens a list grouped by parent ZIP, newest first.
  - Per file: filename, extension, detected type, size, parent ZIP, storage location, import status, actions.
- **FR-9** File statuses:
  - IMPORTED
  - PENDING
  - UNSUPPORTED
  - FAILED
  - EXTRACTED
  - INVALID
- **FR-10** Actions:
  - **OPEN**: an external app through ATAK's FileProvider. "No app" is shown when there is none.
  - **IMPORT**: through ATAK.
  - **SHOW LOCATION**: full path, with copy.
  - **DELETE**: asks for confirmation, then removes the staged file.
  - Package-level **DELETE**: removes the ZIP and its folder.
- **FR-11** Every extension is listed. Unknown ones show UNSUPPORTED. Recognised does not mean importable.
- **FR-12** Persistence:
  - Multiple packages, grouped by parent ZIP; records survive restarts.
  - Missing files are shown as "missing", not as a crash.
  - Unsupported files are never deleted automatically.

## 8. Global SYSTEM CONSOLE

- **FR-13** Below the grid, with its own scroll area.
  - Height split of the panel below the header: cards area about 58%, console about 42% (`lss_main.xml` weights 1.4 : 1). The cards area scrolls if the cards do not fit.
  - Logs from: LSS start, the ATAK/server connection, all cards, LOGIN QR (scan, download, extract, detect, import, login check), and file management.
- **FR-14** Format: `[HH:mm:ss] [LEVEL] [CARD] MESSAGE`
- **FR-14.1** Font: the same font and size as the card names (e.g. CALLSIGN): default sans-serif, 12 sp; not monospace.
- **FR-15** Levels, each with its own colour:
  - INFO: grey/white
  - SUCCESS: green
  - WARNING: amber
  - ERROR: red
- **FR-16** Controls:
  - Live updates.
  - A single **COPY** icon (copies all lines to the clipboard). No filters, no CLEAR.
  - Auto-scroll to the newest entry, but only when the user is already at the bottom; it doesn't jump while the user reads older logs.
- **FR-17** One central `LssLogger`:
  - Used by every card.
  - Also writes to logcat with tag `LSS`.
  - Stack traces go to logcat and to the error entry (first line).
  - Stored in `atak/tools/lss/lss-log.jsonl`: keeps the last 2,000 entries and trims the file when it is over 1 MB.
  - Logs survive panel close. They are **deleted when the plugin is unloaded** (memory and file).
  - Logging never throws.
  - Never logs passwords, tokens, private keys or the full QR content.

## 9. Card history

- **FR-18** Each card keeps its last 50 operations, each with:
  - Operation name.
  - Start time.
  - End time.
  - Result.
  - Error details.
- History is shown on a long press on the card. The console contains the same events.

## 10. QR processing summary

- **FR-19** There is **no result screen**. After a successful or failed login the panel returns to the cards, and the whole result is written to the **console**:
  - The QR result (host only).
  - The ZIP filename.
  - Download and extraction status.
  - Package type and repairs made.
  - Totals: extracted, imported, pending, unsupported, failed.
  - Server login check result.
- The LOGIN QR card status and history are updated; a short toast shows success or failure.

## 11. Technical requirements

- ATAK-CIV 5.6.0; Java 17; `atak-gradle-takdev` 3.+; target `assembleCivRelease`.
- `PluginLayoutInflater`; ATAK-supported APIs only (present in 5.5.1 and 5.6.0).
- Background threads for network, ZIP, parsing and import preparation; the ATAK main thread never blocks.
- Only one extra dependency: `com.google.zxing:core`.

## 12. Project structure

- `plugin/LssPlugin.java`, `plugin/LssTool.java`, `LssMapComponent.java`, `LssDropDownReceiver.java`
- `LssButtons.java`: central card configuration
- `log/LssLogger.java`, `ui/LssConsole.java`, `log/LssCardHistory.java`
- `qr/QrScanner.java`
- `download/ZipDownloader.java`
- `zip/ZipExtractor.java`, `zip/FileTypeDetector.java`, `zip/DataPackageInspector.java` (manifest, repair, connection info)
- `importer/AtakFileImporter.java`, `importer/ServerLoginChecker.java`
- `files/DownloadedFileManager.java`, `files/DownloadedFile.java`, `files/DownloadedPackage.java`, `files/LssPaths.java`
- `LoginQrProcessor.java`: LOGIN QR pipeline orchestration
- `ui/FileListView.java`, `ui/HistoryView.java`

## 13. Build and distribution

- Official template; `atak-gradle-takdev` 3.+; `ATAK_VERSION = 5.6.0` in the submitted project.
- `local.properties` may set `atak.version.override=5.5.1` for dev builds. That file is never committed or submitted.
- `assembleCivRelease` exists; discovery manifest entry; `-repackageclasses atakplugin.LSS`; template packaging options kept.
- Submitted through the TAK.gov Third Party Pipeline as a zip with the single root folder `LSS/`, from a git repository.

## 14. Platform facts

- Play / tak.gov ATAK loads only plugins signed by TAK.gov ("Trusted" or "Untrusted Plugin Release"). Others show **Incompatible**.
- A plugin loads only in the exact ATAK version it was built for.
- Android 7.0+ (minSdk 21), target SDK 34. Test device: Galaxy S25 Ultra, Android 15.

## 15. Acceptance criteria

1. LSS loads in ATAK-CIV 5.6.0 (pipeline-signed) and in dev ATAK 5.5.1.
2. The LSS toolbar button opens and closes the panel; Back works.
3. 10 action cards, 5 per row, all the same size and structure (picture icon + name; marker cards show ATAK's Point Dropper icons); the border colour shows the status; the toolbar shows the LSS emblem.
4. LOGIN QR is top-left; the order matches §4.
4a. LEAVE TOC / BACK TO TOC only add console entries.
4b. Cards 5–10 place the right marker type at the own position, move the map to it and highlight it; without GPS they fail cleanly.
5. LOGIN QR opens a full-screen, portrait-only camera scanner; the QR is decoded; ENTER URL works; ATAK's orientation is restored afterwards.
6. The ZIP downloads with progress and is stored in `atak/tools/lss/downloads/`.
7. The ZIP extracts to `atak/tools/lss/imported/<name>/`; unsafe ZIPs are rejected.
8. The t22.sauliai.lt package is repaired and imported, and the server appears in ATAK.
9. All extracted files are recorded in the file index with correct statuses; unsupported files stay on disk.
10. OPEN / IMPORT / SHOW LOCATION / DELETE work; DELETE asks first.
11. Multiple packages; records persist after reopening LSS and after an ATAK restart.
12. The SYSTEM CONSOLE shows live logs from every card; COPY works; the log is gone after the plugin is unloaded.
13. Card histories (long press) work; logs and statuses persist after the panel closes.
14. No crash or ANR during scanning, downloading, extraction or importing; the UI stays responsive.
15. `assembleCivRelease` succeeds locally (against 5.5.1) and in the TAK.gov pipeline (5.6.0).

## 16. Development and test workflow

- **Daily:**
  - Build with `atak.version.override=5.5.1`.
  - `adb push` the APK to Download, move it to Secure Folder and install it there.
  - Test in the dev ATAK (`com.atakmap.app.civ.dev`).
- adb can't install into Secure Folder; `adb logcat` still shows logs (`adb logcat -s LSS`).
- **Release:**
  - Commit, zip as `LSS/`, upload to the pipeline.
  - Install the `civ-release` APK in the normal profile with `adb install -r`.
- Don't take phone screenshots without asking the user.

## 17. Out of scope (v0.1)

- Sending LEAVE TOC / BACK TO TOC to other users or the server.
- Choosing a marker position other than the own position.
- Authenticated downloads (token / login / client certificate).
- Removing data from ATAK after import.
- Settings screen.
