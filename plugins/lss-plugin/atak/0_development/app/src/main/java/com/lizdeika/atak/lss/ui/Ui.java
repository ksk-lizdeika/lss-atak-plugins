package com.lizdeika.atak.lss.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lizdeika.atak.lss.files.DownloadedFile;
import com.lizdeika.atak.lss.log.LssCardHistory;
import com.lizdeika.atak.lss.log.LssLogger;

/** Small helpers for programmatic views (14sp minimum text, 48dp touch targets). */
public final class Ui {

    public static final int TEXT = Color.WHITE;
    public static final int DIM = 0xFFB0B6BC;
    public static final int ACCENT = 0xFF4FC3F7;
    public static final int GREEN = 0xFF66BB6A;
    public static final int AMBER = 0xFFFFCA28;
    public static final int RED = 0xFFEF5350;
    public static final int GREY = 0xFF9E9E9E;
    public static final int PANEL = 0xFF2C3035;

    private Ui() {
    }

    public static int dp(Context c, float dp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                c.getResources().getDisplayMetrics()));
    }

    public static TextView text(Context c, String s, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        if (bold)
            t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static TextView title(Context c, String s) {
        TextView t = text(c, s, ACCENT, true);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setPadding(0, dp(c, 8), 0, dp(c, 4));
        return t;
    }

    public static Button button(Context c, String s) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(true);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setMinHeight(dp(c, 48));
        b.setMinimumHeight(dp(c, 48));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        return b;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, w);
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    public static int color(LssCardHistory.Status s) {
        switch (s) {
            case RUNNING:
                return ACCENT;
            case SUCCESS:
                return GREEN;
            case FAILED:
                return RED;
            case DISABLED:
                return 0xFF616161;
            default:
                return GREY;
        }
    }

    public static int color(LssLogger.Level l) {
        switch (l) {
            case SUCCESS:
                return GREEN;
            case WARNING:
                return AMBER;
            case ERROR:
                return RED;
            default:
                return 0xFFE0E0E0;
        }
    }

    public static int color(DownloadedFile.Status s) {
        switch (s) {
            case IMPORTED:
                return GREEN;
            case PENDING:
            case EXTRACTED:
                return ACCENT;
            case UNSUPPORTED:
                return AMBER;
            default:
                return RED;
        }
    }

    /** Card background: border colour by status, lighter fill when pressed. */
    public static android.graphics.drawable.Drawable cardBackground(Context c,
            LssCardHistory.Status st) {
        int border;
        int width;
        switch (st) {
            case FAILED:
                border = RED;
                width = 3;
                break;
            case RUNNING:
                border = ACCENT;
                width = 3;
                break;
            default:
                border = 0xFF4A5058;
                width = 1;
        }
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        sl.addState(new int[] {android.R.attr.state_pressed}, shape(c, 0xFF3D5A73, border, width));
        sl.addState(new int[0], shape(c, PANEL, border, width));
        return sl;
    }

    private static android.graphics.drawable.GradientDrawable shape(Context c, int fill,
            int border, int widthDp) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(fill);
        g.setStroke(dp(c, widthDp), border);
        g.setCornerRadius(dp(c, 8));
        return g;
    }

    /**
     * Text-icon box in the card's colour. Marker cards get a tinted fill and a
     * thicker border so the affiliation colour is easy to see.
     */
    public static android.graphics.drawable.Drawable iconBox(Context c, int color,
            boolean strong) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(strong ? (color & 0x00FFFFFF) | 0x40000000 : 0x00000000);
        g.setStroke(dp(c, strong ? 3 : 2), color);
        g.setCornerRadius(dp(c, 4));
        return g;
    }

    public static String size(long b) {
        if (b < 1024)
            return b + " B";
        if (b < 1024 * 1024)
            return String.format(java.util.Locale.US, "%.1f KB", b / 1024.0);
        return String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0);
    }
}
