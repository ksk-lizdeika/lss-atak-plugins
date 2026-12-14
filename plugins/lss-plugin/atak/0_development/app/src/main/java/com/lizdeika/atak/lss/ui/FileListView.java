package com.lizdeika.atak.lss.ui;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.atakmap.android.maps.MapView;
import com.atakmap.android.util.FileProviderHelper;
import com.lizdeika.atak.lss.LssButtons;
import com.lizdeika.atak.lss.files.DownloadedFile;
import com.lizdeika.atak.lss.files.DownloadedFileManager;
import com.lizdeika.atak.lss.files.DownloadedPackage;
import com.lizdeika.atak.lss.importer.AtakFileImporter;
import com.lizdeika.atak.lss.log.LssLogger;
import com.lizdeika.atak.lss.zip.FileTypeDetector;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** DOWNLOADED FILES manager (FR-8..12): files grouped by parent ZIP. */
public class FileListView {

    private static final String CARD = LssButtons.FILES;

    private final Context plugin;
    private final MapView mapView;
    private final DownloadedFileManager files;
    private final LssLogger log = LssLogger.get();
    private final ScrollView scroll;
    private final LinearLayout list;

    public FileListView(Context pluginContext, MapView mapView, DownloadedFileManager files) {
        this.plugin = pluginContext;
        this.mapView = mapView;
        this.files = files;
        scroll = new ScrollView(plugin);
        list = Ui.column(plugin);
        list.setPadding(Ui.dp(plugin, 8), 0, Ui.dp(plugin, 8), Ui.dp(plugin, 8));
        scroll.addView(list);
    }

    public View view() {
        return scroll;
    }

    public void refresh() {
        list.removeAllViews();
        List<DownloadedPackage> pkgs = files.packages();
        if (pkgs.isEmpty()) {
            TextView t = Ui.text(plugin, "No packages yet – use LOGIN QR.", Ui.DIM, false);
            t.setPadding(0, Ui.dp(plugin, 16), 0, 0);
            list.addView(t);
            return;
        }
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        for (DownloadedPackage p : pkgs) {
            list.addView(Ui.title(plugin, p.zipName));
            TextView info = Ui.text(plugin,
                    p.packageType + " · " + p.files.size() + " files · from " + p.sourceHost
                            + "\n" + df.format(new Date(p.downloadedAt))
                            + " · imported " + p.count(DownloadedFile.Status.IMPORTED)
                            + ", unsupported " + p.count(DownloadedFile.Status.UNSUPPORTED)
                            + ", failed " + p.count(DownloadedFile.Status.FAILED)
                            + (p.note.isEmpty() ? "" : "\n" + p.note)
                            + (p.zipFile != null && !p.zipFile.exists() ? "\nOriginal ZIP is missing" : ""),
                    Ui.DIM, false);
            list.addView(info);
            LinearLayout pr = Ui.row(plugin);
            Button loc = Ui.button(plugin, "ZIP LOCATION");
            Button del = Ui.button(plugin, "DELETE PACKAGE");
            loc.setOnClickListener(v -> showLocation(p.zipFile));
            del.setOnClickListener(v -> confirm("Delete package",
                    "Delete " + p.zipName + " and its " + p.files.size()
                            + " extracted files from tools/lss?\n\nData already imported into ATAK stays"
                            + " (remove it with Overlay Manager / Data Package tool).",
                    () -> {
                        files.deletePackage(p);
                        refresh();
                    }));
            pr.addView(loc, Ui.weight(1));
            pr.addView(del, Ui.weight(1));
            list.addView(pr, Ui.matchWrap());

            for (DownloadedFile f : p.files)
                list.addView(fileRow(p, f), Ui.matchWrap());
        }
    }

