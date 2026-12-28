package ojiuro.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;

import net.GameClient;
import net.NetworkedGame;
import ojiuro.AccountStore;
import ojiuro.Game;
import ojiuro.I18n;
import ojiuro.Player;
import ojiuro.UserPrefs;

/** Online play: the join form, then the board. The server decides every move. */
public class OnlineActivity extends Activity implements GameClient.NetworkListener, BoardView.PotListener {
    private static final int SPECTATOR = 99;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile GameClient client;
    private NetworkedGame game;
    private BoardView board;
    private List<View> views;         // the game screen; null while the join form is showing
    private TextView status, scores, log, comment;

    private boolean host, started, roundOver, awaiting, matchOver, closed;
    private int expected = 2, count = 2, turn = 1, starter, winner;
    private int[] ranges = new int[0], points = new int[0], ratings = new int[0], deltas = new int[0];
    private String[] names = new String[0];
    private boolean[] connected = new boolean[0];
    private long absentSince;
    private int absentTurn;
    private AlertDialog open;
    private final StringBuilder history = new StringBuilder();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        form();
    }

    private void form() {
        LinearLayout page = Ui.page(this);
        Ui.heading(this, page, I18n.t("mp.header"));
        EditText room = Ui.field(this, page, I18n.t("mp.roomPrompt"), false);
        EditText name = Ui.field(this, page, I18n.t("mp.namePrompt"), false);
        EditText password = Ui.field(this, page, I18n.t("mp.optionalPassword"), true);
        for (EditText e : new EditText[] {room, name, password}) {
            e.setTextColor(0xFFFFFFFF);
            e.setHintTextColor(0x99FFFFFF);
        }
        room.setText(UserPrefs.get("mobile.room", ""));
        name.setText(UserPrefs.get("mobile.name", AccountStore.name()));

        LinearLayout codes = Ui.row(this, page);
        Ui.button(this, codes, I18n.t("mp.generateRandom"), () -> room.setText(randomCode()));
        Ui.button(this, codes, I18n.t("mp.copyCode"), () -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("Ojiuro", room.getText().toString().trim()));
        });

        CheckBox hosting = box(page, I18n.t("mp.isHost"));
        Ui.text(this, page, I18n.t("mp.startWhenJoined"), 14);
        Spinner players = Ui.spinner(this, page, Arrays.asList("2", "3", "4"), 0);
        players.setBackgroundColor(0xFFDDDDDD);
        CheckBox watching = box(page, I18n.t("mp.spectate"));
        TextView problem = Ui.text(this, page, "", 14);
        problem.setTextColor(0xFFFFB4A9);
        Ui.text(this, page, I18n.t("mp.tip"), 12);

        LinearLayout go = Ui.row(this, page);
        Ui.button(this, go, I18n.t("mp.quickMatch"), () -> {
            String who = name.getText().toString().trim();
            if (who.isEmpty() || who.length() > 24) { problem.setText(I18n.t("mp.nameError")); return; }
            UserPrefs.set("mobile.name", who);
            expected = 2;
            connect(null, who, "", false);
        });
        Ui.button(this, go, I18n.t("mp.connect"), () -> {
            String code = room.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            String who = name.getText().toString().trim();
            boolean spectate = watching.isChecked();
            if (!code.matches("[a-z0-9_-]{4,40}")) { problem.setText(I18n.t("mp.roomCodeError")); return; }
            if (!spectate && (who.isEmpty() || who.length() > 24)) { problem.setText(I18n.t("mp.nameError")); return; }
            UserPrefs.set("mobile.room", code);
            UserPrefs.set("mobile.name", who);
            host = hosting.isChecked() && !spectate;
            expected = players.getSelectedItemPosition() + 2;
            connect(code, who, password.getText().toString(), spectate);
        });
    }

    private CheckBox box(LinearLayout page, String label) {
        CheckBox b = new CheckBox(this);
        b.setText(label);
        b.setTextColor(0xFFFFFFFF);
        page.addView(b);
        return b;
    }

    private static String randomCode() {
        String alphabet = "abcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 10; i++) code.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return code.toString();
    }

    /** code null means quick match. */
    private void connect(String code, String name, String password, boolean spectate) {
        table();
        say(code == null ? I18n.t("mp.quickMatch") : I18n.t("mp.connecting", code));
        new Thread(() -> {
            String room = code;
            if (room == null) {
                GameClient.Match match = GameClient.quickMatch();
                if (match == null) { onUi(() -> say(I18n.t("mp.couldNotJoin"))); return; }
                room = match.room;
                host = match.host;
            }
            GameClient made = new GameClient(room, this);
            made.setRoomPassword(password);
            made.setAuthToken(AccountStore.authToken());
            made.setSpectate(spectate);
            client = made;
            String joined = room;
            onUi(() -> say(I18n.t("mp.roomHeader", joined)));
            made.join(name);
            if (made.getPlayerNum() == -1) onUi(() -> say(I18n.t("mp.couldNotJoin")));
            else onUi(() -> say(I18n.t("mp.youArePlayer", made.getPlayerNum())));
            if (closed) made.stop();               // the screen was left while we were connecting
        }).start();
    }

    private void table() {
        LinearLayout page = Ui.column(this);
        status = Ui.heading(this, page, I18n.t("mp.waitingToStart"));
        scores = Ui.text(this, page, "", 15);
        comment = Ui.text(this, page, "", 15);
        comment.setTextColor(0xFFFFD54F);
        comment.setMinLines(2);
        comment.setVisibility(View.GONE);
        board = new BoardView(this);
        board.setPotListener(this);
        board.setKeepScreenOn(true);
        page.addView(board);
        log = Ui.text(this, page, "", 13);
        views = Ui.children(page);
        Ui.show(this, Ui.arrange(this, views, board));
        game = newGame();
        board.show(game);
        watchForAbsence();
    }

    @Override
    public void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        if (views != null) Ui.show(this, Ui.arrange(this, views, board));
    }

    private NetworkedGame newGame() {
        GameClient c = client;
        NetworkedGame made = new NetworkedGame(c == null ? 1 : Math.max(1, c.getPlayerNum()), c,
                Math.max(2, count), ranges, names);
        List<Player> players = made.getPlayers();
        for (int i = 0; i < players.size(); i++) players.get(i).setName(nameOf(i));
        return made;
    }

    private String nameOf(int i) {
        return i < names.length && !names[i].isEmpty() ? names[i] : I18n.t("player.n", i + 1);
    }

    private void onUi(Runnable r) {
        handler.post(() -> { if (!closed) r.run(); });
    }

    private void say(String line) {
        history.insert(0, line + "\n");
        if (history.length() > 2000) history.setLength(2000);
        log.setText(history);
    }

    private void update() {
        if (client == null) return;
        if (!started) status.setText(I18n.t("mp.waitingToStart"));
        else if (turn == client.getPlayerNum()) status.setText(I18n.t("mp.yourTurn"));
        else status.setText(I18n.t("ui.current", nameOf(turn - 1)));
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count && i < game.getNumPlayers(); i++) {
            text.append(i == 0 ? "" : "    ").append(nameOf(i)).append(": ").append(i < points.length ? points[i] : 0);
            if (i < connected.length && !connected[i]) text.append(" ⚠");
        }
        scores.setText(text.toString());
    }

    // ---------------------------------------------------------------- moves

    @Override
    public void onTap(int pot) {
        if (client == null) return;
        if (client.getPlayerNum() == SPECTATOR) { say(I18n.t("mp.spectatorMode")); return; }
        if (!started || roundOver) { say(I18n.t("mp.waitingToStart")); return; }
        if (turn != client.getPlayerNum()) { say(I18n.t("mp.notYourTurn")); Sounds.play("error"); return; }
        if (awaiting || board.isAnimating()) return;
        int me = client.getPlayerNum() - 1;
        if (me < 0 || me >= game.getNumPlayers() || !game.getPlayers().get(me).ownsPot(pot)) {
            say(I18n.t("mp.notYourPot"));
            Sounds.play("error");
            return;
        }
        if (game.getBoard().getPot(pot).getSeeds() == 0) { say(I18n.t("mp.emptyPot")); Sounds.play("error"); return; }
        awaiting = true;
        game.sendLocalMove(pot);
    }

    private void newRound(int[] boardState, int serverTurn) {
        dismiss();
        roundOver = false;
        started = true;
        awaiting = false;
        turn = serverTurn > 0 ? serverTurn : 1;
        starter = turn;
        Commentary.clear(comment);
        game = newGame();
        if (boardState != null && boardState.length == 12) game.applyServerBoardState(boardState);
        board.show(game);
        say(I18n.t("mp.roundStarts", starter));
        update();
    }

    private void serverMove(String json, int nextTurn, int[] boardState) {
        roundOver = false;
        awaiting = false;
        if (game.getNumPlayers() != Math.max(2, count)) game = newGame();
        List<Game.SowEvent> events = game.parseServerEvents(json);
        board.show(game);
        board.play(events, MainActivity.delay(), i -> {}, () -> {
            turn = nextTurn;
            if (boardState != null && boardState.length == 12) game.applyServerBoardState(boardState);
            board.show(game);
            update();
            Commentary.move(comment, events, game.getPlayers(), points);
            int left = 0;
            for (int i = 0; i < 12; i++) left += game.getBoard().getPot(i).getSeeds();
            if (left != 0 && left != 4) return;
            roundOver = true;
            if (matchOver) handler.postDelayed(this::showMatchResult, 1200);
            else handler.postDelayed(this::showRoundResult, 1500);
        });
    }

    private String roundLines() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            text.append(nameOf(i)).append(": ").append(i < points.length ? points[i] : 0)
                .append(' ').append(I18n.t("unit.seeds"));
            if (matchOver && i < ratings.length && ratings[i] > 0 && i < deltas.length) {
                text.append("  |  ").append(I18n.t("mp.ratingShort", ratings[i],
                        (deltas[i] >= 0 ? "+" : "") + deltas[i]));
            }
            text.append('\n');
        }
        return text.toString();
    }

    private void showRoundResult() {
        if (closed || !roundOver) return;
        int next = (Math.max(1, starter) % Math.max(1, count)) + 1;
        Sounds.play("roundend");
        Commentary.roundOver(comment, allNames(), points);
        dismiss();
        open = new AlertDialog.Builder(this).setTitle(I18n.t("mp.roundOverTitle"))
                .setMessage(roundLines() + "\n" + I18n.t("mp.nextStarter", next)).setCancelable(false)
                .setPositiveButton(I18n.t("mp.nextRound"), (d, w) -> {
                    GameClient c = client;
                    if (c != null && c.getPlayerNum() == 1) new Thread(() -> c.startGame(next)).start();
                }).show();
    }

    private void showMatchResult() {
        if (closed || !roundOver) return;
        String title = winner == 0 ? I18n.t("mp.draw") : I18n.t("mp.winner", nameOf(winner - 1));
        if (winner != 0) Sounds.play("victory");
        Commentary.gameOver(comment, winner == 0 ? null : nameOf(winner - 1));
        dismiss();
        open = new AlertDialog.Builder(this).setTitle(title).setMessage(roundLines())
                .setPositiveButton(I18n.t("mp.rematch"), (d, w) -> {
                    GameClient c = client;
                    say(I18n.t("mp.rematchRequested"));
                    if (c != null) new Thread(c::rematch).start();
                })
                .setNegativeButton(I18n.t("ui.close"), null).show();
    }

    private List<String> allNames() {
        List<String> all = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) all.add(nameOf(i));
        return all;
    }

    private void dismiss() {
        if (open != null) open.dismiss();
        open = null;
    }

    /** If the player to move has gone, ask the server (after 50 seconds) to move for them. */
    private void watchForAbsence() {
        handler.postDelayed(() -> {
            if (closed) return;
            GameClient c = client;
            boolean absent = c != null && started && !roundOver && !matchOver && !board.isAnimating()
                    && turn != c.getPlayerNum() && turn >= 1 && turn <= connected.length && !connected[turn - 1];
            if (!absent) {
                absentSince = 0;
            } else if (absentSince == 0 || absentTurn != turn) {
                absentSince = System.currentTimeMillis();
                absentTurn = turn;
                say(I18n.t("mp.absentWaiting", nameOf(turn - 1)));
            } else if (System.currentTimeMillis() - absentSince >= 50_000) {
                absentSince = System.currentTimeMillis();
                say(I18n.t("mp.absentPlaying", nameOf(turn - 1)));
                new Thread(c::requestAutoplay).start();
            }
            watchForAbsence();
        }, 5000);
    }

    // ---------------------------------------------------------------- from the server (background threads)

    @Override public void onPlayerJoined(int playerNum, String playerName) {}

    @Override
    public void onPlayerCountChanged(int newCount) {
        onUi(() -> {
            count = newCount;
            say(I18n.t("mp.playersInRoom", newCount));
            GameClient c = client;
            if (host && c != null && newCount >= Math.max(2, expected) && !started) {
                say(I18n.t("mp.startingGame", newCount));
                new Thread(() -> c.startGame()).start();
            }
        });
    }

    @Override
    public void onMatchState(GameClient.MatchState s) {
        onUi(() -> {
            ranges = s.ranges;
            names = s.names;
            matchOver = s.gameOver;
            winner = s.winner;
            deltas = s.ratingDeltas;
            ratings = s.ratings;
        });
    }

    @Override
    public void onGameStarted(int playerCount) {
        onUi(() -> {
            started = true;
            count = playerCount;
            say(I18n.t("mp.gameStarted", playerCount));
            update();
        });
    }

    @Override
    public void onMoveReceived(long moveNumber, String eventsJson, int nextTurn, int playerCount,
                               int[] boardState, int[] serverScores) {
        onUi(() -> {
            count = playerCount;
            points = serverScores;
            if ("[]".equals(eventsJson.trim())) newRound(boardState, nextTurn);
            else serverMove(eventsJson, nextTurn, boardState);
            update();
        });
    }

    @Override
    public void onConnectedPlayersChanged(boolean[] now) {
        onUi(() -> { connected = now; update(); });
    }

    @Override
    public void onConnectionStateChanged(boolean up) {
        onUi(() -> say(I18n.t(up ? "mp.connectionRestored" : "mp.connectionLost")));
    }

    @Override
    public void onError(String error) {
        if (error.startsWith("[transport]")) return;       // a technical note, not for the player
        onUi(() -> {
            awaiting = false;             // a refused move can be tried again
            say(error);
        });
    }

    // ---------------------------------------------------------------- leaving

    @Override
    public void onBackPressed() {
        if (client == null) { super.onBackPressed(); return; }
        new AlertDialog.Builder(this).setMessage(I18n.t("mp.leaveConfirm"))
                .setPositiveButton(android.R.string.ok, (d, w) -> finish())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Commentary.stop();
    }

    @Override
    protected void onDestroy() {
        closed = true;
        handler.removeCallbacksAndMessages(null);
        dismiss();
        if (client != null) client.stop();
        super.onDestroy();
    }
}
