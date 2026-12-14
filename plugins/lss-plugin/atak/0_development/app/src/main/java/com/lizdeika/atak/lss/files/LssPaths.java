package com.lizdeika.atak.lss.files;

import com.atakmap.coremap.filesystem.FileSystemUtils;

import java.io.File;

/** Staging folders under ATAK's root: atak/tools/lss/... */
public final class LssPaths {

    private LssPaths() {
    }

    public static File root() {
        return mk(FileSystemUtils.getItem("tools/lss"));
    }

    /** Original ZIPs exactly as downloaded. */
    public static File downloads() {
        return mk(new File(root(), "downloads"));
    }

    /** One extracted folder per package. */
    public static File imported() {
        return mk(new File(root(), "imported"));
    }

    /** Repaired copies handed to ATAK's import. */
    public static File work() {
        return mk(new File(root(), "work"));
    }

    public static File index() {
        return new File(root(), "lss-index.json");
    }

    public static File cardsFile() {
        return new File(root(), "lss-cards.json");
    }

    public static File logFile() {
        return new File(root(), "lss-log.jsonl");
    }

    private static File mk(File f) {
        if (!f.exists() && !f.mkdirs() && !f.exists())
            throw new IllegalStateException("Cannot create " + f);
        return f;
    }

    /** Keeps letters, digits, '-', '_' and '.'; never empty. */
    public static String sanitize(String name) {
        if (name == null)
            name = "";
        String s = name.replaceAll("[^A-Za-z0-9._-]", "_");
        while (s.startsWith("."))
            s = s.substring(1);
        if (s.isEmpty())
            s = "package";
        if (s.length() > 120)
            s = s.substring(s.length() - 120);
        return s;
    }

    /** name.zip, name_1.zip, name_2.zip ... - never overwrites. */
    public static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists())
            return f;
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int i = 1; i < 10000; i++) {
            f = new File(dir, base + "_" + i + ext);
            if (!f.exists())
                return f;
        }
        return new File(dir, base + "_" + System.currentTimeMillis() + ext);
    }
}
