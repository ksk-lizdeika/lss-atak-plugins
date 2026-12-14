package com.lizdeika.atak.lss;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Process;
import android.text.InputType;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.atak.plugins.impl.PluginLayoutInflater;
import com.atakmap.android.dropdown.DropDown.OnStateListener;
import com.atakmap.android.dropdown.DropDownReceiver;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.android.user.PlacePointTool;
import com.atakmap.android.util.ATAKUtilities;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.atakmap.android.preference.AtakPreferences;
import com.lizdeika.atak.lss.download.ZipDownloader;
import com.lizdeika.atak.lss.files.DownloadedFileManager;
import com.lizdeika.atak.lss.log.LssCardHistory;
import com.lizdeika.atak.lss.log.LssLogger;
import com.lizdeika.atak.lss.qr.QrScanner;
import com.lizdeika.atak.lss.ui.FileListView;
import com.lizdeika.atak.lss.ui.HistoryView;
import com.lizdeika.atak.lss.ui.LssConsole;
import com.lizdeika.atak.lss.ui.Ui;

import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/**
 * The LSS panel: 12-card grid + DOWNLOADED FILES card on top, SYSTEM CONSOLE
 * below. Sub-screens (scanner, URL entry, progress, summary, files, history)
 * replace the grid; Back returns to the grid.
 */
