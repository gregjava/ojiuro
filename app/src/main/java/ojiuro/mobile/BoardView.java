package ojiuro.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import ojiuro.Board;
import ojiuro.Game;
import ojiuro.I18n;
import ojiuro.Player;
import ojiuro.UserPrefs;

/**
 * The board, laid out as on the desktop: pots 11 to 6 along the top and 0 to 5 along the bottom.
 * Also plays back the events of a turn.
 */
public class BoardView extends View {
    public interface PotListener {
        void onTap(int pot);
        default void onLongPress(int pot) {}
    }

    private static final int[] COLOURS = {0xFF3498DB, 0xFFE74C3C, 0xFF2ECC71, 0xFF9B59B6};
    private static final int[] ACCESSIBLE = {0xFFD55E00, 0xFF0072B2, 0xFF009E73, 0xFFCC79A7};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final RectF[] pots = new RectF[12];
    private final int[] seeds = new int[12];
    private final int[] owner = new int[12];
    private String[] names = {"", ""};
    private PotListener listener;

    private int lastDrop = -1, previewEnd = -1, suggested = -1, hand = 0;
    private final List<Integer> captured = new ArrayList<>();
    private final List<Integer> offered = new ArrayList<>();       // tutorial: pots that can be played
    private int focused = -1;                                      // screen reader
    private String note = "";
    private int generation;           // a new position cancels any playback in progress
    private boolean animating;

