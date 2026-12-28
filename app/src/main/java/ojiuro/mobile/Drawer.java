package ojiuro.mobile;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * A navigation drawer that slides in from the left. Written here so that the app
 * needs no extra libraries. Opens with the menu button or a swipe from the edge.
 */
final class Drawer extends FrameLayout {
    private final Activity activity;
    private final View shade;
    private final ScrollView panel;
    private final LinearLayout items;
    private boolean open;
    private float downX, downY;

    Drawer(Activity a) {
        super(a);
        activity = a;
        setBackgroundColor(Ui.BACKGROUND);
        setFitsSystemWindows(true);

        shade = new View(a);
        shade.setBackgroundColor(0x99000000);
        shade.setVisibility(GONE);
        shade.setOnClickListener(v -> close());
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        items = new LinearLayout(a);
        items.setOrientation(LinearLayout.VERTICAL);
        panel = new ScrollView(a);
        panel.setBackgroundColor(Color.WHITE);
        panel.setFillViewport(true);
        panel.setClickable(true);                 // touches on it must not reach the board
        panel.setElevation(Ui.dp(a, 16));
        panel.addView(items);
        panel.setVisibility(GONE);
        int width = Math.min(Ui.dp(a, 280), (int) (a.getResources().getDisplayMetrics().widthPixels * 0.82f));
        addView(panel, new LayoutParams(width, LayoutParams.MATCH_PARENT, Gravity.START));

        TextView title = line("Ojiuro", 22);
        title.setTextColor(Color.WHITE);
        title.setBackgroundColor(Ui.BACKGROUND);
        title.setTypeface(Typeface.DEFAULT_BOLD);
    }

    /** The screen behind the drawer. Call again to replace it, for example after rotation. */
    void setContent(View content) {
        if (getChildCount() > 2) removeViewAt(0);
        addView(content, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    private TextView line(String label, int sp) {
        TextView t = new TextView(activity);
        t.setText(label);
        t.setTextSize(sp);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(Ui.dp(activity, 48));
        t.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 6), Ui.dp(activity, 20), Ui.dp(activity, 6));
        items.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return t;
    }

    TextView add(String label, Runnable action) {
        TextView t = line(label, 16);
        t.setTextColor(0xFF1B2733);
        TypedValue ripple = new TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        t.setBackgroundResource(ripple.resourceId);
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(v -> {
            close();
            action.run();
        });
        return t;
    }

    void divider() {
        View line = new View(activity);
        line.setBackgroundColor(0x22000000);
        items.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, Ui.dp(activity, 1))));
    }

    static void enable(TextView item, boolean on) {
        item.setEnabled(on);
        item.setAlpha(on ? 1f : 0.35f);
    }

    boolean isOpen() { return open; }

    void open() {
        if (open) return;
        open = true;
        shade.setVisibility(VISIBLE);
        shade.setAlpha(0f);
        shade.animate().alpha(1f).setDuration(180).withEndAction(null);
        panel.setVisibility(VISIBLE);
        panel.setTranslationX(-panel.getLayoutParams().width);
        panel.animate().translationX(0).setDuration(180).withEndAction(null);
        panel.scrollTo(0, 0);
    }

    void close() {
        if (!open) return;
        open = false;
        shade.animate().alpha(0f).setDuration(150).withEndAction(() -> {
            if (!open) shade.setVisibility(GONE);
        });
        panel.animate().translationX(-panel.getLayoutParams().width).setDuration(150).withEndAction(() -> {
            if (!open) panel.setVisibility(GONE);
        });
    }

    // ---- swiping: from the left edge to open, leftwards to close

    private boolean swiped(MotionEvent e) {
        float dx = e.getX() - downX, dy = Math.abs(e.getY() - downY);
        if (Math.abs(dx) < Ui.dp(activity, 40) || Math.abs(dx) < dy * 1.5f) return false;
        if (!open && dx > 0 && downX < getPaddingLeft() + Ui.dp(activity, 32)) { open(); return true; }
        if (open && dx < 0) { close(); return true; }
        return false;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            return false;
        }
        return e.getActionMasked() == MotionEvent.ACTION_MOVE && swiped(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            return downX < getPaddingLeft() + Ui.dp(activity, 32);
        }
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) swiped(e);
        return true;
    }
}