public class LssDropDownReceiver extends DropDownReceiver
        implements OnStateListener, LssCardHistory.Listener, LoginQrProcessor.Listener {

    public static final String SHOW_PLUGIN = "com.lizdeika.atak.lss.SHOW_PLUGIN";
    private static final int CAMERA_REQUEST = 0x155;

    // normal panel size (landscape w/h, portrait w/h)
    private static final double NORMAL_LAND_W = HALF_WIDTH;
    private static final double NORMAL_LAND_H = FULL_HEIGHT;
    private static final double NORMAL_PORT_W = FULL_WIDTH;
    private static final double NORMAL_PORT_H = TWO_THIRDS_HEIGHT;

    private enum Screen {
        GRID, SCANNER, URL, PROGRESS, SUMMARY, FILES, HISTORY
    }

    private final Context plugin;
    private final MapView mapView;
    private final DownloadedFileManager files;
    private final LssCardHistory cards;
    private final LoginQrProcessor processor;
    private final LssLogger log = LssLogger.get();

    private final View root;
    private final FrameLayout content;
    private final TextView title;
    private final Button back;
    private final LssConsole console;
    private final View grid;
    private final View header;
    private final View consoleBox;
    private final View consoleDivider;
    private boolean fullScreen;
    private final Map<String, View> cardViews = new HashMap<>();
    private final FileListView fileList;

    private Screen screen = Screen.GRID;
    private QrScanner scanner;
    private TextView progressText;
    private ProgressBar progressBar;

    public LssDropDownReceiver(MapView mapView, Context plugin, DownloadedFileManager files,
            LssCardHistory cards, LoginQrProcessor processor) {
        super(mapView);
        this.plugin = plugin;
        this.mapView = mapView;
        this.files = files;
        this.cards = cards;
        this.processor = processor;

        root = PluginLayoutInflater.inflate(plugin, R.layout.lss_main, null);
        content = root.findViewById(R.id.lss_content);
        title = root.findViewById(R.id.lss_title);
        back = root.findViewById(R.id.lss_back);
        back.setOnClickListener(v -> goBack());
        header = root.findViewById(R.id.lss_header);
        consoleBox = root.findViewById(R.id.lss_console);
        consoleDivider = root.findViewById(R.id.lss_console_divider);

        console = new LssConsole(plugin, mapView.getContext());
        ((FrameLayout) root.findViewById(R.id.lss_console)).addView(console.view());

        grid = buildGrid();
        fileList = new FileListView(plugin, mapView, files);

        cards.addListener(this);
        processor.setListener(this);
        showGrid();
    }

    // ---- DropDownReceiver -------------------------------------------------

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!SHOW_PLUGIN.equals(intent.getAction()))
            return;
        if (isVisible()) {
            closeDropDown();
            return;
        }
        showDropDown(root, NORMAL_LAND_W, NORMAL_LAND_H, NORMAL_PORT_W, NORMAL_PORT_H, false, this);
        if (processor.isRunning())
            showProgress();
    }

    @Override
    protected boolean onBackButtonPressed() {
        if (screen != Screen.GRID) {
            goBack();
            return true;
        }
        return false;
    }

    @Override
    public void disposeImpl() {
        stopScanner();
        restoreOrientation();
        cards.removeListener(this);
        processor.setListener(null);
        console.dispose();
    }

    @Override
    public void onDropDownSelectionRemoved() {
    }

    @Override
    public void onDropDownClose() {
        stopScanner();
        if (fullScreen) {
            // panel is closed: restore views only, the next showDropDown sets the size
            fullScreen = false;
            restoreOrientation();
            header.setVisibility(View.VISIBLE);
            consoleBox.setVisibility(View.VISIBLE);
            consoleDivider.setVisibility(View.VISIBLE);
        }
        if (screen == Screen.SCANNER || screen == Screen.URL)
            showGrid();
    }

    @Override
    public void onDropDownSizeChanged(double width, double height) {
        // ATAK may re-apply the normal portrait size after the scanner rotates the screen
        if (fullScreen && (width < 0.99 || height < 0.99))
            mapView.post(() -> {
                if (fullScreen)
                    resize(FULL_WIDTH, FULL_HEIGHT);
            });
    }

    @Override
    public void onDropDownVisible(boolean visible) {
        if (!visible)
            stopScanner();
    }

    // ---- grid -------------------------------------------------------------

    private View buildGrid() {
        ScrollView sv = new ScrollView(plugin);
        LinearLayout col = Ui.column(plugin);
        int pad = plugin.getResources().getDimensionPixelSize(R.dimen.lss_panel_padding);
        col.setPadding(pad, pad, pad, pad);
        sv.addView(col);
        // action cards, then DOWNLOADED FILES, 3 per row; empty cells keep the width
        // DOWNLOADED FILES card removed from the panel (user decision)
        java.util.List<LssButtons.Card> cells = new java.util.ArrayList<>(LssButtons.CARDS);
        int n = LssButtons.COLUMNS;
        for (int start = 0; start < cells.size(); start += n) {
            LinearLayout row = Ui.row(plugin);
            // cards are CARD_SCALE of a column, centred, COLUMNS per row
            row.setWeightSum(n / CARD_SCALE);
            row.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            for (int c = 0; c < n; c++) {
                int i = start + c;
                if (i < cells.size()) {
                    row.addView(card(cells.get(i)), cardParams());
                } else {
                    View spacer = new View(plugin);
                    spacer.setVisibility(View.INVISIBLE);
                    row.addView(spacer, cardParams());
                }
            }
            col.addView(row, Ui.matchWrap());
        }
        return sv;
    }

    /**
     * Every grid cell gets exactly the same size: one third of the row width
     * (weight 1, width 0) and the fixed card height, with the same gap.
     * (Layout params from lss_card.xml are lost when inflating without a parent.)
     */
    /** Card width as a share of a third of the row (0.95 with 5 columns). */
    private static final float CARD_SCALE = 0.95f;

    private LinearLayout.LayoutParams cardParams() {
        int h = plugin.getResources().getDimensionPixelSize(R.dimen.lss_card_height);
        int gap = plugin.getResources().getDimensionPixelSize(R.dimen.lss_card_gap);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h, 1f);
        lp.setMargins(gap, gap, gap, gap);
        return lp;
    }

    /**
     * Loads a drawable from ATAK itself (e.g. the Point Dropper icons "hostile",
     * "sensor"). Looked up by name at runtime so it works across ATAK versions;
     * returns null if ATAK does not have it.
     */
    private android.graphics.drawable.Drawable atakDrawable(String name) {
        try {
            Context atak = mapView.getContext();
            android.content.res.Resources res = atak.getResources();
            int id = res.getIdentifier(name, "drawable", "com.atakmap.app");
            if (id == 0)
                id = res.getIdentifier(name, "drawable", atak.getPackageName());
            return id == 0 ? null : res.getDrawable(id);
        } catch (Exception e) {
            log.warn(LssButtons.SYSTEM, "ATAK icon '" + name + "' not available");
            return null;
        }
    }

    private View card(final LssButtons.Card card) {
        View v = PluginLayoutInflater.inflate(plugin, R.layout.lss_card, null);
        android.widget.ImageView icon = v.findViewById(R.id.lss_card_icon);
        android.graphics.drawable.Drawable atakIcon = card.atakIcon == null ? null
                : atakDrawable(card.atakIcon);
        if (atakIcon != null) {
            // same picture as ATAK's Point Dropper
            icon.setImageDrawable(atakIcon);
        } else {
            icon.setImageDrawable(plugin.getResources().getDrawable(card.iconRes));
            if (card.iconTint != LssButtons.NO_TINT)
                icon.setColorFilter(card.iconTint);
        }
        ((TextView) v.findViewById(R.id.lss_card_name)).setText(card.name);
        v.setContentDescription(card.name + ": " + card.description);
        cardViews.put(card.id, v);
        v.setOnClickListener(x -> onCard(card));
        // long press: execution history
        v.setOnLongClickListener(x -> {
            showHistory(card.id);
            return true;
        });
        v.setEnabled(card.enabled);
        v.setAlpha(card.enabled ? 1f : 0.45f);
        updateStatus(card.id);
        return v;
    }

    /** Border colour shows the status: green SUCCESS, red FAILED, blue RUNNING. */
    private void updateStatus(String id) {
        View v = cardViews.get(id);
        if (v == null)
            return;
        LssButtons.Card c = LssButtons.byId(id);
        LssCardHistory.Status st = c != null && !c.enabled ? LssCardHistory.Status.DISABLED
                : cards.status(id);
        v.setBackground(Ui.cardBackground(plugin, st));
    }

    @Override
    public void onCardChanged(String card) {
        updateStatus(card);
    }

    private void onCard(LssButtons.Card card) {
        try {
            if (!card.enabled) {
                Toast.makeText(mapView.getContext(), card.name + " is not available",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            switch (card.action) {
                case LOGIN_QR:
                    log.info(card.id, "Card pressed");
                    if (processor.isRunning())
                        showProgress();
                    else
                        showScanner();
                    break;
                case DOWNLOADED_FILES:
                    log.info(card.id, "Card pressed");
                    showFiles();
                    break;
                case CHANGE_CALLSIGN:
                    log.info(card.id, "Card pressed");
                    changeCallsign(card);
                    break;
                case LOG_ONLY: {
                    LssCardHistory.Op op = cards.start(card.id, card.name);
                    cards.finish(op, true, card.name + " logged by "
                            + mapView.getDeviceCallsign());
                    Toast.makeText(mapView.getContext(), card.name + " logged",
                            Toast.LENGTH_SHORT).show();
                    break;
                }
                case PLACE_MARKER:
                    placeAtSelf(card);
                    break;
                default:
                    LssCardHistory.Op op = cards.start(card.id, "Pressed");
                    Toast.makeText(mapView.getContext(), card.name + " pressed",
                            Toast.LENGTH_SHORT).show();
                    cards.finish(op, true, "Placeholder – action to be defined");
            }
        } catch (Exception e) {
            log.error(card.id, "Card action failed", e);
        }
    }

    // ---- markers at own position -------------------------------------------

    /** Places card.markerType at the self marker position and pans the map to it. */
    private void placeAtSelf(final LssButtons.Card card) {
        LssCardHistory.Op op = cards.start(card.id, "Place " + card.name);
        try {
            Marker self = mapView.getSelfMarker();
            GeoPoint here = self == null ? null : self.getPoint();
            if (here == null || !here.isValid()
                    || (here.getLatitude() == 0d && here.getLongitude() == 0d)) {
                Toast.makeText(mapView.getContext(),
                        "No own position yet (no GPS fix) – marker not placed",
                        Toast.LENGTH_LONG).show();
                cards.finish(op, false, "No own position (no GPS fix)");
                return;
            }
            PlacePointTool.MarkerCreator mc = new PlacePointTool.MarkerCreator(
                    new GeoPoint(here.getLatitude(), here.getLongitude(), here.getAltitude()))
                    .setType(card.markerType)
                    .setHow("h-g-i-g-o")
                    .showCotDetails(false);
            if (card.markerPrefix != null)
                mc.setPrefix(card.markerPrefix);
            Marker m = mc.placePoint();
            if (m == null) {
                cards.finish(op, false, "ATAK did not create the marker");
                return;
            }
            String where = String.format(java.util.Locale.US, "%.5f, %.5f",
                    here.getLatitude(), here.getLongitude());
            cards.finish(op, true, m.getTitle() + " at " + where);
            Toast.makeText(mapView.getContext(),
                    m.getTitle() + " placed – opening its properties",
                    Toast.LENGTH_SHORT).show();
            // ATAK's own "go to" with select=true: pans the map to the new marker,
            // highlights it, opens its radial menu and its details (property) window.
            if (!com.atakmap.android.maps.MapTouchController.goTo(m, true))
                ATAKUtilities.scaleToFit(mapView, m, false, mapView.getWidth(), mapView.getHeight());
            log.info(card.id, "Map moved to " + m.getTitle() + ", property window opened");
        } catch (Exception e) {
            log.error(card.id, "Marker could not be placed", e);
            cards.finish(op, false, "Failed: " + e.getMessage());
        }
    }

    // ---- CALLSIGN ---------------------------------------------------------

    private static final String CALLSIGN_PREF = "locationCallsign";
    private static final int CALLSIGN_MAX = 40;

    /** Same mechanism as ATAK's own settings screen: the "locationCallsign" preference. */
    private void changeCallsign(final LssButtons.Card card) {
        final Context atak = mapView.getContext();
        final AtakPreferences prefs = AtakPreferences.getInstance(atak);
        final String current = prefs.get(CALLSIGN_PREF, mapView.getDeviceCallsign());

        LinearLayout col = Ui.column(atak);
        int pad = Ui.dp(plugin, 16);
        col.setPadding(pad, Ui.dp(plugin, 8), pad, 0);
        final EditText et = new EditText(atak);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        et.setText(current);
        et.setSelectAllOnFocus(true);
        et.setFilters(new android.text.InputFilter[] {
                new android.text.InputFilter.LengthFilter(CALLSIGN_MAX)
        });
        col.addView(et, Ui.matchWrap());

        final AlertDialog d = new AlertDialog.Builder(atak)
                .setTitle("Change callsign")
                .setMessage("Current: " + current)
                .setView(col)
                .setPositiveButton("SAVE", null)
                .setNegativeButton("CANCEL",
                        (x, w) -> log.info(card.id, "Callsign change cancelled"))
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String cs = et.getText().toString().trim().replaceAll("\\s+", " ");
            if (cs.isEmpty() || !cs.matches("[\\p{L}\\p{N} ._\\-]+")) {
                et.setError("Use letters, digits, space, . _ - (1-" + CALLSIGN_MAX + ")");
                return;
            }
            d.dismiss();
            if (cs.equals(current)) {
                log.info(card.id, "Callsign unchanged: " + cs);
                return;
            }
            LssCardHistory.Op op = cards.start(card.id, "Change callsign");
            try {
                prefs.set(CALLSIGN_PREF, cs);
                cards.finish(op, true, current + " -> " + cs);
                Toast.makeText(atak, "Callsign: " + cs, Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                log.error(card.id, "Callsign change failed", e);
                cards.finish(op, false, "Failed: " + e.getMessage());
            }
        }));
        d.show();
    }

    // ---- screens ----------------------------------------------------------

    /** Scanner: panel fills the screen, header and console hidden. */
    /** Orientation ATAK had before the scanner locked it; null = not locked. */
    private Integer savedOrientation;

    /** QR scanner always runs in portrait. */
    private void lockPortrait() {
        Context c = mapView.getContext();
        if (!(c instanceof Activity) || savedOrientation != null)
            return;
        Activity a = (Activity) c;
        savedOrientation = a.getRequestedOrientation();
        a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        log.info(LoginQrProcessor.CARD, "Screen locked to portrait for scanning");
    }

    /** Gives ATAK back its own orientation setting. */
    private void restoreOrientation() {
        Context c = mapView.getContext();
        if (!(c instanceof Activity) || savedOrientation == null)
            return;
        ((Activity) c).setRequestedOrientation(savedOrientation);
        savedOrientation = null;
    }

    private void setFullScreen(boolean on) {
        if (fullScreen == on)
            return;
        fullScreen = on;
        if (on)
            lockPortrait();
        else
            restoreOrientation();
        int vis = on ? View.GONE : View.VISIBLE;
        header.setVisibility(vis);
        consoleBox.setVisibility(vis);
        consoleDivider.setVisibility(vis);
        try {
            if (on)
                resize(FULL_WIDTH, FULL_HEIGHT);
            else if (isPortrait())
                resize(NORMAL_PORT_W, NORMAL_PORT_H);
            else
                resize(NORMAL_LAND_W, NORMAL_LAND_H);
        } catch (Exception e) {
            log.warn(LssButtons.SYSTEM, "Panel resize failed: " + e.getMessage());
        }
    }

    private void setScreen(Screen s, String heading, View v) {
        if (screen == Screen.SCANNER && s != Screen.SCANNER)
            stopScanner();
        setFullScreen(s == Screen.SCANNER);
        screen = s;
        title.setText(heading);
        back.setVisibility(s == Screen.GRID ? View.GONE : View.VISIBLE);
        content.removeAllViews();
        ViewGroup parent = (ViewGroup) v.getParent();
        if (parent != null)
            parent.removeView(v);
        content.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void goBack() {
        if (screen == Screen.PROGRESS && processor.isRunning()) {
            showGrid(); // keeps running in the background
            return;
        }
        showGrid();
    }

    private void showGrid() {
        setScreen(Screen.GRID, plugin.getString(R.string.app_name), grid);
        for (String id : cardViews.keySet())
            updateStatus(id);
    }

    private void showFiles() {
        fileList.refresh();
        setScreen(Screen.FILES, "DOWNLOADED FILES", fileList.view());
    }

    private void showHistory(String card) {
        log.info(card, "History opened");
        setScreen(Screen.HISTORY, "HISTORY – " + card, HistoryView.build(plugin, cards, card));
    }

    // ---- LOGIN QR: scanner ------------------------------------------------

    private boolean hasCameraPermission() {
        Context c = mapView.getContext();
        return c.checkPermission(Manifest.permission.CAMERA, Process.myPid(),
                Process.myUid()) == PackageManager.PERMISSION_GRANTED;
    }

    private void showScanner() {
        String card = LoginQrProcessor.CARD;
        LinearLayout col = Ui.column(plugin);
        col.setBackgroundColor(0xFF000000);

        FrameLayout camBox = new FrameLayout(plugin);
        TextView hint = Ui.text(plugin, "Point the camera at the QR code", Ui.TEXT, true);
        hint.setGravity(Gravity.CENTER);
        hint.setBackgroundColor(0x88000000);

        LinearLayout buttons = Ui.row(plugin);
        Button cancel = Ui.button(plugin, "CANCEL");
        Button enter = Ui.button(plugin, "ENTER URL");
        for (Button b : new Button[] {cancel, enter}) {
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
            b.setMinHeight(Ui.dp(plugin, 72));
            b.setMinimumHeight(Ui.dp(plugin, 72));
        }
        buttons.addView(cancel, Ui.weight(1));
        buttons.addView(enter, Ui.weight(1));
        cancel.setOnClickListener(v -> {
            log.info(card, "Scan cancelled");
            showGrid();
        });
        enter.setOnClickListener(v -> showUrlEntry());

        col.addView(camBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        col.addView(buttons, Ui.matchWrap());
        setScreen(Screen.SCANNER, "LOGIN QR – SCAN", col);

        if (!hasCameraPermission()) {
            log.warn(card, "Camera permission not granted to ATAK – requesting");
            TextView msg = Ui.text(plugin,
                    "Camera permission is needed.\nAllow it, then tap LOGIN QR again,\nor use ENTER URL.",
                    Ui.AMBER, true);
            msg.setGravity(Gravity.CENTER);
            camBox.addView(msg, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            requestCamera();
            return;
        }

        TextureView tv = new TextureView(mapView.getContext());
        camBox.addView(tv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        camBox.addView(hint, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM));

        stopScanner();
        scanner = new QrScanner(mapView.getContext(), tv, new QrScanner.Callback() {
            @Override
            public void onQr(String text) {
                stopScanner();
                log.success(card, "QR code detected");
                onUrlText(text);
            }

            @Override
            public void onError(String message, Throwable t) {
                log.error(card, message, t);
                hint.setText(message + "\nUse ENTER URL instead.");
                hint.setTextColor(Ui.RED);
            }

            @Override
            public void onCameraOpened() {
                log.info(card, "Camera opened");
            }
        });
        scanner.start();
    }

    private void requestCamera() {
        Context c = mapView.getContext();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && c instanceof Activity) {
            ((Activity) c).requestPermissions(new String[] {
                    Manifest.permission.CAMERA
            }, CAMERA_REQUEST);
        }
    }

    private void stopScanner() {
        if (scanner != null) {
            scanner.stop();
            scanner = null;
        }
    }

    private void showUrlEntry() {
        LinearLayout col = Ui.column(plugin);
        col.setPadding(Ui.dp(plugin, 8), Ui.dp(plugin, 8), Ui.dp(plugin, 8), Ui.dp(plugin, 8));
        col.addView(Ui.text(plugin, "Paste or type the package URL (https://…)", Ui.TEXT, false));
        final EditText et = new EditText(mapView.getContext());
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setHint("https://");
        et.setTextColor(Ui.TEXT);
        et.setHintTextColor(Ui.DIM);
        et.setSingleLine(false);
        et.setMinHeight(Ui.dp(plugin, 48));
        col.addView(et, Ui.matchWrap());
        LinearLayout r = Ui.row(plugin);
        Button cancel = Ui.button(plugin, "CANCEL");
        Button ok = Ui.button(plugin, "DOWNLOAD");
        r.addView(cancel, Ui.weight(1));
        r.addView(ok, Ui.weight(1));
        col.addView(r, Ui.matchWrap());
        cancel.setOnClickListener(v -> showGrid());
        ok.setOnClickListener(v -> {
            log.info(LoginQrProcessor.CARD, "URL entered manually");
            onUrlText(et.getText().toString());
        });
        setScreen(Screen.URL, "LOGIN QR – ENTER URL", col);
    }

    /** Validates the QR / typed text and asks before downloading. */
    private void onUrlText(String text) {
        final String card = LoginQrProcessor.CARD;
        final URL url;
        try {
            url = ZipDownloader.validate(text);
        } catch (ZipDownloader.DownloadException e) {
            log.error(card, "Invalid QR / URL: " + e.getMessage(), null);
            new AlertDialog.Builder(mapView.getContext())
                    .setTitle("Invalid QR code")
                    .setMessage(e.getMessage())
                    .setPositiveButton("SCAN AGAIN", (d, w) -> showScanner())
                    .setNeutralButton("ENTER URL", (d, w) -> showUrlEntry())
                    .setNegativeButton("CANCEL", (d, w) -> showGrid())
                    .show();
            return;
        }
        log.info(card, "URL valid, host " + url.getHost());
        new AlertDialog.Builder(mapView.getContext())
                .setTitle("LOGIN QR")
                .setMessage("Download package from\n\n" + url.getHost() + "\n\n?")
                .setPositiveButton("DOWNLOAD", (d, w) -> {
                    processor.start(url);
                    showProgress();
                })
                .setNegativeButton("CANCEL", (d, w) -> {
                    log.info(card, "Download declined by user");
                    showGrid();
                })
                .setCancelable(false)
                .show();
    }

    // ---- LOGIN QR: progress & summary ------------------------------------

    private void showProgress() {
        LinearLayout col = Ui.column(plugin);
        col.setPadding(Ui.dp(plugin, 12), Ui.dp(plugin, 16), Ui.dp(plugin, 12), Ui.dp(plugin, 8));
        progressText = Ui.text(plugin, processor.lastStage(), Ui.TEXT, true);
        progressBar = new ProgressBar(mapView.getContext(), null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        applyProgress(processor.lastPercent());
        Button cancel = Ui.button(plugin, "CANCEL");
        cancel.setOnClickListener(v -> processor.cancel());
        Button hide = Ui.button(plugin, "HIDE (keep running)");
        hide.setOnClickListener(v -> showGrid());
        col.addView(progressText, Ui.matchWrap());
        col.addView(progressBar, Ui.matchWrap());
        col.addView(cancel, Ui.matchWrap());
        col.addView(hide, Ui.matchWrap());
        setScreen(Screen.PROGRESS, "LOGIN QR – WORKING", col);
    }

    private void applyProgress(int percent) {
        if (progressBar == null)
            return;
        progressBar.setIndeterminate(percent < 0);
        if (percent >= 0)
            progressBar.setProgress(percent);
    }

    @Override
    public void onStage(String text, int percent) {
        if (screen != Screen.PROGRESS)
            return;
        if (progressText != null)
            progressText.setText(text);
        applyProgress(percent);
    }

    @Override
    public void ask(String question, LoginQrProcessor.Answer answer) {
        new AlertDialog.Builder(mapView.getContext())
                .setTitle("LOGIN QR")
                .setMessage(question)
                .setPositiveButton("IMPORT AGAIN", (d, w) -> answer.set(true))
                .setNegativeButton("CANCEL", (d, w) -> answer.set(false))
                .setCancelable(false)
                .show();
    }

    @Override
    public void onFinished(LoginQrProcessor.Summary s) {
        Toast.makeText(mapView.getContext(),
                s.ok ? "LOGIN QR done: " + s.imported + " imported"
                        : "LOGIN QR failed: " + s.error,
                Toast.LENGTH_LONG).show();
        logSummary(s);
        // No result screen: the result goes to the console, the panel returns to the cards.
        if (isVisible() && screen == Screen.PROGRESS)
            showGrid();
    }

    /** Writes the whole LOGIN QR result to the console. */
    private void logSummary(LoginQrProcessor.Summary s) {
        String c = LoginQrProcessor.CARD;
        log.info(c, "----- LOGIN QR result: " + (s.ok ? "SUCCESS" : "FAILED") + " -----");
        log.info(c, "QR result: " + (s.host.isEmpty() ? "–" : s.host));
        log.info(c, "ZIP: " + (s.zipName.isEmpty() ? "–" : s.zipName));
        log.info(c, "Download: " + s.download);
        log.info(c, "Extraction: " + s.extraction);
        if (!s.packageType.isEmpty())
            log.info(c, "Package: " + s.packageType);
        if (!s.repair.isEmpty())
            log.info(c, "Repair: " + s.repair);
        log.info(c, "Files: extracted " + s.extracted + ", imported " + s.imported
                + ", pending " + s.pending + ", unsupported " + s.unsupported
                + ", failed " + s.failed + (s.invalid > 0 ? ", invalid " + s.invalid : ""));
        if (!s.login.isEmpty())
            log.log(s.ok ? LssLogger.Level.SUCCESS : LssLogger.Level.WARNING, c, "Server: " + s.login, null);
        if (!s.error.isEmpty())
            log.error(c, "Error: " + s.error, null);
        if (s.ok)
            log.success(c, "LOGIN QR finished: " + s.imported + " imported");
    }
}
