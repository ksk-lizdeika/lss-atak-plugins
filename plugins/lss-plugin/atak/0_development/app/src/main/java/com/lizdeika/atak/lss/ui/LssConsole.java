package com.lizdeika.atak.lss.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.lizdeika.atak.lss.R;
import com.lizdeika.atak.lss.log.LssLogger;

import java.util.ArrayList;
import java.util.List;

/**
 * SYSTEM CONSOLE: live log list with a single COPY icon. Auto-scrolls only
 * while the user is at the bottom (ListView TRANSCRIPT_MODE_NORMAL).
 */
public class LssConsole implements LssLogger.Listener {

    private static final int MAX_SHOWN = 2000;

    private final Context plugin;
    private final Context atak;
    private final LssLogger log = LssLogger.get();
    private final LinearLayout root;
    private final ListView list;
    private final Adapter adapter = new Adapter();
    private final List<LssLogger.Entry> shown = new ArrayList<>();

    public LssConsole(Context pluginContext, Context atakContext) {
        this.plugin = pluginContext;
        this.atak = atakContext;

        root = Ui.column(plugin);
        root.setPadding(Ui.dp(plugin, 4), 0, Ui.dp(plugin, 4), 0);

        LinearLayout bar = Ui.row(plugin);
        TextView t = Ui.text(plugin, "CONSOLE", Ui.ACCENT, true);
        t.setPadding(Ui.dp(plugin, 4), 0, Ui.dp(plugin, 4), 0);
        bar.addView(t, Ui.weight(1));

        ImageButton copy = new ImageButton(plugin);
        copy.setImageDrawable(plugin.getResources().getDrawable(R.drawable.lss_ic_copy));
        copy.setBackgroundColor(0x00000000);
        copy.setContentDescription("Copy logs");
        int s = Ui.dp(plugin, 48);
        bar.addView(copy, new LinearLayout.LayoutParams(s, s));
        copy.setOnClickListener(v -> copy());
        root.addView(bar, Ui.matchWrap());

        list = new ListView(plugin);
        list.setTranscriptMode(AbsListView.TRANSCRIPT_MODE_NORMAL);
        list.setDividerHeight(0);
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        rebuild();
        log.addListener(this);
    }

    public View view() {
        return root;
    }

    public void dispose() {
        log.removeListener(this);
    }

    @Override
    public void onLog(LssLogger.Entry e) {
        if (e == null) {
            rebuild();
            return;
        }
        shown.add(e);
        if (shown.size() > MAX_SHOWN)
            shown.remove(0);
        adapter.notifyDataSetChanged();
    }

    private void rebuild() {
        shown.clear();
        shown.addAll(log.snapshot());
        adapter.notifyDataSetChanged();
        if (!shown.isEmpty())
            list.setSelection(shown.size() - 1);
    }

    private void copy() {
        StringBuilder sb = new StringBuilder();
        for (LssLogger.Entry e : shown)
            sb.append(e.format()).append('\n');
        try {
            ClipboardManager cm = (ClipboardManager) atak.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("LSS logs", sb.toString()));
                Toast.makeText(atak, shown.size() + " log lines copied", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(atak, "Copy failed", Toast.LENGTH_SHORT).show();
        }
    }

    private class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            TextView t = convert instanceof TextView ? (TextView) convert : new TextView(plugin);
            LssLogger.Entry e = shown.get(position);
            t.setText(e.format());
            t.setTextColor(Ui.color(e.level));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            // same font and size as the card names (e.g. CALLSIGN)
            t.setTypeface(Typeface.DEFAULT);
            t.setPadding(Ui.dp(plugin, 2), Ui.dp(plugin, 1), Ui.dp(plugin, 2), Ui.dp(plugin, 1));
            return t;
        }
    }
}
