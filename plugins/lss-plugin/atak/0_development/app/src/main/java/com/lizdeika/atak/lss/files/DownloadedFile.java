package com.lizdeika.atak.lss.files;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Locale;

/** One file extracted from a downloaded package (FR-8/FR-9). */
public class DownloadedFile {

    public enum Status {
        EXTRACTED, PENDING, IMPORTED, UNSUPPORTED, FAILED, INVALID
    }

    /** Path relative to the package's extract folder, '/' separated. */
    public String relPath;
    public String extension;
    public String type;
    public long size;
    public Status status = Status.EXTRACTED;
    public String note = "";

    public String name() {
        int i = relPath.lastIndexOf('/');
        return i < 0 ? relPath : relPath.substring(i + 1);
    }

    public File file(DownloadedPackage pkg) {
        return new File(pkg.extractDir, relPath);
    }

    public static String extensionOf(String name) {
        int slash = name.lastIndexOf('/');
        int dot = name.lastIndexOf('.');
        if (dot <= slash + 1 || dot == name.length() - 1)
            return "";
        return name.substring(dot + 1).toLowerCase(Locale.US);
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("path", relPath);
        o.put("ext", extension);
        o.put("type", type);
        o.put("size", size);
        o.put("status", status.name());
        o.put("note", note);
        return o;
    }

    static DownloadedFile fromJson(JSONObject o) throws JSONException {
        DownloadedFile f = new DownloadedFile();
        f.relPath = o.getString("path");
        f.extension = o.optString("ext", extensionOf(f.relPath));
        f.type = o.optString("type", "");
        f.size = o.optLong("size", 0);
        try {
            f.status = Status.valueOf(o.optString("status", "EXTRACTED"));
        } catch (IllegalArgumentException e) {
            f.status = Status.EXTRACTED;
        }
        f.note = o.optString("note", "");
        return f;
    }
}
