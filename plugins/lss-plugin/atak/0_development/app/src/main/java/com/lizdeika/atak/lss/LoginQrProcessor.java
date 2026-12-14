package com.lizdeika.atak.lss;

import com.atakmap.android.maps.MapView;
import com.lizdeika.atak.lss.download.ZipDownloader;
import com.lizdeika.atak.lss.files.DownloadedFile;
import com.lizdeika.atak.lss.files.DownloadedFileManager;
import com.lizdeika.atak.lss.files.DownloadedPackage;
import com.lizdeika.atak.lss.files.LssPaths;
import com.lizdeika.atak.lss.importer.AtakFileImporter;
import com.lizdeika.atak.lss.importer.ServerLoginChecker;
import com.lizdeika.atak.lss.log.LssCardHistory;
import com.lizdeika.atak.lss.log.LssLogger;
import com.lizdeika.atak.lss.zip.DataPackageInspector;
import com.lizdeika.atak.lss.zip.FileTypeDetector;
import com.lizdeika.atak.lss.zip.ZipExtractor;

import java.io.File;
import java.io.InterruptedIOException;
import java.net.URL;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * LOGIN QR pipeline on a background thread:
 * download -> integrity -> data package inspection/repair -> extraction ->
 * type detection -> ATAK import -> server login check -> summary.
 */
public class LoginQrProcessor {

    public static final String CARD = "LOGIN QR";
    private static final long LOGIN_TIMEOUT_MS = 60_000;

    public interface Listener {
        /** Main thread. percent -1 = indeterminate. */
        void onStage(String text, int percent);

        /** Main thread. Must call answer.set(...) exactly once. */
        void ask(String question, Answer answer);

        /** Main thread. */
        void onFinished(Summary summary);
    }

    public static final class Answer {
        private final CountDownLatch latch = new CountDownLatch(1);
        private volatile boolean yes;

        public void set(boolean yes) {
            this.yes = yes;
            latch.countDown();
        }

        boolean await() throws InterruptedException {
            latch.await();
            return yes;
        }
    }

    public static final class Summary {
        public boolean ok;
        public String host = "";
        public String zipName = "";
        public String download = "not started";
        public String extraction = "not started";
        public String packageType = "";
        public String repair = "";
        public int extracted;
        public int imported;
        public int pending;
        public int unsupported;
        public int failed;
        public int invalid;
        public String login = "";
        public String error = "";
    }

    private final MapView mapView;
    private final DownloadedFileManager files;
    private final LssCardHistory cards;
    private final LssLogger log = LssLogger.get();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancel = new AtomicBoolean();
    private volatile boolean running;
    private volatile Listener listener;
    private volatile Summary lastSummary;
    private volatile String lastStage = "";
    private volatile int lastPercent = -1;

    public LoginQrProcessor(MapView mapView, DownloadedFileManager files, LssCardHistory cards) {
        this.mapView = mapView;
        this.files = files;
        this.cards = cards;
    }

    public boolean isRunning() {
        return running;
    }

    public Summary lastSummary() {
        return lastSummary;
    }

    public String lastStage() {
        return lastStage;
    }

