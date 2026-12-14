package com.lizdeika.atak.lss.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.lizdeika.atak.lss.log.LssCardHistory;
import com.lizdeika.atak.lss.log.LssLogger;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Execution history of one card (FR-18), newest first. */
public final class HistoryView {

    private HistoryView() {
    }

    public static View build(Context c, LssCardHistory cards, String card) {
        ScrollView sv = new ScrollView(c);
        LinearLayout l = Ui.column(c);
        l.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 8), Ui.dp(c, 8));
        sv.addView(l);

        LssCardHistory.Status st = cards.status(card);
        l.addView(Ui.title(c, card + " – " + st.name()));
        String last = cards.lastResult(card);
        if (!last.isEmpty())
            l.addView(Ui.text(c, last, Ui.color(st), false));

        List<LssCardHistory.Op> ops = cards.history(card);
        if (ops.isEmpty()) {
            l.addView(Ui.text(c, "No operations yet.", Ui.DIM, false));
            return sv;
        }
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        for (int i = ops.size() - 1; i >= 0; i--) {
            LssCardHistory.Op op = ops.get(i);
            LinearLayout box = Ui.column(c);
            box.setBackgroundColor(Ui.PANEL);
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.topMargin = Ui.dp(c, 6);
            box.setPadding(Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 6));
            box.addView(Ui.text(c, op.name, Ui.TEXT, true));
            TextView res = Ui.text(c, op.result.name(), Ui.color(op.result), true);
            box.addView(res);
            String times = day.format(new Date(op.start)) + "  start " + LssLogger.timeFormat(op.start)
                    + (op.end > 0 ? "  end " + LssLogger.timeFormat(op.end)
                            + "  (" + ((op.end - op.start) / 1000.0) + " s)" : "");
            box.addView(Ui.text(c, times, Ui.DIM, false));
            if (op.detail != null && !op.detail.isEmpty())
                box.addView(Ui.text(c, op.detail,
                        op.result == LssCardHistory.Status.FAILED ? Ui.RED : Ui.DIM, false));
            l.addView(box, lp);
        }
        return sv;
    }
}
