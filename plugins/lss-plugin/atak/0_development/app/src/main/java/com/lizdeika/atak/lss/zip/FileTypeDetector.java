package com.lizdeika.atak.lss.zip;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Detects a file's type from its content (magic bytes / XML root), falling back
 * to the extension (FR-7), and knows which types ATAK's import sorters accept.
 */
public final class FileTypeDetector {

    /** Extensions handled by ATAK's import sorters (com.atakmap.android.importfiles.sort). */
    private static final Set<String> ATAK_IMPORTABLE = new HashSet<>(Arrays.asList(
            "zip", "dpk",
            "kml", "kmz", "gpx", "cot", "drw", "lpt", "gml", "geojson", "shp",
            "pref", "p12",
            "xml", "sqlite", "gpkg", "mbtiles",
            "jpg", "jpeg", "tif", "tiff", "jp2", "ntf",
            "dt1", "dt2", "dt3"));

    private FileTypeDetector() {
    }

    public static final class Detected {
        public final String type;
        /** Extension that matches the content ("" if unknown). */
        public final String contentExt;
        public final boolean mismatch;

        Detected(String type, String contentExt, boolean mismatch) {
            this.type = type;
            this.contentExt = contentExt;
            this.mismatch = mismatch;
        }
    }

    public static Detected detect(File f, String ext) {
        byte[] head = new byte[512];
        int n = 0;
        try (InputStream in = new FileInputStream(f)) {
            int r;
            while (n < head.length && (r = in.read(head, n, head.length - n)) > 0)
                n += r;
        } catch (Exception e) {
            return new Detected("Unreadable", "", false);
        }
        String byContent = null;
        String family = null;
        if (starts(head, n, 'P', 'K', 3, 4)) {
            family = "zip";
            byContent = "ZIP archive";
        } else if (starts(head, n, '%', 'P', 'D', 'F')) {
            family = "pdf";
            byContent = "PDF document";
        } else if (starts(head, n, 0x89, 'P', 'N', 'G')) {
            family = "png";
            byContent = "PNG image";
        } else if (starts(head, n, 0xFF, 0xD8, 0xFF)) {
            family = "jpg";
            byContent = "JPEG image";
        } else if (starts(head, n, 'I', 'I', 0x2A, 0) || starts(head, n, 'M', 'M', 0, 0x2A)) {
            family = "tif";
            byContent = "TIFF / GeoTIFF image";
        } else if (starts(head, n, 0, 0, 0, 0x0C, 'j', 'P')) {
            family = "jp2";
            byContent = "JPEG 2000 image";
        } else if (n >= 16 && new String(head, 0, 15, StandardCharsets.US_ASCII)
                .equals("SQLite format 3")) {
            family = "sqlite";
            byContent = "SQLite database";
        } else if (n >= 3 && head[0] == 'U' && head[1] == 'H' && head[2] == 'L') {
            family = "dted";
            byContent = "DTED elevation";
        } else {
            String text = new String(head, 0, n, StandardCharsets.UTF_8).trim();
            if (text.startsWith("﻿"))
                text = text.substring(1).trim();
            if (text.startsWith("<")) {
                family = "xml";
                byContent = xmlType(text);
            } else if (text.startsWith("{") || text.startsWith("[")) {
                family = "json";
                byContent = "JSON";
            } else if (isMostlyText(head, n)) {
                family = "text";
                byContent = "Text";
            } else if (n >= 4 && head[0] == 0x30 && (head[1] & 0xFF) == 0x82) {
                family = "der";
                byContent = "Binary certificate / PKCS#12";
            }
        }

        String byExt = typeByExtension(ext);
        if (byContent == null)
            return new Detected(byExt, "", false);
        boolean mismatch = !familyMatches(family, ext);
        String type = byContent;
        // XML/JSON: the content-based name is more specific than the extension
        if (!mismatch && !"xml".equals(family) && !"json".equals(family)
                && byExt != null && !byExt.startsWith("Unknown"))
            type = byExt;
        return new Detected(type, family, mismatch);
    }

