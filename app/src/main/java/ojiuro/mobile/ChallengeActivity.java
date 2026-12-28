package ojiuro.mobile;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import net.AccountClient;
import ojiuro.AccountStore;
import ojiuro.DailyPuzzle;
import ojiuro.Game;
import ojiuro.GameState;
import ojiuro.I18n;
import ojiuro.UserPrefs;
import ojiuro.WeeklyChallenge;

/** The daily puzzle (extra "kind" = daily) and the weekly challenge (weekly). */
public class ChallengeActivity extends Activity {
    private static final int MAX_TRIES = 3;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private BoardView board;
    private List<View> views;
    private TextView title, status, extra;

    // daily
    private LocalDate date;
    private DailyPuzzle puzzle;
    private final List<DailyPuzzle.Grade> attempts = new ArrayList<>();

    // weekly
    private long week;
    private Game game;
    private final List<Integer> moves = new ArrayList<>();
    private int turns, score;
    private boolean finished = true;
    private Button submit;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        boolean daily = "daily".equals(getIntent().getStringExtra("kind"));
        LinearLayout page = Ui.column(this);
        title = Ui.heading(this, page, "");
        status = Ui.text(this, page, "", 15);
        board = new BoardView(this);
        page.addView(board);
        if (daily) buildDaily(page);
        else buildWeekly(page);
        views = Ui.children(page);
        Ui.show(this, Ui.arrange(this, views, board));
    }

    @Override
    public void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        Ui.show(this, Ui.arrange(this, views, board));
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        game = null;
        super.onDestroy();
    }

    // ---------------------------------------------------------------- daily puzzle

    private void buildDaily(LinearLayout page) {
        LinearLayout nav = Ui.row(this, page);
        Ui.button(this, nav, I18n.t("puzzle.prev"), () -> {
            if (date.isAfter(DailyPuzzle.EPOCH)) load(date.minusDays(1));
        });
        Ui.button(this, nav, I18n.t("puzzle.share"), () -> {
            if (attempts.isEmpty()) return;
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, puzzle.shareText(attempts)), I18n.t("puzzle.share")));
        });
        Ui.button(this, nav, I18n.t("puzzle.next"), () -> {
            if (date.isBefore(LocalDate.now())) load(date.plusDays(1));
        });
        extra = Ui.text(this, page, "", 14);
        board.setPotListener(this::guess);
        load(LocalDate.now());
    }

    private void load(LocalDate day) {
        date = day;
        title.setText("…");
        status.setText("");
        puzzle = null;
        new Thread(() -> {
            DailyPuzzle made = DailyPuzzle.forDate(day);       // takes a moment
            handler.post(() -> {
                if (!day.equals(date)) return;
                puzzle = made;
                attempts.clear();
                for (String saved : UserPrefs.get("puzzle." + day, "").split(",")) {
                    for (DailyPuzzle.Grade g : DailyPuzzle.Grade.values()) if (g.name().equals(saved)) attempts.add(g);
                }
                Game position = new Game(2, new boolean[] {false, false}, new String[] {"medium", "medium"});
                int[] seeds = puzzle.seeds();
                for (int i = 0; i < 12; i++) position.getBoard().getPot(i).setSeeds(seeds[i]);
                board.show(position);
                title.setText(I18n.t("puzzle.title", puzzle.number()));
                status.setText(done() ? verdict() : I18n.t("puzzle.prompt", MAX_TRIES));
                streak();
            });
        }).start();
    }

    private boolean done() {
        return attempts.contains(DailyPuzzle.Grade.PERFECT) || attempts.size() >= MAX_TRIES;
    }

    private String verdict() {
        return attempts.contains(DailyPuzzle.Grade.PERFECT) ? I18n.t("puzzle.perfect")
                : I18n.t("puzzle.reveal", puzzle.bestMove());
    }

    private void streak() {
        extra.setText(I18n.t("puzzle.streak", DailyPuzzle.streak(LocalDate.now(),
                d -> UserPrefs.get("puzzle." + d, "").contains(DailyPuzzle.Grade.PERFECT.name()))));
    }

    private void guess(int pot) {
        if (puzzle == null || done()) return;
        DailyPuzzle.Grade grade = puzzle.grade(pot);
        if (grade == null) {
            status.setText(I18n.t("puzzle.invalid"));
            Sounds.play("error");
            return;
        }
        attempts.add(grade);
        StringBuilder saved = new StringBuilder();
        for (DailyPuzzle.Grade a : attempts) saved.append(saved.length() == 0 ? "" : ",").append(a.name());
        UserPrefs.set("puzzle." + date, saved.toString());
        board.suggest(pot);
        if (grade == DailyPuzzle.Grade.PERFECT) Sounds.play("victory");
        status.setText(done() ? verdict() : I18n.t(grade == DailyPuzzle.Grade.GOOD ? "puzzle.good" : "puzzle.miss",
                MAX_TRIES - attempts.size()));
        streak();
    }

    // ---------------------------------------------------------------- weekly challenge

    private void buildWeekly(LinearLayout page) {
        week = WeeklyChallenge.week(System.currentTimeMillis());
        title.setText(I18n.t("weekly.title", week));
        status.setText(I18n.t("weekly.clickStart"));
        LinearLayout actions = Ui.row(this, page);
        Ui.button(this, actions, I18n.t("weekly.start"), this::startWeekly);
        submit = Ui.button(this, actions, I18n.t("weekly.submit"), this::submit);
        submit.setEnabled(false);
        extra = Ui.text(this, page, "", 14);
        board.setPotListener(this::weeklyMove);
        game = fresh();
        board.show(game);
        leaderboard();
    }

    private Game fresh() {
        Game g = new Game(2, new boolean[] {false, true}, new String[] {"medium", "medium"});
        g.setTutorialMode(true);              // no statistics or AI tuning from a challenge
        int[] seeds = WeeklyChallenge.position(week);
        for (int i = 0; i < 12; i++) g.getBoard().getPot(i).setSeeds(seeds[i]);
        g.getPlayers().get(0).setName(I18n.t("player.n", 1));
        g.getPlayers().get(1).setName(I18n.t("player.ai", 2));
        return g;
    }

    private void startWeekly() {
        if (!finished) return;
        game = fresh();
        moves.clear();
        turns = 0;
        finished = false;
        submit.setEnabled(false);
        board.show(game);
        status.setText(I18n.t("weekly.yourTurn"));
    }

    private void weeklyMove(int pot) {
        if (finished || board.isAnimating() || game.isAITurn()) return;
        if (!game.canMove(pot)) { Sounds.play("error"); return; }
        moves.add(pot);
        animate(pot);
    }

    private void animate(int pot) {
        final Game playing = game;
        board.show(playing);
        Game.TurnResult result = playing.processTurnLogic(pot);
        turns++;
        board.play(result.events, MainActivity.delay(), i -> {}, () -> {
            if (playing == game) nextTurn();
        });
    }

    private void nextTurn() {
        board.show(game);
        if (game.isEndOfRound() || turns >= WeeklyChallenge.MAX_TURNS) {
            finished = true;
            Sounds.play("roundend");
            score = game.getPlayers().get(0).getCapturedSeeds();
            status.setText(I18n.t("weekly.challengeOver", score));
            submit.setEnabled(true);
            return;
        }
        for (int i = 0; i < game.getNumPlayers(); i++) {
            game.switchPlayer();
            if (game.hasValidMoves(game.getCurrentPlayer())) break;
        }
        if (!game.isAITurn()) return;
        final Game searched = game;
        // Not the everyday AI: this one always answers the same way, so the server can repeat it
        final GameState position = new GameState(game.getBoard(), game.getPlayers(), game.getCurrentPlayer());
        new Thread(() -> {
            int move = WeeklyChallenge.aiMove(position);
            handler.postDelayed(() -> {
                if (searched == game && move >= 0) animate(move);
            }, 400);
        }).start();
    }

    private void submit() {
        String auth = AccountStore.authToken();
        if (auth.isEmpty()) { status.setText(I18n.t("weekly.loginRequired")); return; }
        submit.setEnabled(false);
        status.setText(I18n.t("weekly.submitting"));
        final List<Integer> played = new ArrayList<>(moves);
        final int result = score;
        new Thread(() -> {
            String message = AccountClient.weeklySubmit(auth, week, played, result);
            handler.post(() -> {
                status.setText(message != null && !message.isEmpty() ? message : I18n.t("weekly.submitted"));
                leaderboard();
            });
        }).start();
    }

    private void leaderboard() {
        extra.setText(I18n.t("weekly.loading"));
        new Thread(() -> {
            List<AccountClient.WeeklyEntry> rows = AccountClient.weeklyBoard();
            handler.post(() -> {
                if (rows == null || rows.isEmpty()) { extra.setText(I18n.t("weekly.noScores")); return; }
                StringBuilder text = new StringBuilder(I18n.t("weekly.champion", rows.get(0).name, rows.get(0).bestScore));
                text.append("\n\n").append(I18n.t("weekly.leaderboard")).append('\n');
                int rank = 1;
                for (AccountClient.WeeklyEntry e : rows) {
                    text.append(rank++).append(". ").append(e.name).append("  ").append(e.bestScore)
                        .append(' ').append(I18n.t("unit.seeds")).append('\n');
                }
                extra.setText(text.toString());
            });
        }).start();
    }
}