    public BoardView(Context context) {
        super(context);
        for (int i = 0; i < 12; i++) pots[i] = new RectF();
        GestureDetector gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                int pot = potAt(e.getX(), e.getY());
                if (pot >= 0 && listener != null) { performClick(); listener.onTap(pot); }
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                int pot = potAt(e.getX(), e.getY());
                if (pot >= 0 && listener != null) listener.onLongPress(pot);
            }
        });
        setOnTouchListener((v, e) -> gestures.onTouchEvent(e));
    }

    public void setPotListener(PotListener l) { listener = l; }

    public boolean isAnimating() { return animating; }

    private int potAt(float x, float y) {
        for (int i = 0; i < 12; i++) if (pots[i].contains(x, y)) return i;
        return -1;
    }

    /** Shows the game's position, stopping any playback. */
    public void show(Game game) {
        generation++;
        animating = false;
        Board board = game.getBoard();
        List<Player> players = game.getPlayers();
        names = new String[players.size()];
        for (int i = 0; i < names.length; i++) names[i] = players.get(i).getName();
        for (int i = 0; i < 12; i++) {
            seeds[i] = board.getPot(i).getSeeds();
            for (int p = 0; p < players.size(); p++) if (players.get(p).ownsPot(i)) owner[i] = p;
        }
        hand = 0;
        lastDrop = -1;
        clearMarks();
    }

    public void clearMarks() {
        previewEnd = -1;
        suggested = -1;
        captured.clear();
        offered.clear();
        note = "";
        invalidate();
    }

    public void offer(List<Integer> choices) {
        offered.clear();
        offered.addAll(choices);
        invalidate();
    }

    public void preview(int endPot, Set<Integer> capturePots, String text) {
        previewEnd = endPot;
        captured.clear();
        captured.addAll(capturePots);
        note = text;
        invalidate();
    }

    public void suggest(int pot) {
        suggested = pot;
        invalidate();
    }

    public int[] shownSeeds() { return seeds.clone(); }

    /**
     * Plays a turn's events over the position now shown.
     * onEvent is told the index of each event as it is shown; done runs after the last one.
     */
    public void play(List<Game.SowEvent> events, int delayMs, java.util.function.IntConsumer onEvent, Runnable done) {
        clearMarks();
        final int mine = ++generation;
        animating = true;
        handler.post(new Runnable() {
            int next = 0;

            @Override public void run() {
                if (mine != generation) return;
                if (next >= events.size()) {
                    animating = false;
                    hand = 0;
                    lastDrop = -1;
                    captured.clear();
                    invalidate();
                    done.run();
                    return;
                }
                Game.SowEvent e = events.get(next);
                if (e.type == Game.SowEvent.Type.PICKUP) {
                    hand = e.seedCount;
                    seeds[e.potIndex] = 0;
                    captured.clear();
                    Sounds.play("pickup");
                } else if (e.type == Game.SowEvent.Type.DROP) {
                    hand = Math.max(0, hand - 1);
                    seeds[e.potIndex] = e.seedCount;
                    lastDrop = e.potIndex;
                    captured.clear();
                    Sounds.play("drop");
                } else {
                    // seeds taken from a pot, or from the hand when the last eight are cleared
                    if (seeds[e.potIndex] >= e.seedCount) seeds[e.potIndex] -= e.seedCount;
                    else hand = 0;
                    captured.add(e.potIndex);
                    Sounds.play("capture");
                }
                onEvent.accept(next);
                next++;
                invalidate();
                handler.postDelayed(this, delayMs);
            }
        });
    }

    // ---- screen readers: each pot is read out, and can be played, on its own

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() {
            @Override
            public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                if (id == View.NO_ID) {
                    AccessibilityNodeInfo host = AccessibilityNodeInfo.obtain(BoardView.this);
                    onInitializeAccessibilityNodeInfo(host);
                    for (int i = 0; i < 12; i++) host.addChild(BoardView.this, i);
                    return host;
                }
                if (id < 0 || id >= 12) return null;
                AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain(BoardView.this, id);
                node.setPackageName(getContext().getPackageName());
                node.setClassName("android.widget.Button");
                node.setParent(BoardView.this);
                node.setContentDescription(names[owner[id] % names.length] + ", " + id + ": "
                        + seeds[id] + " " + I18n.t("unit.seeds"));
                Rect inView = new Rect();
                pots[id].round(inView);
                node.setBoundsInParent(inView);
                int[] corner = new int[2];
                getLocationOnScreen(corner);
                inView.offset(corner[0], corner[1]);
                node.setBoundsInScreen(inView);
                node.setVisibleToUser(true);
                node.setEnabled(true);
                if (listener != null) {
                    node.setClickable(true);
                    node.addAction(AccessibilityNodeInfo.ACTION_CLICK);
                    node.addAction(AccessibilityNodeInfo.ACTION_LONG_CLICK);
                }
                node.addAction(focused == id ? AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                        : AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
                node.setAccessibilityFocused(focused == id);
                return node;
            }

            @Override
            public boolean performAction(int id, int action, Bundle arguments) {
                if (id == View.NO_ID) return BoardView.this.performAccessibilityAction(action, arguments);
                if (id < 0 || id >= 12) return false;
                if (action == AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) {
                    focused = id;
                    tell(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
                } else if (action == AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS) {
                    focused = -1;
                    tell(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
                } else if (action == AccessibilityNodeInfo.ACTION_CLICK && listener != null) {
                    listener.onTap(id);
                } else if (action == AccessibilityNodeInfo.ACTION_LONG_CLICK && listener != null) {
                    listener.onLongPress(id);
                } else {
                    return false;
                }
                return true;
            }
        };
    }

    private void tell(int pot, int type) {
        if (getParent() == null) return;
        AccessibilityEvent event = AccessibilityEvent.obtain(type);
        event.setPackageName(getContext().getPackageName());
        event.setClassName("android.widget.Button");
        event.setSource(this, pot);
        event.setContentDescription(names[owner[pot] % names.length] + ", " + pot + ": " + seeds[pot]);
        getParent().requestSendAccessibilityEvent(this, event);
    }

    /** Explore-by-touch: say which pot is under the finger. */
    @Override
    public boolean onHoverEvent(MotionEvent e) {
        AccessibilityManager manager = (AccessibilityManager)
                getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (manager == null || !manager.isTouchExplorationEnabled()) return super.onHoverEvent(e);
        int pot = potAt(e.getX(), e.getY());
        if (pot >= 0 && e.getActionMasked() != MotionEvent.ACTION_HOVER_EXIT) {
            tell(pot, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
        }
        return true;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float cell = width / 6f;
        if (MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY) {     // on its side: fill the height
            setMeasuredDimension(width, MeasureSpec.getSize(heightSpec));
            return;
        }
        float screen = getResources().getDisplayMetrics().heightPixels;
        cell = Math.min(cell, screen * 0.22f);                 // keep room for the buttons in landscape
        setMeasuredDimension(width, Math.round(cell * 2 + dp(84)));
    }

    private float dp(float n) { return n * getResources().getDisplayMetrics().density; }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth(), height = getHeight();
        float cell = Math.min(width / 6f, (height - dp(84)) / 2f);
        float left = (width - cell * 6) / 2;
        int[] colours = UserPrefs.getBoolean("accessiblePalette", true) ? ACCESSIBLE : COLOURS;

        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF7D4A21);
        canvas.drawRoundRect(new RectF(0, 0, width, height), dp(14), dp(14), paint);

        float top = dp(22), bottom = height - dp(22) - cell;
        for (int column = 0; column < 6; column++) {
            place(11 - column, left + column * cell, top, cell);
            place(column, left + column * cell, bottom, cell);
        }
        for (int i = 0; i < 12; i++) drawPot(canvas, i, colours[owner[i] % 4]);

        label(canvas, rowNames(6, 12), width / 2, dp(16), dp(13), Color.WHITE);
        label(canvas, rowNames(0, 6), width / 2, height - dp(7), dp(13), Color.WHITE);
        String middle = animating && hand > 0 ? "✋ " + hand : note;
        float y = (top + cell + bottom) / 2 + dp(5);
        drawFitted(canvas, middle, width / 2, y, width - dp(12));
    }

    private String rowNames(int from, int to) {
        List<String> found = new ArrayList<>();
        for (int i = from; i < to; i++) {
            String n = names[owner[i] % names.length];
            if (!found.contains(n)) found.add(n);
        }
        StringBuilder out = new StringBuilder();
        for (String n : found) out.append(out.length() == 0 ? "" : "  ·  ").append(n);
        return out.toString();
    }

    private void place(int pot, float x, float y, float cell) {
        float margin = cell * 0.05f;
        pots[pot].set(x + margin, y + margin, x + cell - margin, y + cell - margin);
    }

    private void drawPot(Canvas canvas, int i, int colour) {
        RectF r = pots[i];
        float cx = r.centerX(), cy = r.centerY(), radius = r.width() / 2;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(cx, cy, radius, 0xFF3B2008, 0xFF8A5427, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3));
        paint.setColor(colour);
        canvas.drawCircle(cx, cy, radius - dp(1.5f), paint);

        int ring = captured.contains(i) ? Color.RED : i == lastDrop || i == previewEnd ? Color.YELLOW
                : i == suggested ? Color.CYAN : offered.contains(i) ? Color.YELLOW : 0;
        if (ring != 0) {
            paint.setColor(ring);
            paint.setStrokeWidth(dp(4));
            canvas.drawCircle(cx, cy, radius + dp(0.5f), paint);
        }

        // the seeds, in a spiral from the middle so that any number stays inside the pot
        paint.setStyle(Paint.Style.FILL);
        float size = Math.min(radius / 7f, radius * 0.75f / (float) Math.sqrt(Math.max(1, seeds[i])));
        for (int s = 0; s < seeds[i]; s++) {
            double angle = s * 2.39996;
            float distance = (float) (radius * 0.68 * Math.sqrt((s + 0.5) / Math.max(8, seeds[i])));
            paint.setColor(0xFFE3D3AC);
            canvas.drawCircle(cx + distance * (float) Math.cos(angle), cy + distance * (float) Math.sin(angle),
                    size, paint);
        }
        paint.setColor(0xCC000000);
        canvas.drawCircle(cx, cy + radius * 0.62f, radius * 0.24f, paint);
        label(canvas, String.valueOf(seeds[i]), cx, cy + radius * 0.62f + radius * 0.11f, radius * 0.32f, Color.WHITE);
        label(canvas, String.valueOf(i), cx, cy - radius * 0.62f, radius * 0.2f, 0xAAFFFFFF);
    }

    private void label(Canvas canvas, String text, float x, float y, float size, int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        paint.setTextSize(size);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, x, y, paint);
    }

    private void drawFitted(Canvas canvas, String text, float x, float y, float width) {
        paint.setTextSize(dp(14));
        float needed = paint.measureText(text);
        label(canvas, text, x, y, needed > width ? dp(14) * width / needed : dp(14), 0xFFFFF3C4);
    }
}
