package ojiuro.mobile;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Build;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.view.KeyEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import ojiuro.Game;
import ojiuro.GameState;
import ojiuro.I18n;
import ojiuro.Player;
import ojiuro.PlayerProfile;
import ojiuro.ScoreAttribution;
import ojiuro.SeatModes;
import ojiuro.StoragePaths;
import ojiuro.UserPrefs;
import ojiuro.Version;

/** Games on this device. Opens with two players, you against the AI. */
public class MainActivity extends Activity implements Game.GameEventListener, BoardView.PotListener {
    static final String[] SPEEDS = {"speed.verySlow", "speed.slow", "speed.normal", "speed.fast", "speed.veryFast"};
    static final int[] DELAYS = {1000, 700, 500, 300, 100};     // as on desktop

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Game game;
    private BoardView board;
    private TextView status, scores, log, comment;
    private TextView undo, hint, replay;      // entries in the drawer
    private Tutorial tutorial;
    private boolean teaching;
    private Drawer drawer;
    private List<View> views;
    private boolean busy;             // a turn is being animated or the AI is thinking
    private int generation;           // raised when the game is replaced, so old work is dropped
    private final StringBuilder history = new StringBuilder();
    private AlertDialog open;
    private AlertDialog exitQuestion;

    static int delay() {
        int i = Arrays.asList(SPEEDS).indexOf(UserPrefs.get("mobile.speed", "speed.normal"));
        return DELAYS[i < 0 ? 2 : i];
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);     // the volume keys set the game's sound
        build();
        Game saved = autosave().exists() ? Game.loadGame(autosave().getPath()) : null;
        if (saved != null) {
            saved.reinitializeAfterLoad();
            adopt(saved);
            startTurn();
        } else {
            newGame(2, "PA", savedDifficulty(), null);
        }
    }

    private void build() {
        LinearLayout column = Ui.column(this);
        LinearLayout bar = Ui.row(this, column);
        Button menu = new Button(this);
        menu.setText("\u2630");
        menu.setTextSize(20);
        menu.setContentDescription("Menu");
        menu.setOnClickListener(v -> drawer.open());
        bar.addView(menu, new LinearLayout.LayoutParams(Ui.dp(this, 56), LinearLayout.LayoutParams.WRAP_CONTENT));
        status = Ui.heading(this, bar, "");
        status.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        tutorial = new Tutorial(this, column);
        scores = Ui.text(this, column, "", 15);
        scores.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        comment = Ui.text(this, column, "", 15);
        comment.setTextColor(0xFFFFD54F);
        comment.setMinLines(2);             // so the board does not jump as lines change
        comment.setVisibility(View.GONE);
        board = new BoardView(this);
        board.setPotListener(this);
        board.setKeepScreenOn(true);
        column.addView(board);
        log = Ui.text(this, column, "", 13);
        views = Ui.children(column);

        drawer = new Drawer(this);
        drawer.add(I18n.t("ui.newGame"), this::newGameDialog);
        drawer.add(I18n.t("ui.multiplayer"), () -> startActivity(new Intent(this, OnlineActivity.class)));
        undo = drawer.add(I18n.t("ui.undo"), this::undo);
        hint = drawer.add(I18n.t("ui.hint"), this::hint);
        replay = drawer.add(I18n.t("ui.replay"), this::replayDialog);
        drawer.divider();
        drawer.add(I18n.t("puzzle.button"), () -> open(ChallengeActivity.class, "daily"));
        drawer.add(I18n.t("weekly.button"), () -> open(ChallengeActivity.class, "weekly"));
        drawer.add(I18n.t("account.title"), () -> open(AccountActivity.class, ""));
        drawer.add(I18n.t("ui.stats"), this::stats);
        drawer.add(I18n.t("view.settings"), this::settings);
        drawer.divider();
        drawer.add(I18n.t("ui.tutorial"), this::startTutorial);
        drawer.add(I18n.t("ui.rules"), this::rules);
        drawer.add(I18n.t("menu.reportBug"), this::reportBug);
        drawer.add(I18n.t("menu.translationFix"), this::suggestTranslation);
        drawer.add(I18n.t("menu.privacy"), () -> send(new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://poseidon.org.uk/ojiuro-web/privacy.html")),
                "https://poseidon.org.uk/ojiuro-web/privacy.html"));
        drawer.divider();
        drawer.add(I18n.t("menu.exit"), this::confirmExit);
        drawer.setContent(Ui.arrange(this, views, board));
        setContentView(drawer);
    }

    @Override
    public void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        drawer.close();
        drawer.setContent(Ui.arrange(this, views, board));
    }

    @Override
    public void onBackPressed() {
        if (drawer.isOpen()) drawer.close();
        else confirmExit();
    }

    /** Its own dialog, so that answering No leaves any other dialog as it was. */
    private void confirmExit() {
        if (isFinishing() || (exitQuestion != null && exitQuestion.isShowing())) return;
        exitQuestion = new AlertDialog.Builder(this).setMessage(I18n.t("exit.confirm"))
                .setPositiveButton(I18n.t("ui.yes"), (d, w) -> exit())
                .setNegativeButton(I18n.t("ui.no"), null)
                .show();
    }

    private void exit() {
        generation++;                       // drop any AI move still being worked out
        if (board.isAnimating()) {
            // The move is already made but still being shown: pass the turn on before saving.
            board.show(game);
            if (!game.isEndOfRound()) passTurn();
        }
        save();
        Sounds.stop();
        finishAndRemoveTask();
    }

    private File autosave() {
        return StoragePaths.getFile("ojiuro_autosave_android.dat");
    }

    private String savedDifficulty() {
        String d = UserPrefs.get("mobile.difficulty", "medium");
        return Arrays.asList(PlayerProfile.TIERS).contains(d) ? d : "medium";
    }

    static String difficultyName(String tier) {
        return I18n.t("difficulty." + ("very easy".equals(tier) ? "veryEasy" : tier));
    }

    private void adopt(Game g) {
        generation++;
        busy = false;
        teaching = false;
        tutorial.reset();
        game = g;
        game.addEventListener(this);
        history.setLength(0);
        log.setText("");
        Commentary.clear(comment);
        board.show(game);
    }

    private void newGame(int count, String seats, String difficulty, String[] typedNames) {
        boolean[] ai = new boolean[count];
        String[] levels = new String[count];
        Arrays.fill(levels, difficulty);
        for (int i = 0; i < count; i++) ai[i] = seats.charAt(i) == 'A';
        Game g = new Game(count, ai, levels);
        g.setAIDifficulty(difficulty);
        List<Player> players = g.getPlayers();
        for (int i = 0; i < count; i++) {
            String typed = typedNames == null ? "" : typedNames[i].trim();
            players.get(i).setName(!ai[i] && !typed.isEmpty() ? typed
                    : I18n.t(ai[i] ? "player.ai" : "player.n", i + 1));
        }
        g.applyAiStrength();
        adopt(g);
        say(I18n.t("player.n", 1) + " – " + SeatModes.label(seats));
        if (seats.indexOf('A') >= 0) logAiLevel(g.getAiLevel());
        save();
        startTurn();
    }

    private void newGameDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        form.setPadding(pad, pad, pad, pad);
        caption(form, I18n.t("ui.players"));
        Spinner count = Ui.spinner(this, form, Arrays.asList("2", "3", "4"), 0);
        caption(form, I18n.t("ui.mode"));
        Spinner mode = Ui.spinner(this, form, new ArrayList<>(), 0);
        caption(form, I18n.t("ui.ai"));
        List<String> tiers = new ArrayList<>();
        for (String t : PlayerProfile.TIERS) tiers.add(difficultyName(t));
        Spinner level = Ui.spinner(this, form, tiers, Arrays.asList(PlayerProfile.TIERS).indexOf(savedDifficulty()));
        caption(form, I18n.t("ui.enterNames"));
        EditText[] names = new EditText[4];
        for (int i = 0; i < 4; i++) names[i] = Ui.field(this, form, I18n.t("player.n", i + 1), false);

        List<String> seatModes = new ArrayList<>();
        Runnable names4 = () -> {
            int n = count.getSelectedItemPosition() + 2;
            int m = Math.max(0, mode.getSelectedItemPosition());
            for (int i = 0; i < 4; i++) {
                boolean person = i < n && m < seatModes.size() && seatModes.get(m).charAt(i) == 'P';
                names[i].setVisibility(person ? View.VISIBLE : View.GONE);
            }
        };
        count.setOnItemSelectedListener(selected(() -> {
            seatModes.clear();
            seatModes.addAll(SeatModes.forCount(count.getSelectedItemPosition() + 2));
            List<String> labels = new ArrayList<>();
            for (String s : seatModes) labels.add(SeatModes.label(s));
            android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(this,
                    android.R.layout.simple_spinner_item, labels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            mode.setAdapter(adapter);
            names4.run();
        }));
        mode.setOnItemSelectedListener(selected(names4));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        show(new AlertDialog.Builder(this).setTitle(I18n.t("ui.newGame")).setView(scroll)
                .setPositiveButton(I18n.t("ui.startGame"), (d, w) -> {
                    int n = count.getSelectedItemPosition() + 2;
                    int m = mode.getSelectedItemPosition();
                    if (m < 0 || m >= seatModes.size()) return;
                    String difficulty = PlayerProfile.TIERS[level.getSelectedItemPosition()];
                    UserPrefs.set("mobile.difficulty", difficulty);
                    String[] typed = new String[n];
                    for (int i = 0; i < n; i++) typed[i] = names[i].getText().toString();
                    newGame(n, seatModes.get(m), difficulty, typed);
                })
                .setNegativeButton(android.R.string.cancel, null));
    }

    private void caption(LinearLayout form, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        form.addView(t);
    }

    static AdapterView.OnItemSelectedListener selected(Runnable action) {
        return new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int position, long id) { action.run(); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        };
    }

    private void show(AlertDialog.Builder builder) {
        if (isFinishing()) return;
        if (open != null) open.dismiss();
        open = builder.show();
    }

    // ---------------------------------------------------------------- turns

    private void startTurn() {
        update();
        if (game.isGameOverFlag()) return;
        if (game.isEndOfRound()) { finishTurn(); return; }
        if (!game.isAITurn()) { busy = false; update(); offerPots(); return; }
        busy = true;
        update();
        if (teaching) tutorial.tip("ai", I18n.t("tutorial.aiTurn"), null);
        status.setText(I18n.t("ai.thinking", game.getCurrentPlayer().getName()));
        final int mine = generation;
        final Game searched = game;
        new Thread(() -> {
            long started = System.currentTimeMillis();
            int move = searched.getAIMove();
            long wait = Math.max(0, 700 - (System.currentTimeMillis() - started));
            handler.postDelayed(() -> {
                if (mine != generation) return;
                if (move >= 0) play(move);
                else nextPlayer();
            }, wait);
        }).start();
    }

    private void play(int move) {
        busy = true;
        final int mine = generation;
        List<Player> players = game.getPlayers();
        Player mover = game.getCurrentPlayer();
        say(I18n.t("ai.choosesPot", mover.getName(), move));
        int[] running = new int[players.size()];
        for (int i = 0; i < running.length; i++) running[i] = players.get(i).getCapturedSeeds();
        board.show(game);
        if (teaching) {
            tutorial.tip("pickup", I18n.t("tutorial.pickup", game.getBoard().getPot(move).getSeeds()),
                    () -> tutorial.tip("sow", I18n.t("tutorial.sow"), this::offerPots));
        }
        Game.TurnResult result = game.processTurnLogic(move);
        int[] who = ScoreAttribution.capturers(result.events, players, players.indexOf(mover));
        update();
        showScores(running);
        int[] after = new int[players.size()];
        for (int i = 0; i < after.length; i++) after[i] = players.get(i).getCapturedSeeds();
        board.play(result.events, delay(), i -> {
            if (who[i] >= 0) {
                running[who[i]] += result.events.get(i).seedCount;
                showScores(running);
                if (teaching && result.events.get(i).type == Game.SowEvent.Type.CAPTURE) {
                    tutorial.tip("captured", I18n.t("tutorial.captured", players.get(who[i]).getName()),
                            this::offerPots);
                }
            }
        }, () -> {
            if (mine != generation) return;
            if (!teaching && !game.isGameOverFlag()) Commentary.move(comment, result.events, players, after);
            finishTurn();
        });
    }

    private void finishTurn() {
        board.show(game);
        update();
        if (game.isEndOfRound() && teaching) {
            finishTutorial();
            return;
        }
        if (game.isEndOfRound()) {
            game.handleRoundEnd();
            board.show(game);
            update();
            if (game.isGameOver()) return;         // onGameEnd has shown the result
            StringBuilder body = new StringBuilder();
            for (Player p : game.getPlayers()) body.append(p.getName()).append(": ")
                    .append(p.getCapturedSeeds()).append('\n');
            final int mine = generation;
            Sounds.play("roundend");
            List<String> names = new ArrayList<>();
            int[] totals = new int[game.getNumPlayers()];
            for (Player p : game.getPlayers()) {
                totals[names.size()] = p.getCapturedSeeds();
                names.add(p.getName());
            }
            Commentary.roundOver(comment, names, totals);
            show(new AlertDialog.Builder(this).setTitle(I18n.t("roundOver.title"))
                    .setMessage(body.toString()).setCancelable(false)
                    .setOnKeyListener((d, key, event) -> {
                        if (key != KeyEvent.KEYCODE_BACK) return false;
                        if (event.getAction() == KeyEvent.ACTION_UP) confirmExit();
                        return true;
                    })
                    .setPositiveButton(I18n.t("roundOver.nextRound"), (d, w) -> {
                        if (mine != generation) return;
                        game.setupNextRound();
                        Commentary.clear(comment);
                        board.show(game);
                        save();
                        startTurn();
                    }));
            return;
        }
        nextPlayer();
    }

    // ---------------------------------------------------------------- tutorial

    private void startTutorial() {
        save();                                     // the game in progress is kept for later
        Game g = new Game(2, new boolean[] {false, true}, new String[] {"medium", "medium"});
        g.setTutorialMode(true);
        g.getPlayers().get(0).setName(I18n.t("player.n", 1));
        g.getPlayers().get(1).setName(I18n.t("player.ai", 2));
        adopt(g);
        teaching = true;
        say(I18n.t("tutorial.header"));
        startTurn();
        tutorial.tip("welcome", I18n.t("tutorial.welcome"), this::offerPots);
    }

    /** Rings the pots that can be played, while the lesson lasts. */
    private void offerPots() {
        if (!teaching || busy || game.isAITurn()) return;
        List<Integer> choices = new ArrayList<>();
        for (int i = 0; i < 12; i++) if (game.canMove(i)) choices.add(i);
        board.offer(choices);
    }

    /** Round-end tip, then the sign-off, then the same game carries on as a normal one. */
    private void finishTutorial() {
        busy = true;
        update();
        final int mine = generation;
        tutorial.tip("round", I18n.t("tutorial.roundOver"),
                () -> tutorial.tip("free", I18n.t("tutorial.freePlay"), () -> {
                    if (mine != generation) return;
                    teaching = false;
                    game.setTutorialMode(false);
                    say(I18n.t("tutorial.complete"));
                    busy = false;
                    finishTurn();
                }));
    }

    private void passTurn() {
        for (int i = 0; i < game.getNumPlayers(); i++) {
            game.switchPlayer();
            if (game.hasValidMoves(game.getCurrentPlayer())) break;
        }
    }

    private void nextPlayer() {
        passTurn();
        save();
        startTurn();
    }

    private void update() {
        boolean person = !busy && !game.isAITurn() && !game.isGameOverFlag() && !game.isEndOfRound();
        Drawer.enable(undo, !busy && !game.isGameOverFlag() && !game.getMoveHistory().isEmpty());
        Drawer.enable(hint, person);
        Drawer.enable(replay, !busy && !game.getMoveHistory().isEmpty());
        status.setText(I18n.t("ui.current", game.getCurrentPlayer().getName()));
        List<Player> players = game.getPlayers();
        int[] now = new int[players.size()];
        for (int i = 0; i < now.length; i++) now[i] = players.get(i).getCapturedSeeds();
        showScores(now);
    }

    private void showScores(int[] values) {
        List<Player> players = game.getPlayers();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            text.append(i == 0 ? "" : "    ").append(players.get(i).getName()).append(": ").append(values[i]);
        }
        scores.setText(text.toString());
    }

    @Override
    public void onTap(int pot) {
        if (busy || game.isAITurn() || game.isGameOverFlag()) return;
        if (!game.canMove(pot)) {
            Sounds.play("error");
            if (teaching) say(I18n.t("tutorial.notThatPot"));
            return;
        }
        play(pot);
    }

    /** Holding a pot shows where its last seed would end and what it would capture. */
    @Override
    public void onLongPress(int pot) {
        if (busy || game.isAITurn() || !game.canMove(pot)) return;
        Game.Preview view = game.previewMove(pot);
        if (view == null) return;
        StringBuilder text = new StringBuilder(I18n.t("preview.ends", pot, view.lastPot));
        List<Player> players = game.getPlayers();
        for (int i = 0; i < view.gains.length; i++) {
            if (view.gains[i] > 0) {
                text.append("  •  ").append(I18n.t("preview.gain", players.get(i).getName(), view.gains[i]));
            }
        }
        if (view.endsRound) text.append("  •  ").append(I18n.t("preview.roundEnds"));
        board.preview(view.lastPot, view.capturePots, text.toString());
    }

    private void hint() {
        if (busy || game.isAITurn()) return;
        Drawer.enable(hint, false);
        final int mine = generation;
        final Game asked = game;
        final int turns = game.getMoveHistory().size();
        final GameState position = new GameState(game.getBoard(), game.getPlayers(), game.getCurrentPlayer());
        new Thread(() -> {
            int move = asked.suggestMove(position);
            handler.post(() -> {
                if (mine != generation || busy || turns != game.getMoveHistory().size()) return;
                Drawer.enable(hint, true);
                if (!game.canMove(move)) return;
                onLongPress(move);
                board.suggest(move);
                say(I18n.t("hint.try", move));
            });
        }).start();
    }

    private void undo() {
        if (busy) return;
        if (!game.undoLastMove()) { say(I18n.t("log.cannotUndo")); return; }
        while (game.isAITurn() && game.undoLastMove()) { /* take back the AI's replies too */ }
        generation++;
        Commentary.clear(comment);
        board.show(game);
        say(I18n.t("log.moveUndone"));
        save();
        startTurn();
    }

    private void say(String line) {
        history.insert(0, line + "\n");
        if (history.length() > 3000) history.setLength(3000);
        log.setText(history);
    }

    private void logAiLevel(double level) {
        say(I18n.t("ui.ai") + " " + difficultyName(game.getAIDifficulty())
                + String.format(java.util.Locale.ROOT, " (%.2f)", level));
    }

    // ---------------------------------------------------------------- replay, rules, help

    /** Looks back over the round's moves on a second board; the game itself is left as it is. */
    private void replayDialog() {
        final List<Game.GameSnapshot> moves = game.getMoveHistory();
        if (moves.isEmpty()) { say(I18n.t("replay.noMoves")); return; }
        final Game replayed = game;
        LinearLayout form = Ui.column(this);
        int pad = Ui.dp(this, 12);
        form.setPadding(pad, pad, pad, pad);
        TextView which = new TextView(this);
        form.addView(which);
        BoardView past = new BoardView(this);
        form.addView(past);
        SeekBar slider = new SeekBar(this);
        slider.setMax(moves.size() - 1);
        form.addView(slider);
        java.util.function.IntConsumer at = i -> {
            Game.GameSnapshot now = replayed.snapshot();
            replayed.replayMove(i);
            past.show(replayed);
            replayed.restoreSnapshot(now);
            past.suggest(moves.get(i).getMovePot());
            which.setText(I18n.t("replay.move", i + 1, moves.get(i).getMovePot()));
        };
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { at.accept(value); }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        at.accept(0);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        show(new AlertDialog.Builder(this).setTitle(I18n.t("replay.title")).setView(scroll)
                .setPositiveButton(I18n.t("replay.close"), null));
    }

    private void rules() {
        LinearLayout form = Ui.column(this);
        int pad = Ui.dp(this, 16);
        form.setPadding(pad, pad, pad, pad);
        caption(form, I18n.t("rules.text") + "\n\n" + I18n.t("rules.roundEnd"));
        example(form, I18n.t("rules.pic.four"), new int[] {1, 0, 0, 0, 2, 0}, new int[] {0, 0, 1, 0, 0, 0});
        example(form, I18n.t("rules.pic.oneSide"), new int[] {0, 0, 0, 0, 0, 0}, new int[] {0, 3, 0, 2, 0, 1});
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        show(new AlertDialog.Builder(this).setTitle(I18n.t("rules.title")).setView(scroll)
                .setPositiveButton(I18n.t("ui.close"), null));
    }

    /** Before and after; top is pots 11 to 6 as drawn, bottom is pots 0 to 5. */
    private void example(LinearLayout form, String words, int[] top, int[] bottom) {
        caption(form, "\n" + words);
        for (boolean after : new boolean[] {false, true}) {
            if (after) caption(form, "\u2193");
            Game picture = new Game(2, new boolean[] {false, false}, new String[] {"medium", "medium"});
            for (int i = 0; i < 6; i++) {
                picture.getBoard().getPot(11 - i).setSeeds(after ? 0 : top[i]);
                picture.getBoard().getPot(i).setSeeds(after ? 0 : bottom[i]);
            }
            BoardView small = new BoardView(this);
            small.show(picture);
            form.addView(small);
        }
    }

    private void reportBug() {
        StringBuilder body = new StringBuilder("Ojiuro bug report (Android)\nVersion: " + Version.APP
                + "\nAndroid: " + Build.VERSION.RELEASE + " on " + Build.MODEL
                + "\nLanguage: " + I18n.currentLanguage() + "\n\nWhat happened:\n");
        try (java.io.RandomAccessFile crash = new java.io.RandomAccessFile(App.crashLog(), "r")) {
            byte[] end = new byte[(int) Math.min(crash.length(), 3000)];
            crash.seek(crash.length() - end.length);
            crash.readFully(end);
            body.append("\n\n--- latest crash log ---\n").append(new String(end, "UTF-8"));
        } catch (java.io.IOException noCrash) {
            // nothing to add
        }
        email("Ojiuro bug report", body.toString());
    }

    private void suggestTranslation() {
        email("Ojiuro translation suggestion", "Version: " + Version.APP + "\nCurrent language: "
                + I18n.currentLanguage() + "\nScreen: \nOriginal text: \nSuggested text: \n");
    }

    /** Opens the player's own mail app; nothing is sent until they press Send. */
    private void email(String subject, String body) {
        send(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:tefdrive01@gmail.com?subject="
                + Uri.encode(subject) + "&body=" + Uri.encode(body))),
                I18n.t("report.email", "tefdrive01@gmail.com"));
    }

    private void send(Intent intent, String otherwise) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Ui.message(this, "Ojiuro", otherwise);
        }
    }

    // ---------------------------------------------------------------- game events

    @Override public void onMove(int potIndex, int seeds) {}
    @Override public void onCapture(int potIndex, int seeds, Player player) {}
    @Override public void onCaptureAll(int potIndex, int seeds, Player player) {}
    @Override public void onRoundEnd() { say(I18n.t("log.roundEnded")); }
    @Override public void onAiTuned(double level) { logAiLevel(level); }

    @Override
    public void onGameEnd(Player winner) {
        autosave().delete();
        String text = winner == null ? I18n.t("log.draw") : I18n.t("winner.banner", winner.getName().toUpperCase());
        say(text);
        if (winner != null) Sounds.play("victory");
        Commentary.gameOver(comment, winner == null ? null : winner.getName());
        show(new AlertDialog.Builder(this).setTitle(text)
                .setPositiveButton(I18n.t("winner.playAgain"), (d, w) -> newGameDialog())
                .setNegativeButton(I18n.t("ui.close"), null));
    }

    // ---------------------------------------------------------------- menu

    private void open(Class<?> screen, String kind) {
        startActivity(new Intent(this, screen).putExtra("kind", kind));
    }

    private void stats() {
        Game.GameStatistics s = game.getStatistics();
        PlayerProfile p = game.getProfile();
        StringBuilder text = new StringBuilder();
        text.append(I18n.t("stats.gamesPlayed")).append(": ").append(s.getGamesPlayed()).append('\n')
            .append(I18n.t("stats.p1Wins")).append(": ").append(s.getPlayer1Wins()).append('\n')
            .append(I18n.t("stats.p2Wins")).append(": ").append(s.getPlayer2Wins()).append('\n')
            .append(I18n.t("stats.draws")).append(": ").append(s.getDraws()).append('\n')
            .append(I18n.t("stats.bestStreak")).append(": ").append(s.getBestStreak()).append('\n')
            .append(I18n.t("stats.bestCaptures")).append(": ").append(s.getBestCaptures()).append('\n')
            .append(I18n.t("stats.playTime")).append(": ").append(s.formatPlayTime()).append("\n\n")
            .append(I18n.t("stats.rating", String.format("%.0f", p.getRating())));
        for (String tier : PlayerProfile.TIERS) {
            text.append('\n').append(I18n.t("stats.tierLine", difficultyName(tier), p.getWins(tier)));
        }
        Ui.message(this, I18n.t("stats.title"), text.toString());
    }

    private static String languageName(String code) {
        switch (code) {
            case "fr": return "Fran\u00e7ais";
            case "es": return "Espa\u00f1ol";
            case "ha": return "Hausa";
            case "ig": return "Igbo";
            case "yo": return "Yor\u00f9b\u00e1";
            case "esan": return "Esan";
            default: return "English";
        }
    }

    private void settings() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        form.setPadding(pad, pad, pad, pad);
        caption(form, I18n.t("ui.ai"));
        List<String> tiers = new ArrayList<>();
        for (String t : PlayerProfile.TIERS) tiers.add(difficultyName(t));
        String before = savedDifficulty();
        Spinner level = Ui.spinner(this, form, tiers, Arrays.asList(PlayerProfile.TIERS).indexOf(before));
        caption(form, I18n.t("language.label"));
        List<String> languages = I18n.supportedLanguages();
        List<String> languageNames = new ArrayList<>();
        for (String code : languages) languageNames.add(languageName(code));
        Spinner language = Ui.spinner(this, form, languageNames, languages.indexOf(I18n.currentLanguage()));
        caption(form, I18n.t("ui.speed"));
        List<String> speedNames = new ArrayList<>();
        for (String key : SPEEDS) speedNames.add(I18n.t(key));
        Spinner speed = Ui.spinner(this, form, speedNames,
                Arrays.asList(SPEEDS).indexOf(UserPrefs.get("mobile.speed", "speed.normal")));
        CheckBox sound = check(form, I18n.t("ui.sound"), UserPrefs.getBoolean("sound", true));
        SeekBar volume = new SeekBar(this);
        volume.setMax(100);
        volume.setProgress(Sounds.volume());
        volume.setEnabled(sound.isChecked());
        volume.setContentDescription(I18n.t("ui.sound"));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {}
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) { Sounds.sample(bar.getProgress()); }
        });
        sound.setOnCheckedChangeListener((button, on) -> volume.setEnabled(on));
        form.addView(volume);
        CheckBox commentary = check(form, I18n.t("commentary.setting"), Commentary.on());
        CheckBox spoken = check(form, I18n.t("commentary.voice"),
                UserPrefs.getBoolean("mobile.commentaryVoice", false));
        spoken.setEnabled(commentary.isChecked());
        commentary.setOnCheckedChangeListener((button, on) -> spoken.setEnabled(on));
        CheckBox palette = check(form, I18n.t("palette.accessible"), UserPrefs.getBoolean("accessiblePalette", true));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        show(new AlertDialog.Builder(this).setTitle(I18n.t("view.settings")).setView(scroll)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    UserPrefs.setBoolean("sound", sound.isChecked());
                    Sounds.setVolume(volume.getProgress());
                    UserPrefs.setBoolean("mobile.commentary", commentary.isChecked());
                    UserPrefs.setBoolean("mobile.commentaryVoice", spoken.isChecked());
                    if (!commentary.isChecked()) Commentary.clear(comment);
                    else if (!spoken.isChecked()) Commentary.stop();
                    UserPrefs.setBoolean("accessiblePalette", palette.isChecked());
                    UserPrefs.set("mobile.speed", SPEEDS[speed.getSelectedItemPosition()]);
                    String difficulty = PlayerProfile.TIERS[level.getSelectedItemPosition()];
                    UserPrefs.set("mobile.difficulty", difficulty);
                    String chosen = languages.get(language.getSelectedItemPosition());
                    if (!chosen.equals(I18n.currentLanguage())) {
                        UserPrefs.set("lang", chosen);
                        I18n.setLanguage(chosen);
                        save();
                        recreate();
                    } else {
                        board.invalidate();
                        // As on desktop, a new difficulty counts from the next game.
                        if (!difficulty.equals(before)) offerNewGame(difficulty);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null));
    }

    private void offerNewGame(String difficulty) {
        show(new AlertDialog.Builder(this).setTitle(I18n.t("ui.ai") + " " + difficultyName(difficulty))
                .setPositiveButton(I18n.t("ui.newGame"), (d, w) -> newGameDialog())
                .setNegativeButton(I18n.t("ui.close"), null));
    }

    private CheckBox check(LinearLayout form, String label, boolean on) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setChecked(on);
        form.addView(box);
        return box;
    }

    private void save() {
        // Not while a turn is being shown: the board has moved on but the turn has not yet passed.
        if (game != null && !game.isGameOverFlag() && !game.isTutorialMode() && !board.isAnimating()) game.saveGame(autosave().getPath());
    }

    @Override
    protected void onPause() {
        super.onPause();
        Commentary.stop();
        save();
    }

    @Override
    protected void onDestroy() {
        generation++;
        handler.removeCallbacksAndMessages(null);
        if (open != null) open.dismiss();
        if (exitQuestion != null) exitQuestion.dismiss();
        super.onDestroy();
    }
}
