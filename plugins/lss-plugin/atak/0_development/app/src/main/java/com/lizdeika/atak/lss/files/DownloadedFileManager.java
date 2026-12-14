package com.lizdeika.atak.lss.files;

import com.lizdeika.atak.lss.LssButtons;
import com.lizdeika.atak.lss.log.LssLogger;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Keeps the list of downloaded packages and their files (FR-12), persisted in
 * atak/tools/lss/lss-index.json. Thread-safe.
 */
public class DownloadedFileManager {

    private static final String CARD = LssButtons.FILES;

    private final List<DownloadedPackage> packages = new ArrayList<>();
    private final LssLogger log = LssLogger.get();

    public synchronized void load() {
        packages.clear();
        File f = LssPaths.index();
        if (!f.exists())
            return;
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            while (n < b.length) {
                int r = in.read(b, n, b.length - n);
                if (r < 0)
                    break;
                n += r;
            }
            JSONObject root = new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8));
            JSONArray a = root.optJSONArray("packages");
            if (a != null)
                for (int i = 0; i < a.length(); i++)
                    packages.add(DownloadedPackage.fromJson(a.getJSONObject(i)));
            log.info(CARD, packages.size() + " package(s) loaded from index");
        } catch (Exception e) {
            log.error(CARD, "File index could not be read", e);
        }
    }

    public synchronized void save() {
        try {
            JSONObject root = new JSONObject();
            JSONArray a = new JSONArray();
            for (DownloadedPackage p : packages)
                a.put(p.toJson());
            root.put("version", 1);
            root.put("packages", a);
            File f = LssPaths.index();
            File tmp = new File(f.getPath() + ".tmp");
            try (OutputStream out = new FileOutputStream(tmp)) {
                out.write(root.toString(1).getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f) && !(f.delete() && tmp.renameTo(f)))
                log.warn(CARD, "File index could not be saved");
        } catch (Exception e) {
            log.error(CARD, "File index could not be saved", e);
        }
    }

    /** Newest first. */
    public synchronized List<DownloadedPackage> packages() {
        List<DownloadedPackage> l = new ArrayList<>(packages);
        Collections.reverse(l);
        return l;
    }

    public synchronized DownloadedPackage findBySha(String sha) {
        for (DownloadedPackage p : packages)
            if (p.sha256.equals(sha))
                return p;
        return null;
    }

    public synchronized void add(DownloadedPackage p) {
        packages.add(p);
        save();
    }

    public synchronized void update() {
        save();
    }

    public synchronized boolean deleteFile(DownloadedPackage p, DownloadedFile f) {
        File file = f.file(p);
        boolean ok = !file.exists() || file.delete();
        if (ok) {
            p.files.remove(f);
            save();
            log.info(CARD, "Deleted " + f.relPath + " from " + p.zipName);
        } else {
            log.warn(CARD, "Could not delete " + file.getAbsolutePath());
        }
        return ok;
    }

    public synchronized boolean deletePackage(DownloadedPackage p) {
        boolean ok = true;
        if (p.extractDir != null && p.extractDir.exists())
            ok = deleteTree(p.extractDir);
        if (p.zipFile != null && p.zipFile.exists())
            ok &= p.zipFile.delete();
        packages.remove(p);
        save();
        if (ok)
            log.info(CARD, "Deleted package " + p.zipName);
        else
            log.warn(CARD, "Package " + p.zipName + " removed from list, some files could not be deleted");
        return ok;
    }

    private static boolean deleteTree(File f) {
        boolean ok = true;
        File[] children = f.listFiles();
        if (children != null)
            for (File c : children)
                ok &= deleteTree(c);
        return f.delete() && ok;
    }
}
