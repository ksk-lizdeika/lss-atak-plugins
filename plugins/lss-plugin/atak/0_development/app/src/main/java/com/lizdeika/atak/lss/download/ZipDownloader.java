package com.lizdeika.atak.lss.download;

import com.lizdeika.atak.lss.files.LssPaths;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HttpsURLConnection;

/** HTTPS-only ZIP download with limits, progress and cancel (FR-5). */
public final class ZipDownloader {

    public static final long MAX_BYTES = 200L * 1024 * 1024;
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int MAX_REDIRECTS = 5;

    public interface Progress {
        /** total is -1 if unknown. */
        void onProgress(long done, long total);
    }

    public static final class Result {
        public File file;
        public String sha256;
        public String host;
        public long bytes;
    }

    public static final class DownloadException extends IOException {
        public DownloadException(String msg) {
            super(msg);
        }
    }

    private ZipDownloader() {
    }

    /**
     * Validates QR content. Returns the URL or throws with a user-readable message.
     * Only https URLs with a host are accepted.
     */
    public static URL validate(String text) throws DownloadException {
        if (text == null || text.trim().isEmpty())
            throw new DownloadException("QR code is empty");
        String s = text.trim();
        if (s.contains("\n") || s.contains(" "))
            throw new DownloadException("QR code does not contain a single URL");
        URL u;
        try {
            u = new URL(s);
        } catch (Exception e) {
            throw new DownloadException("QR code is not a URL");
        }
        if (!"https".equalsIgnoreCase(u.getProtocol()))
            throw new DownloadException("Only https:// links are allowed (got "
                    + u.getProtocol() + "://)");
        if (u.getHost() == null || u.getHost().isEmpty())
            throw new DownloadException("URL has no host");
        return u;
    }

    public static Result download(URL url, Progress progress, AtomicBoolean cancel)
            throws IOException {
        HttpURLConnection conn = null;
        URL current = url;
        try {
            for (int redirects = 0;; redirects++) {
                conn = (HttpURLConnection) current.openConnection();
                if (!(conn instanceof HttpsURLConnection))
                    throw new DownloadException("Only HTTPS downloads are allowed");
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setRequestProperty("Accept", "application/zip, application/octet-stream, */*");
                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (loc == null)
                        throw new DownloadException("Redirect without location (HTTP " + code + ")");
                    if (redirects >= MAX_REDIRECTS)
                        throw new DownloadException("Too many redirects");
                    current = new URL(current, loc);
                    if (!"https".equalsIgnoreCase(current.getProtocol()))
                        throw new DownloadException("Redirect to non-HTTPS address refused");
                    continue;
                }
                if (code != 200)
                    throw new DownloadException("Server answered HTTP " + code);
                break;
            }

            long total = conn.getContentLengthLong();
            if (total > MAX_BYTES)
                throw new DownloadException("Package too large (" + (total / 1048576) + " MB, max "
                        + (MAX_BYTES / 1048576) + " MB)");

            String name = fileName(conn, current);
            File target = LssPaths.unique(LssPaths.downloads(), name);
            File part = new File(target.getPath() + ".part");

            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            long done = 0;
            boolean complete = false;
            try (InputStream in = conn.getInputStream();
                    OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                long lastReport = 0;
                while ((n = in.read(buf)) > 0) {
                    if (cancel.get())
                        throw new InterruptedIOException("Download cancelled");
                    done += n;
                    if (done > MAX_BYTES)
                        throw new DownloadException("Package larger than "
                                + (MAX_BYTES / 1048576) + " MB");
                    out.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    if (done - lastReport > 64 * 1024 || done == total) {
                        lastReport = done;
                        progress.onProgress(done, total);
                    }
                }
                if (total > 0 && done != total)
                    throw new DownloadException("Download incomplete (" + done + " of " + total + " bytes)");
                complete = true;
            } finally {
                if (!complete && part.exists() && !part.delete())
                    part.deleteOnExit();
            }
            progress.onProgress(done, total);
            if (!part.renameTo(target))
                throw new IOException("Could not save " + target.getName());

            Result r = new Result();
            r.file = target;
            r.bytes = done;
            r.host = url.getHost();
            r.sha256 = hex(sha.digest());
            return r;
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 not available", e);
        } finally {
            if (conn != null)
                conn.disconnect();
        }
    }

    private static String fileName(HttpURLConnection conn, URL url) {
        String name = null;
        String cd = conn.getHeaderField("Content-Disposition");
        if (cd != null) {
            int i = cd.toLowerCase(Locale.US).indexOf("filename=");
            if (i >= 0) {
                name = cd.substring(i + 9).trim();
                int semi = name.indexOf(';');
                if (semi >= 0)
                    name = name.substring(0, semi);
                name = name.replace("\"", "").trim();
            }
        }
        if (name == null || name.isEmpty()) {
            String path = url.getPath();
            int slash = path.lastIndexOf('/');
            name = slash >= 0 ? path.substring(slash + 1) : path;
            try {
                name = URLDecoder.decode(name, "UTF-8");
            } catch (Exception ignored) {
            }
        }
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0)
            name = name.substring(slash + 1);
        name = LssPaths.sanitize(name);
        String lc = name.toLowerCase(Locale.US);
        if (!lc.endsWith(".zip") && !lc.endsWith(".dpk"))
            name = name + ".zip";
        return name;
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b)
            sb.append(String.format(Locale.US, "%02x", x));
        return sb.toString();
    }
}
