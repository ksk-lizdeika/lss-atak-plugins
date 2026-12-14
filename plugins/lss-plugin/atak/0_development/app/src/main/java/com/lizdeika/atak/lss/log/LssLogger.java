package com.lizdeika.atak.lss.log;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.lizdeika.atak.lss.files.LssPaths;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The single LSS logging manager (FR-17). Every card logs through here.
 * Entries go to logcat (tag LSS), to an in-memory ring, to listeners (console)
 * and to atak/tools/lss/lss-log.jsonl. Never throws.
 */
public final class LssLogger {

    public enum Level {
        INFO, SUCCESS, WARNING, ERROR
    }

    public static final class Entry {
        public final long time;
        public final Level level;
        public final String card;
        public final String message;

        Entry(long time, Level level, String card, String message) {
            this.time = time;
            this.level = level;
            this.card = card;
            this.message = message;
        }

        public String format() {
            return "[" + timeFormat(time) + "] [" + level + "] [" + card + "] " + message;
        }
    }

    public interface Listener {
        /** Called on the main thread. entry == null means "cleared". */
        void onLog(Entry entry);
    }

    public static final String TAG = "LSS";
    private static final int MAX_ENTRIES = 2000;
    private static final long MAX_FILE_BYTES = 1024 * 1024;

    private static final LssLogger INSTANCE = new LssLogger();

    public static LssLogger get() {
        return INSTANCE;
    }

    private final List<Entry> entries = new ArrayList<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private boolean loaded;

    private LssLogger() {
    }

    // ---- public API -------------------------------------------------------

    public void info(String card, String msg) {
        log(Level.INFO, card, msg, null);
    }

    public void success(String card, String msg) {
        log(Level.SUCCESS, card, msg, null);
    }

    public void warn(String card, String msg) {
        log(Level.WARNING, card, msg, null);
    }

    public void error(String card, String msg, Throwable t) {
        log(Level.ERROR, card, msg, t);
    }

    public void log(Level level, String card, String msg, Throwable t) {
        try {
            String text = msg == null ? "" : msg;
            if (t != null) {
                String reason = t.getMessage();
                text = text + " (" + t.getClass().getSimpleName()
                        + (reason != null ? ": " + reason : "") + ")";
            }
            final Entry e = new Entry(System.currentTimeMillis(), level,
                    card == null ? "SYSTEM" : card, text);

            String line = "[" + e.card + "] " + e.message;
            switch (level) {
                case ERROR:
                    Log.e(TAG, line, t);
                    break;
                case WARNING:
                    Log.w(TAG, line);
                    break;
                default:
                    Log.i(TAG, line);
            }

            synchronized (entries) {
                entries.add(e);
                if (entries.size() > MAX_ENTRIES)
                    entries.subList(0, entries.size() - MAX_ENTRIES).clear();
            }
            io.execute(() -> append(e));
            main.post(() -> {
                for (Listener l : listeners) {
                    try {
                        l.onLog(e);
                    } catch (Exception ignored) {
                    }
                }
            });
        } catch (Exception ignored) {
            // logging must never crash ATAK
        }
    }

    public List<Entry> snapshot() {
        synchronized (entries) {
            return new ArrayList<>(entries);
        }
    }

    public void clear() {
        synchronized (entries) {
            entries.clear();
        }
        io.execute(() -> {
            try {
                File f = LssPaths.logFile();
                if (f.exists() && !f.delete())
                    Log.w(TAG, "could not delete log file");
            } catch (Exception ignored) {
            }
        });
        main.post(() -> {
            for (Listener l : listeners) {
                try {
                    l.onLog(null);
                } catch (Exception ignored) {
                }
            }
        });
    }

    public void addListener(Listener l) {
        listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    /** Loads persisted entries once (call from a background thread or at start). */
    public void load() {
        synchronized (entries) {
            if (loaded)
                return;
            loaded = true;
        }
        try {
            File f = LssPaths.logFile();
            if (!f.exists())
                return;
            List<Entry> read = new ArrayList<>();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                    new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    try {
                        JSONObject o = new JSONObject(line);
                        read.add(new Entry(o.getLong("t"),
                                Level.valueOf(o.getString("l")),
                                o.getString("c"), o.getString("m")));
                    } catch (Exception ignored) {
                    }
                }
            }
            if (read.size() > MAX_ENTRIES)
                read = new ArrayList<>(read.subList(read.size() - MAX_ENTRIES, read.size()));
            synchronized (entries) {
                entries.addAll(0, read);
            }
        } catch (Exception e) {
            Log.w(TAG, "could not load log file", e);
        }
    }

    public void shutdown() {
        io.shutdown();
    }

    // ---- helpers ----------------------------------------------------------

    public static String timeFormat(long t) {
        return new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(t));
    }

    private void append(Entry e) {
        try {
            File f = LssPaths.logFile();
            if (f.exists() && f.length() > MAX_FILE_BYTES) {
                // the in-memory window already contains e
                rewrite(f);
                return;
            }
            JSONObject o = new JSONObject();
            o.put("t", e.time);
            o.put("l", e.level.name());
            o.put("c", e.card);
            o.put("m", e.message);
            try (Writer w = new OutputStreamWriter(new FileOutputStream(f, true),
                    StandardCharsets.UTF_8)) {
                w.write(o.toString());
                w.write('\n');
            }
        } catch (Exception ignored) {
        }
    }

    /** Keeps only the in-memory window when the file grows too large. */
    private void rewrite(File f) {
        List<Entry> keep = snapshot();
        int from = Math.max(0, keep.size() - MAX_ENTRIES / 2);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f, false),
                StandardCharsets.UTF_8)) {
            for (Entry e : keep.subList(from, keep.size())) {
                JSONObject o = new JSONObject();
                o.put("t", e.time);
                o.put("l", e.level.name());
                o.put("c", e.card);
                o.put("m", e.message);
                w.write(o.toString());
                w.write('\n');
            }
        } catch (Exception ignored) {
        }
    }
}