    private View fileRow(final DownloadedPackage p, final DownloadedFile f) {
        LinearLayout box = Ui.column(plugin);
        box.setBackgroundColor(Ui.PANEL);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(plugin, 6);
        box.setLayoutParams(lp);
        box.setPadding(Ui.dp(plugin, 8), Ui.dp(plugin, 6), Ui.dp(plugin, 8), Ui.dp(plugin, 6));

        File file = f.file(p);
        boolean missing = !file.exists();

        box.addView(Ui.text(plugin, f.name(), Ui.TEXT, true));
        TextView status = Ui.text(plugin, f.status.name() + (missing ? " · MISSING ON DISK" : ""),
                missing ? Ui.RED : Ui.color(f.status), true);
        box.addView(status);
        box.addView(Ui.text(plugin,
                "." + (f.extension.isEmpty() ? "(none)" : f.extension) + " · " + f.type
                        + " · " + Ui.size(f.size)
                        + "\nZIP: " + p.zipName
                        + "\nLocation: tools/lss/imported/" + p.extractDir.getName() + "/" + f.relPath
                        + (f.note.isEmpty() ? "" : "\n" + f.note),
                Ui.DIM, false));

        LinearLayout r = Ui.row(plugin);
        Button open = Ui.button(plugin, "OPEN");
        Button imp = Ui.button(plugin, "IMPORT");
        Button loc = Ui.button(plugin, "LOCATION");
        Button del = Ui.button(plugin, "DELETE");
        boolean importable = FileTypeDetector.isAtakImportable(f.extension);
        open.setEnabled(!missing);
        imp.setEnabled(!missing && importable && f.status != DownloadedFile.Status.INVALID);
        del.setEnabled(true);
        open.setOnClickListener(v -> open(f, file));
        imp.setOnClickListener(v -> {
            if (f.status == DownloadedFile.Status.IMPORTED) {
                confirm("Import again", f.name() + " was already imported. Import it again?",
                        () -> doImport(p, f, file));
            } else {
                doImport(p, f, file);
            }
        });
        loc.setOnClickListener(v -> showLocation(file));
        del.setOnClickListener(v -> confirm("Delete file",
                "Delete " + f.name() + " from tools/lss?\n\nIf it was imported, ATAK's copy stays.",
                () -> {
                    files.deleteFile(p, f);
                    refresh();
                }));
        r.addView(open, Ui.weight(1));
        r.addView(imp, Ui.weight(1));
        r.addView(loc, Ui.weight(1.2f));
        r.addView(del, Ui.weight(1));
        box.addView(r, Ui.matchWrap());
        return box;
    }

    private void doImport(DownloadedPackage p, DownloadedFile f, File file) {
        try {
            AtakFileImporter.importFile(mapView, file, true);
            f.status = DownloadedFile.Status.IMPORTED;
            f.note = "Handed to ATAK import";
            log.success(CARD, "Import started: " + f.name());
        } catch (Exception e) {
            f.status = DownloadedFile.Status.FAILED;
            f.note = "Import failed: " + e.getMessage();
            log.error(CARD, "Import failed: " + f.name(), e);
        }
        files.update();
        refresh();
    }

    private void open(DownloadedFile f, File file) {
        Context atak = mapView.getContext();
        try {
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension);
            if (mime == null)
                mime = "*/*";
            Intent i = new Intent(Intent.ACTION_VIEW);
            FileProviderHelper.setDataAndType(atak, i, file, mime);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            atak.startActivity(Intent.createChooser(i, "Open " + f.name()));
            log.info(CARD, "Open " + f.name());
        } catch (ActivityNotFoundException e) {
            Toast.makeText(atak, "No app to open this file", Toast.LENGTH_SHORT).show();
            log.warn(CARD, "No app to open " + f.name());
        } catch (Exception e) {
            Toast.makeText(atak, "Cannot open: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            log.error(CARD, "Cannot open " + f.name(), e);
        }
    }

    private void showLocation(final File file) {
        final Context atak = mapView.getContext();
        final String path = file == null ? "(unknown)" : file.getAbsolutePath();
        new AlertDialog.Builder(atak)
                .setTitle("Storage location")
                .setMessage(path)
                .setPositiveButton("COPY", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) atak.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("path", path));
                        Toast.makeText(atak, "Path copied", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("CLOSE", null)
                .show();
    }

    private void confirm(String title, String msg, Runnable yes) {
        new AlertDialog.Builder(mapView.getContext())
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("YES", (d, w) -> yes.run())
                .setNegativeButton("CANCEL", null)
                .show();
    }
}