    public static boolean isAtakImportable(String ext) {
        return ext != null && ATAK_IMPORTABLE.contains(ext.toLowerCase(Locale.US));
    }

    private static String xmlType(String text) {
        String t = text.toLowerCase(Locale.US);
        if (t.contains("<event"))
            return "CoT event (XML)";
        if (t.contains("<kml"))
            return "KML (XML)";
        if (t.contains("<preferences"))
            return "ATAK preferences (XML)";
        if (t.contains("<custommapsource") || t.contains("<customwmsmapsource"))
            return "ATAK map source (XML)";
        if (t.contains("<missionpackagemanifest"))
            return "Data package manifest (XML)";
        if (t.contains("<gpx"))
            return "GPX (XML)";
        return "XML";
    }

    private static boolean familyMatches(String family, String ext) {
        if (family == null || ext == null)
            return true;
        switch (family) {
            case "zip":
                return in(ext, "zip", "dpk", "kmz", "docx", "xlsx", "pptx", "jar", "apk", "aar");
            case "pdf":
                return in(ext, "pdf");
            case "png":
                return in(ext, "png");
            case "jpg":
                return in(ext, "jpg", "jpeg");
            case "tif":
                return in(ext, "tif", "tiff", "ntf");
            case "jp2":
                return in(ext, "jp2", "j2k");
            case "sqlite":
                return in(ext, "sqlite", "gpkg", "mbtiles", "db", "sqlite3");
            case "dted":
                return ext.startsWith("dt");
            case "xml":
                return in(ext, "xml", "kml", "cot", "pref", "gpx", "gml", "drw", "lpt", "html", "svg");
            case "json":
                return in(ext, "json", "geojson", "pref");
            case "der":
                return in(ext, "p12", "pfx", "der", "cer", "crt");
            default:
                return true;
        }
    }

    private static boolean in(String ext, String... list) {
        for (String s : list)
            if (s.equals(ext))
                return true;
        return false;
    }

    public static String typeByExtension(String ext) {
        if (ext == null || ext.isEmpty())
            return "Unknown (no extension)";
        switch (ext) {
            case "zip": return "ZIP archive";
            case "dpk": return "ATAK data package";
            case "kml": return "KML";
            case "kmz": return "KMZ";
            case "gpx": return "GPX";
            case "cot": return "CoT event";
            case "xml": return "XML";
            case "gpkg": return "GeoPackage";
            case "mbtiles": return "MBTiles";
            case "sqlite": return "SQLite / tile cache";
            case "db": return "Database";
            case "png": return "PNG image";
            case "jpg":
            case "jpeg": return "JPEG image";
            case "tif":
            case "tiff": return "TIFF / GeoTIFF image";
            case "jp2": return "JPEG 2000 image";
            case "dt1":
            case "dt2":
            case "dt3": return "DTED elevation";
            case "pref": return "ATAK preferences";
            case "json": return "JSON";
            case "geojson": return "GeoJSON";
            case "csv": return "CSV";
            case "dat": return "Data";
            case "txt": return "Text";
            case "pdf": return "PDF document";
            case "p12":
            case "pfx": return "PKCS#12 certificate";
            case "pem":
            case "crt":
            case "cer":
            case "der": return "Certificate";
            case "shp": return "Shapefile";
            case "apk": return "Android app (not installed)";
            default: return "Unknown (." + ext + ")";
        }
    }

    private static boolean starts(byte[] b, int n, int... sig) {
        if (n < sig.length)
            return false;
        for (int i = 0; i < sig.length; i++)
            if ((b[i] & 0xFF) != (sig[i] & 0xFF))
                return false;
        return true;
    }

    private static boolean isMostlyText(byte[] b, int n) {
        if (n == 0)
            return false;
        int bad = 0;
        for (int i = 0; i < n; i++) {
            int c = b[i] & 0xFF;
            if (c < 0x09 || (c > 0x0D && c < 0x20 && c != 0x1B))
                bad++;
        }
        return bad * 20 < n;
    }
}
