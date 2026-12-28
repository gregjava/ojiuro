package ojiuro.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Small helpers so that screens can be built in plain Java. */
final class Ui {
    static final int BACKGROUND = Color.rgb(44, 62, 80);

    private Ui() {}

    static int dp(View v, int n) {
        return Math.round(n * v.getResources().getDisplayMetrics().density);
    }

    static int dp(Activity a, int n) {
        return Math.round(n * a.getResources().getDisplayMetrics().density);
    }

    /** The standard page: a scrolling column on the dark background. */
    static LinearLayout page(Activity a) {
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(a, 8);
        column.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(a);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        scroll.addView(column);
        a.setContentView(scroll);
        return column;
    }

    static boolean landscape(Activity a) {
        return a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    /** A column to build a game screen into, in upright order; arrange() then lays it out. */
    static LinearLayout column(Activity a) {
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    static List<View> children(LinearLayout column) {
        List<View> views = new ArrayList<>();
        for (int i = 0; i < column.getChildCount(); i++) views.add(column.getChildAt(i));
        return views;
    }

    /**
     * Upright: everything in one scrolling column. On its side: the board takes the height of
     * the screen on the left and everything else goes in a panel on the right.
     * The views are moved, not remade, so a turn being played carries on through a rotation.
     */
    static View arrange(Activity a, List<View> views, BoardView board) {
        for (View v : views) {
            if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        }
        LinearLayout column = column(a);
        int pad = dp(a, 8);
        column.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.addView(column);
        if (!landscape(a)) {
            for (View v : views) add(column, v);
            return scroll;
        }
        LinearLayout side = new LinearLayout(a);
        side.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
        wide.setMargins(pad, pad, 0, pad);
        side.addView(board, wide);
        for (View v : views) if (v != board) add(column, v);
        int screen = a.getResources().getDisplayMetrics().widthPixels;
        int width = Math.max(dp(a, 180), Math.min(dp(a, 300), Math.round(screen * 0.30f)));
        side.addView(scroll, new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.MATCH_PARENT));
        return side;
    }

    private static void add(LinearLayout column, View v) {
        column.addView(v, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    /** Shows an arranged screen that has no drawer. */
    static void show(Activity a, View screen) {
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(BACKGROUND);
        root.setFitsSystemWindows(true);
        root.addView(screen);
        a.setContentView(root);
    }

    static TextView text(Activity a, LinearLayout parent, String value, int sp) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(0, dp(a, 4), 0, dp(a, 4));
        parent.addView(t);
        return t;
    }

    static TextView heading(Activity a, LinearLayout parent, String value) {
        TextView t = text(a, parent, value, 18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static LinearLayout row(Activity a, LinearLayout parent) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER);
        parent.addView(r);
        return r;
    }

    /** A button that shares its row equally with its neighbours. */
    static Button button(Activity a, LinearLayout row, String label, Runnable action) {
        Button b = new Button(a);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        boolean horizontal = row.getOrientation() == LinearLayout.HORIZONTAL;
        row.addView(b, horizontal
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
        return b;
    }

    static EditText field(Activity a, LinearLayout parent, String hint, boolean secret) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(secret ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        parent.addView(e);
        return e;
    }

    static Spinner spinner(Activity a, LinearLayout parent, List<String> items, int selected) {
        Spinner s = new Spinner(a);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(adapter);
        s.setSelection(Math.max(0, selected));
        parent.addView(s);
        return s;
    }

    static void message(Activity a, String title, String body) {
        if (a.isFinishing()) return;
        new AlertDialog.Builder(a).setTitle(title).setMessage(body)
                .setPositiveButton(android.R.string.ok, null).show();
    }
}
