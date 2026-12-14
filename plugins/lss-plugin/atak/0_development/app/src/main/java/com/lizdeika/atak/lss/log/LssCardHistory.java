package com.lizdeika.atak.lss.log;

import android.os.Handler;
import android.os.Looper;

import com.lizdeika.atak.lss.files.LssPaths;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Per-card status (FR-3) and execution history (FR-18), persisted in
 * atak/tools/lss/lss-cards.json. All changes are also written to the console.
 */
public final class LssCardHistory {

    public enum Status {
        IDLE, RUNNING, SUCCESS, FAILED, DISABLED
    }

    public static final class Op {
        public final String card;
        public final String name;
        public final long start;
        public long end;
        public Status result = Status.RUNNING;
        public String detail = "";

        Op(String card, String name, long start) {
            this.card = card;
            this.name = name;
            this.start = start;
        }
    }

    public interface Listener {
        /** Main thread. */
        void onCardChanged(String card);
    }

    private static final int MAX_OPS_PER_CARD = 50;

    private final Map<String, Status> status = new HashMap<>();
    private final Map<String, String> lastResult = new HashMap<>();
    private final Map<String, List<Op>> history = new HashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LssLogger log = LssLogger.get();

    public synchronized Status status(String card) {
        Status s = status.get(card);
        return s == null ? Status.IDLE : s;
    }

    public synchronized String lastResult(String card) {
        String s = lastResult.get(card);
        return s == null ? "" : s;
    }

    public synchronized List<Op> history(String card) {
        List<Op> l = history.get(card);
        return l == null ? new ArrayList<>() : new ArrayList<>(l);
    }

    public synchronized boolean isRunning(String card) {
        return status(card) == Status.RUNNING;
    }

    public Op start(String card, String opName) {
        Op op = new Op(card, opName, System.currentTimeMillis());
        synchronized (this) {
            List<Op> l = history.get(card);
            if (l == null) {
                l = new ArrayList<>();
                history.put(card, l);
            }
            l.add(op);
            if (l.size() > MAX_OPS_PER_CARD)
                l.remove(0);
            status.put(card, Status.RUNNING);
            lastResult.put(card, opName + "…");
        }
        log.info(card, "Status RUNNING: " + opName);
        changed(card);
        return op;
    }

    /** Intermediate result text shown on the card while RUNNING. */
    public void progress(Op op, String text) {
        synchronized (this) {
            lastResult.put(op.card, text);
        }
        changed(op.card);
    }

    public void finish(Op op, boolean ok, String result) {
        synchronized (this) {
            op.end = System.currentTimeMillis();
            op.result = ok ? Status.SUCCESS : Status.FAILED;
            op.detail = result == null ? "" : result;
            status.put(op.card, op.result);
            lastResult.put(op.card, op.detail);
        }
        if (ok)
            log.success(op.card, "Status SUCCESS: " + op.name + " – " + op.detail);
        else
            log.log(LssLogger.Level.ERROR, op.card,
                    "Status FAILED: " + op.name + " – " + op.detail, null);
        changed(op.card);
        save();
    }

    public void addListener(Listener l) {
        listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void changed(String card) {
        main.post(() -> {
            for (Listener l : listeners) {
                try {
                    l.onCardChanged(card);
                } catch (Exception ignored) {
                }
            }
        });
    }

    // ---- persistence ------------------------------------------------------

    public synchronized void load() {
        File f = LssPaths.cardsFile();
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
            JSONArray cards = root.optJSONArray("cards");
            if (cards == null)
                return;
            for (int i = 0; i < cards.length(); i++) {
                JSONObject c = cards.getJSONObject(i);
                String id = c.getString("id");
                Status st = Status.valueOf(c.optString("status", "IDLE"));
                String res = c.optString("last", "");
                List<Op> ops = new ArrayList<>();
                JSONArray h = c.optJSONArray("history");
                if (h != null) {
                    for (int j = 0; j < h.length(); j++) {
                        JSONObject o = h.getJSONObject(j);
                        Op op = new Op(id, o.getString("name"), o.getLong("start"));
                        op.end = o.optLong("end", 0);
                        op.result = Status.valueOf(o.optString("result", "FAILED"));
                        op.detail = o.optString("detail", "");
                        if (op.result == Status.RUNNING) {
                            op.result = Status.FAILED;
                            op.detail = "Interrupted by restart";
                        }
                        ops.add(op);
                    }
                }
                if (st == Status.RUNNING) {
                    st = Status.FAILED;
                    res = "Interrupted by restart";
                }
                status.put(id, st);
                lastResult.put(id, res);
                history.put(id, ops);
            }
        } catch (Exception e) {
            log.warn("SYSTEM", "Card history could not be read: " + e.getMessage());
        }
    }

    public void save() {
        try {
            JSONObject root = new JSONObject();
            JSONArray cards = new JSONArray();
            synchronized (this) {
                for (Map.Entry<String, List<Op>> en : history.entrySet()) {
                    JSONObject c = new JSONObject();
                    c.put("id", en.getKey());
                    c.put("status", status(en.getKey()).name());
                    c.put("last", lastResult(en.getKey()));
                    JSONArray h = new JSONArray();
                    for (Op op : en.getValue()) {
                        JSONObject o = new JSONObject();
                        o.put("name", op.name);
                        o.put("start", op.start);
                        o.put("end", op.end);
                        o.put("result", op.result.name());
                        o.put("detail", op.detail);
                        h.put(o);
                    }
                    c.put("history", h);
                    cards.put(c);
                }
            }
            root.put("cards", cards);
            File f = LssPaths.cardsFile();
            File tmp = new File(f.getPath() + ".tmp");
            try (OutputStream out = new FileOutputStream(tmp)) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) {
                if (f.delete() && !tmp.renameTo(f))
                    log.warn("SYSTEM", "Card history could not be saved");
            }
        } catch (Exception e) {
            log.warn("SYSTEM", "Card history could not be saved: " + e.getMessage());
        }
    }
}
