package ojiuro.mobile;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

import ojiuro.I18n;

/**
 * The guided game's tips: a card above the board, one at a time, each shown once.
 * The same moments and wording as the desktop tutorial.
 */
final class Tutorial {
    final LinearLayout card;
    private final TextView text;
    private final Button gotIt;
    private final Set<String> shown = new HashSet<>();
    private final ArrayDeque<Object[]> waiting = new ArrayDeque<>();
    private Runnable after;
    private boolean showing;

    Tutorial(Activity a, LinearLayout column) {
        card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xFF2C3E50);
        back.setCornerRadius(Ui.dp(a, 12));
        back.setStroke(Ui.dp(a, 2), 0xFFF1C40F);
        card.setBackground(back);
        int pad = Ui.dp(a, 12);
        card.setPadding(pad, pad, pad, pad);
        card.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        text = Ui.text(a, card, "", 15);
        gotIt = new Button(a);
        gotIt.setText(I18n.t("tutorial.gotIt"));
        gotIt.setOnClickListener(v -> close());
        card.addView(gotIt);
        card.setVisibility(View.GONE);
        column.addView(card);
    }

    void tip(String id, String message, Runnable then) {
        if (!shown.add(id)) {
            if (then != null) then.run();
            return;
        }
        if (showing) waiting.add(new Object[] {message, then});
        else display(message, then);
    }

    private void display(String message, Runnable then) {
        showing = true;
        after = then;
        text.setText(message);
        card.setVisibility(View.VISIBLE);
    }

    private void close() {
        Runnable then = after;
        after = null;
        showing = false;
        card.setVisibility(View.GONE);
        if (then != null) then.run();
        if (!showing && !waiting.isEmpty()) {
            Object[] next = waiting.poll();
            display((String) next[0], (Runnable) next[1]);
        }
    }

    /** Ends the lesson; the next one starts from the beginning. */
    void reset() {
        waiting.clear();
        shown.clear();
        after = null;
        showing = false;
        card.setVisibility(View.GONE);
    }
}