    public int lastPercent() {
        return lastPercent;
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void cancel() {
        if (running) {
            cancel.set(true);
            log.warn(CARD, "Cancel requested");
        }
    }

    public void shutdown() {
        cancel.set(true);
        worker.shutdownNow();
    }

    /** url must already be validated and confirmed by the user. */
    public void start(final URL url) {
        if (running)
            return;
        running = true;
        cancel.set(false);
        lastSummary = null;
        worker.execute(() -> run(url));
    }

    private void run(URL url) {
        Summary s = new Summary();
        s.host = url.getHost();
        LssCardHistory.Op op = cards.start(CARD, "Download from " + s.host);
        DownloadedPackage pkg = null;
        try {
            // 1. download
            stage(op, "Downloading from " + s.host + "…", 0);
            log.info(CARD, "Download started from " + s.host);
            ZipDownloader.Result dl = ZipDownloader.download(url, (done, total) -> {
                if (total > 0)
                    stage(op, String.format(Locale.US, "Downloading… %d / %d KB",
                            done / 1024, total / 1024), (int) (done * 100 / total));
                else
                    stage(op, String.format(Locale.US, "Downloading… %d KB", done / 1024), -1);
            }, cancel);
            s.zipName = dl.file.getName();
            s.download = "OK (" + (dl.bytes / 1024) + " KB)";
            log.success(CARD, "ZIP downloaded: " + s.zipName + " (" + (dl.bytes / 1024) + " KB)");

            // 2. duplicate check
            DownloadedPackage dup = files.findBySha(dl.sha256);
            if (dup != null) {
                log.warn(CARD, "Same package was already downloaded as " + dup.zipName);
                if (!ask("This package was already downloaded as " + dup.zipName
                        + ".\nImport it again?")) {
                    if (!dl.file.delete())
                        dl.file.deleteOnExit();
                    throw new InterruptedIOException("Not imported again (duplicate)");
                }
            }

            pkg = new DownloadedPackage();
            pkg.id = Long.toString(System.currentTimeMillis());
            pkg.zipName = dl.file.getName();
            pkg.zipFile = dl.file;
            pkg.sourceHost = s.host;
            pkg.downloadedAt = System.currentTimeMillis();
            pkg.sha256 = dl.sha256;

            // 3. integrity
            stage(op, "Checking ZIP…", -1);
            if (!ZipExtractor.isValidZip(dl.file)) {
                pkg.packageType = DownloadedPackage.TYPE_INVALID;
                pkg.note = "Not a valid ZIP file";
                files.add(pkg);
                s.packageType = pkg.packageType;
                throw new java.io.IOException("Downloaded file is not a valid ZIP");
            }

            // 4. inspect data package
            DataPackageInspector.Info info = DataPackageInspector.inspect(dl.file);
            pkg.packageType = info.isDataPackage ? DownloadedPackage.TYPE_DATA_PACKAGE
                    : DownloadedPackage.TYPE_PLAIN;
            s.packageType = pkg.packageType;
            log.info(CARD, "Package type: " + pkg.packageType
                    + (info.isDataPackage ? " (" + info.manifestEntries.size()
                            + " manifest entries, " + info.certificateCount + " certificate(s))" : ""));
            if (info.connectString != null)
                log.info(CARD, "Package contains TAK server connection " + info.connectString
                        + (info.callsign != null ? ", callsign " + info.callsign : ""));

            File importFile = dl.file;
            if (info.isDataPackage && info.needsRepair()) {
                File fixed = LssPaths.unique(LssPaths.work(), dl.file.getName());
                DataPackageInspector.writeRepaired(dl.file, info, fixed);
                importFile = fixed;
                s.repair = info.remap.size() + " manifest path(s) repaired";
                log.warn(CARD, "Manifest paths did not match the ZIP – repaired "
                        + info.remap.size() + " entr" + (info.remap.size() == 1 ? "y" : "ies")
                        + " (e.g. " + info.remap.keySet().iterator().next() + ")");
            }
            if (!info.missing.isEmpty()) {
                log.warn(CARD, info.missing.size() + " manifest entr"
                        + (info.missing.size() == 1 ? "y is" : "ies are") + " missing from the ZIP");
                s.repair = (s.repair.isEmpty() ? "" : s.repair + "; ")
                        + info.missing.size() + " manifest entries missing";
            }

            // 5. extract
            String folder = LssPaths.sanitize(stripExt(dl.file.getName()));
            File dir = LssPaths.unique(LssPaths.imported(), folder);
            pkg.extractDir = dir;
            stage(op, "Extracting…", 0);
            ZipExtractor.Result ex = ZipExtractor.extract(dl.file, dir,
                    (done, total, name) -> stage(op, "Extracting " + done + " / " + total, done * 100 / total),
                    cancel);
            s.extracted = ex.files.size();
            s.extraction = "OK (" + ex.files.size() + " files)";
            log.success(CARD, "ZIP extracted: " + ex.files.size() + " file(s) to "
                    + "tools/lss/imported/" + dir.getName());
            for (ZipExtractor.Skipped sk : ex.skipped)
                log.warn(CARD, "Skipped " + sk.name + ": " + sk.reason);

            // 6. detect types
            stage(op, "Identifying files…", -1);
            Set<String> inManifest = new HashSet<>();
            for (String e : info.manifestEntries)
                inManifest.add(baseName(e).toLowerCase(Locale.US));
            for (String rel : ex.files) {
                DownloadedFile f = new DownloadedFile();
                f.relPath = rel;
                f.extension = DownloadedFile.extensionOf(rel);
                File onDisk = new File(dir, rel);
                f.size = onDisk.length();
                FileTypeDetector.Detected d = FileTypeDetector.detect(onDisk, f.extension);
                f.type = d.type;
                if ("Unreadable".equals(d.type)) {
                    f.status = DownloadedFile.Status.INVALID;
                    f.note = "File could not be read";
                } else if (d.mismatch) {
                    f.note = "Content looks like " + d.contentExt + ", extension is ." + f.extension;
                }
                if (f.status != DownloadedFile.Status.INVALID) {
                    if (info.isDataPackage) {
                        if (rel.equalsIgnoreCase(DataPackageInspector.MANIFEST)
                                || rel.toLowerCase(Locale.US).endsWith("/" + DataPackageInspector.MANIFEST.toLowerCase(Locale.US))) {
                            f.status = DownloadedFile.Status.PENDING;
                            f.note = "Package manifest";
                        } else if (inManifest.contains(baseName(rel).toLowerCase(Locale.US))) {
                            f.status = DownloadedFile.Status.PENDING;
                        } else {
                            f.status = DownloadedFile.Status.UNSUPPORTED;
                            f.note = "Not listed in the package manifest – ATAK ignores it";
                        }
                    } else if (FileTypeDetector.isAtakImportable(f.extension) && !d.mismatch) {
                        f.status = DownloadedFile.Status.PENDING;
                    } else {
                        f.status = DownloadedFile.Status.UNSUPPORTED;
                        if (f.note.isEmpty())
                            f.note = "ATAK has no importer for this type";
                    }
                }
                pkg.files.add(f);
            }
            files.add(pkg);

            // 7. import
            stage(op, "Importing into ATAK…", -1);
            if (info.isDataPackage) {
                AtakFileImporter.importFile(mapView, importFile, true);
                for (DownloadedFile f : pkg.files)
                    if (f.status == DownloadedFile.Status.PENDING) {
                        f.status = DownloadedFile.Status.IMPORTED;
                        if (f.note.isEmpty())
                            f.note = "Imported via data package";
                    }
                log.success(CARD, "Data package handed to ATAK import ("
                        + pkg.count(DownloadedFile.Status.IMPORTED) + " files)");
            } else {
                for (DownloadedFile f : pkg.files) {
                    if (f.status != DownloadedFile.Status.PENDING)
                        continue;
                    try {
                        AtakFileImporter.importFile(mapView, f.file(pkg), true);
                        f.status = DownloadedFile.Status.IMPORTED;
                        f.note = "Handed to ATAK import";
                    } catch (Exception e) {
                        f.status = DownloadedFile.Status.FAILED;
                        f.note = "Import failed: " + e.getMessage();
                        log.error(CARD, "Import failed: " + f.relPath, e);
                    }
                }
                log.success(CARD, pkg.count(DownloadedFile.Status.IMPORTED) + " file(s) imported");
            }
            files.update();

            countInto(pkg, s);
            if (s.unsupported > 0)
                log.warn(CARD, s.unsupported + " unsupported file(s) kept in tools/lss/imported/" + dir.getName());

            // 8. server login check
            if (info.connectString != null) {
                stage(op, "Waiting for server " + info.connectString + "…", -1);
                log.info(CARD, "Checking server login " + info.connectString + " (max "
                        + (LOGIN_TIMEOUT_MS / 1000) + " s)");
                ServerLoginChecker.Result lr = ServerLoginChecker.await(info.connectString,
                        LOGIN_TIMEOUT_MS, text -> {
                            stage(op, text, -1);
                            log.info(CARD, text);
                        }, cancel);
                switch (lr) {
                    case CONNECTED:
                        s.login = "Connected to " + info.connectString;
                        log.success(CARD, "Logged in: connected to " + info.connectString);
                        break;
                    case ADDED_NOT_CONNECTED:
                        s.login = "Server added, not connected yet";
                        log.warn(CARD, "Server " + info.connectString
                                + " added but not connected within " + (LOGIN_TIMEOUT_MS / 1000) + " s");
                        break;
                    default:
                        s.login = "Server not found in ATAK";
                        log.error(CARD, "Server " + info.connectString
                                + " did not appear in ATAK (import declined or failed?)", null);
                }
            } else {
                s.login = "No server connection in package";
            }

            s.ok = s.failed == 0 && !s.login.startsWith("Server not found");
            String result = s.imported + " imported, " + s.unsupported + " unsupported"
                    + (info.connectString != null ? " – " + s.login : "");
            cards.finish(op, s.ok, result);
        } catch (InterruptedIOException | InterruptedException e) {
            s.error = e.getMessage() == null ? "Cancelled" : e.getMessage();
            if (s.download.equals("not started"))
                s.download = "cancelled";
            if (pkg != null)
                countInto(pkg, s);
            cards.finish(op, false, s.error);
        } catch (Exception e) {
            s.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            if (s.download.equals("not started"))
                s.download = "FAILED";
            else if (s.extraction.equals("not started"))
                s.extraction = "FAILED";
            if (pkg != null)
                countInto(pkg, s);
            log.error(CARD, "LOGIN QR failed: " + s.error, e);
            cards.finish(op, false, s.error);
        } finally {
            lastSummary = s;
            running = false;
            final Summary fs = s;
            mapView.post(() -> {
                Listener l = listener;
                if (l != null)
                    l.onFinished(fs);
            });
        }
    }

    private static void countInto(DownloadedPackage pkg, Summary s) {
        s.extracted = pkg.files.size();
        s.imported = pkg.count(DownloadedFile.Status.IMPORTED);
        s.pending = pkg.count(DownloadedFile.Status.PENDING);
        s.unsupported = pkg.count(DownloadedFile.Status.UNSUPPORTED);
        s.failed = pkg.count(DownloadedFile.Status.FAILED);
        s.invalid = pkg.count(DownloadedFile.Status.INVALID);
    }

    private void stage(LssCardHistory.Op op, String text, int percent) {
        lastStage = text;
        lastPercent = percent;
        cards.progress(op, text);
        mapView.post(() -> {
            Listener l = listener;
            if (l != null)
                l.onStage(text, percent);
        });
    }

    private boolean ask(String q) throws InterruptedException {
        final Answer a = new Answer();
        mapView.post(() -> {
            Listener l = listener;
            if (l != null)
                l.ask(q, a);
            else
                a.set(false);
        });
        return a.await();
    }

    private static String stripExt(String n) {
        int i = n.lastIndexOf('.');
        return i > 0 ? n.substring(0, i) : n;
    }

    private static String baseName(String p) {
        int i = p.lastIndexOf('/');
        return i < 0 ? p : p.substring(i + 1);
    }
}
