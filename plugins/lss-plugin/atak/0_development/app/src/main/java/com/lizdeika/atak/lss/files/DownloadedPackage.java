package com.lizdeika.atak.lss.files;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** One ZIP downloaded through LOGIN QR, with its extracted files. */
public class DownloadedPackage {

    public static final String TYPE_DATA_PACKAGE = "ATAK data package";
    public static final String TYPE_PLAIN = "Plain ZIP";
    public static final String TYPE_INVALID = "Invalid ZIP";

    public String id;
    public String zipName;
    public File zipFile;
    public File extractDir;
    public String sourceHost = "";
    public long downloadedAt;
    public String sha256 = "";
    public String packageType = TYPE_PLAIN;
    public String note = "";
    public final List<DownloadedFile> files = new ArrayList<>();

    public int count(DownloadedFile.Status s) {
        int n = 0;
        for (DownloadedFile f : files)
            if (f.status == s)
                n++;
        return n;
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("zipName", zipName);
        o.put("zip", zipFile == null ? "" : zipFile.getAbsolutePath());
        o.put("dir", extractDir == null ? "" : extractDir.getAbsolutePath());
        o.put("host", sourceHost);
        o.put("at", downloadedAt);
        o.put("sha256", sha256);
        o.put("type", packageType);
        o.put("note", note);
        JSONArray a = new JSONArray();
        for (DownloadedFile f : files)
            a.put(f.toJson());
        o.put("files", a);
        return o;
    }

    static DownloadedPackage fromJson(JSONObject o) throws JSONException {
        DownloadedPackage p = new DownloadedPackage();
        p.id = o.getString("id");
        p.zipName = o.optString("zipName", "");
        p.zipFile = new File(o.optString("zip", ""));
        p.extractDir = new File(o.optString("dir", ""));
        p.sourceHost = o.optString("host", "");
        p.downloadedAt = o.optLong("at", 0);
        p.sha256 = o.optString("sha256", "");
        p.packageType = o.optString("type", TYPE_PLAIN);
        p.note = o.optString("note", "");
        JSONArray a = o.optJSONArray("files");
        if (a != null)
            for (int i = 0; i < a.length(); i++)
                p.files.add(DownloadedFile.fromJson(a.getJSONObject(i)));
        return p;
    }
}
