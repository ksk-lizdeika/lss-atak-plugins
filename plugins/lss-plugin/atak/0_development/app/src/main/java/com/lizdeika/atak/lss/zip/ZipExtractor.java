package com.lizdeika.atak.lss.zip;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Safe ZIP extraction (FR-6): path traversal, entry count and size limits. */
public final class ZipExtractor {

    public static final int MAX_ENTRIES = 2000;
    public static final long MAX_TOTAL_BYTES = 1024L * 1024 * 1024;

    public interface Progress {
        void onProgress(int done, int total, String name);
    }

    public static final class Skipped {
        public final String name;
        public final String reason;

        Skipped(String name, String reason) {
            this.name = name;
            this.reason = reason;
        }
    }

    public static final class Result {
        /** Paths relative to destDir, '/' separated. */
        public final List<String> files = new ArrayList<>();
        public final List<Skipped> skipped = new ArrayList<>();
    }

    private ZipExtractor() {
    }

    /** True if the file opens as a ZIP with at least one entry. */
    public static boolean isValidZip(File f) {
        try (ZipFile z = new ZipFile(f)) {
            return z.entries().hasMoreElements();
        } catch (Exception e) {
            return false;
        }
    }

    public static Result extract(File zip, File destDir, Progress progress,
            AtomicBoolean cancel) throws IOException {
        Result r = new Result();
        if (!destDir.exists() && !destDir.mkdirs())
            throw new IOException("Cannot create " + destDir);
        String root = destDir.getCanonicalPath() + File.separator;

        try (ZipFile z = new ZipFile(zip)) {
            List<ZipEntry> entries = new ArrayList<>();
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                entries.add(en.nextElement());
                if (entries.size() > MAX_ENTRIES)
                    throw new IOException("ZIP has more than " + MAX_ENTRIES + " entries");
            }

            long total = 0;
            byte[] buf = new byte[64 * 1024];
            int i = 0;
            for (ZipEntry e : entries) {
                i++;
                if (cancel.get())
                    throw new InterruptedIOException("Extraction cancelled");
                String name = e.getName().replace('\\', '/');
                if (e.isDirectory())
                    continue;
                if (name.startsWith("/") || name.contains("../") || name.equals("..")
                        || name.matches("^[A-Za-z]:.*")) {
                    r.skipped.add(new Skipped(name, "unsafe path"));
                    continue;
                }
                File out = new File(destDir, name);
                String canon = out.getCanonicalPath();
                if (!canon.startsWith(root)) {
                    r.skipped.add(new Skipped(name, "path outside target folder"));
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs())
                    throw new IOException("Cannot create " + parent);

                try (InputStream in = z.getInputStream(e);
                        OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_TOTAL_BYTES)
                            throw new IOException("ZIP expands to more than "
                                    + (MAX_TOTAL_BYTES / 1048576) + " MB");
                        os.write(buf, 0, n);
                    }
                }
                r.files.add(name);
                progress.onProgress(i, entries.size(), name);
            }
        }
        return r;
    }
}
