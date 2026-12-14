package com.lizdeika.atak.lss.zip;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * ATAK data (mission) package support:
 * <ul>
 * <li>detects MANIFEST/manifest.xml,</li>
 * <li>repairs packages whose manifest zipEntry paths do not match the ZIP
 * (ATAK silently skips such entries - seen on t22.sauliai.lt packages where
 * the manifest says certs/config.pref but the file is at the ZIP root),</li>
 * <li>reads the TAK server connect string from the package's .pref without
 * touching passwords.</li>
 * </ul>
 */
public final class DataPackageInspector {

    public static final String MANIFEST = "MANIFEST/manifest.xml";

    public static final class Info {
        public boolean isDataPackage;
        public String packageName = "";
        /** zipEntry values from the manifest (non-ignored). */
        public final List<String> manifestEntries = new ArrayList<>();
        /** manifest path -> actual ZIP entry, for entries that had to be remapped. */
        public final Map<String, String> remap = new LinkedHashMap<>();
        /** manifest entries that could not be found at all. */
        public final List<String> missing = new ArrayList<>();
        /** "host:port:proto" of the first cot_streams connection, or null. */
        public String connectString;
        public String serverDescription;
        public String callsign;
        public int certificateCount;

        public boolean needsRepair() {
            return !remap.isEmpty();
        }
    }

    private DataPackageInspector() {
    }

    public static Info inspect(File zip) throws IOException {
        Info info = new Info();
        try (ZipFile z = new ZipFile(zip)) {
            ZipEntry man = findManifest(z);
            if (man == null)
                return info;
            info.isDataPackage = true;
            String base = man.getName().substring(0,
                    man.getName().length() - MANIFEST.length());

            try (InputStream in = z.getInputStream(man)) {
                parseManifest(in, info);
            }

            // index of actual entries by file name
            Map<String, List<String>> byName = new HashMap<>();
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory())
                    continue;
                String n = e.getName();
                String key = baseName(n).toLowerCase(Locale.US);
                List<String> l = byName.get(key);
                if (l == null) {
                    l = new ArrayList<>();
                    byName.put(key, l);
                }
                l.add(n);
                String lc = n.toLowerCase(Locale.US);
                if (lc.endsWith(".p12") || lc.endsWith(".pfx"))
                    info.certificateCount++;
            }

            for (String entry : info.manifestEntries) {
                if (z.getEntry(base + entry) != null)
                    continue;
                List<String> candidates = byName.get(baseName(entry).toLowerCase(Locale.US));
                if (candidates != null && candidates.size() == 1)
                    info.remap.put(base + entry, candidates.get(0));
                else
                    info.missing.add(entry);
            }

            // connection info from the first .pref in the package
            en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (!e.isDirectory() && e.getName().toLowerCase(Locale.US).endsWith(".pref")) {
                    try (InputStream in = z.getInputStream(e)) {
                        readPref(in, info);
                    } catch (Exception ignored) {
                    }
                    if (info.connectString != null)
                        break;
                }
            }
        }
        return info;
    }

    /**
     * Writes a copy of the package where every remapped entry is stored under
     * the path the manifest expects. The original is not modified.
     */
    public static void writeRepaired(File zip, Info info, File out) throws IOException {
        Map<String, String> actualToManifest = new HashMap<>();
        for (Map.Entry<String, String> e : info.remap.entrySet())
            actualToManifest.put(e.getValue(), e.getKey());

        Set<String> written = new HashSet<>();
        byte[] buf = new byte[64 * 1024];
        try (ZipFile z = new ZipFile(zip);
                OutputStream fos = new FileOutputStream(out);
                ZipOutputStream zos = new ZipOutputStream(fos)) {
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory())
                    continue;
                String target = actualToManifest.containsKey(e.getName())
                        ? actualToManifest.get(e.getName())
                        : e.getName();
                if (!written.add(target))
                    continue;
                zos.putNextEntry(new ZipEntry(target));
                try (InputStream in = z.getInputStream(e)) {
                    int n;
                    while ((n = in.read(buf)) > 0)
                        zos.write(buf, 0, n);
                }
                zos.closeEntry();
            }
        }
    }

    private static ZipEntry findManifest(ZipFile z) {
        ZipEntry e = z.getEntry(MANIFEST);
        if (e != null)
            return e;
        // ATAK also accepts a package wrapped in one top-level folder
        Enumeration<? extends ZipEntry> en = z.entries();
        while (en.hasMoreElements()) {
            ZipEntry x = en.nextElement();
            String n = x.getName();
            if (n.endsWith("/" + MANIFEST) && n.indexOf('/') == n.length() - MANIFEST.length() - 1)
                return x;
        }
        return null;
    }

    private static void parseManifest(InputStream in, Info info) throws IOException {
        try {
            XmlPullParser p = Xml.newPullParser();
            p.setInput(in, null);
            int ev;
            while ((ev = p.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev != XmlPullParser.START_TAG)
                    continue;
                if ("Content".equals(p.getName())) {
                    String entry = p.getAttributeValue(null, "zipEntry");
                    String ignore = p.getAttributeValue(null, "ignore");
                    if (entry != null && !"true".equalsIgnoreCase(ignore))
                        info.manifestEntries.add(entry);
                } else if ("Parameter".equals(p.getName())
                        && "name".equals(p.getAttributeValue(null, "name"))
                        && info.packageName.isEmpty()) {
                    String v = p.getAttributeValue(null, "value");
                    if (v != null)
                        info.packageName = v;
                }
            }
        } catch (Exception e) {
            throw new IOException("Manifest is not valid XML: " + e.getMessage());
        }
    }

    /** Reads only non-secret keys: connectString0, description0, locationCallsign. */
    private static void readPref(InputStream in, Info info) throws Exception {
        XmlPullParser p = Xml.newPullParser();
        p.setInput(in, null);
        String prefName = null;
        int ev;
        while ((ev = p.next()) != XmlPullParser.END_DOCUMENT) {
            if (ev != XmlPullParser.START_TAG)
                continue;
            if ("preference".equals(p.getName())) {
                prefName = p.getAttributeValue(null, "name");
            } else if ("entry".equals(p.getName())) {
                String key = p.getAttributeValue(null, "key");
                if (key == null)
                    continue;
                if ("cot_streams".equals(prefName) && "connectString0".equals(key))
                    info.connectString = p.nextText().trim();
                else if ("cot_streams".equals(prefName) && "description0".equals(key))
                    info.serverDescription = p.nextText().trim();
                else if ("locationCallsign".equals(key))
                    info.callsign = p.nextText().trim();
            }
        }
    }

    private static String baseName(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }
}
