package ojiuro.mobile;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import ojiuro.Game;
import ojiuro.I18n;
import ojiuro.Player;
import ojiuro.ScoreAttribution;
import ojiuro.UserPrefs;

/**
 * Running commentary on the game: a line under the scores, and optionally recorded audio. It only
 * reads what happened; it never changes the game. The words are the "comm." entries in
 * messages.properties, with alternatives separated by |.
 */
final class Commentary {
    private static final Random RANDOM = new Random();
    private static final ArrayDeque<Integer> queue = new ArrayDeque<>();   // clips still to play
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static MediaPlayer player;

    private Commentary() {}

    static boolean on() { return UserPrefs.getBoolean("mobile.commentary", true); }

    static boolean voiceOn() { return on() && UserPrefs.getBoolean("mobile.commentaryVoice", false); }

    /** Comments on a turn once it has been shown. Scores are those after the turn. */
    static void move(TextView view, List<Game.SowEvent> events, List<Player> players, int[] after) {
        if (!on() || events.isEmpty()) return;
        int mover = -1;
        for (int p = 0; p < players.size(); p++) {
            if (players.get(p).ownsPot(events.get(0).potIndex)) { mover = p; break; }
        }
        if (mover < 0) return;

        int[] who = ScoreAttribution.capturers(events, players, mover);
        int[] gained = new int[players.size()];
        int pickups = 0;
        boolean sweep = false;
        for (int i = 0; i < events.size(); i++) {
            Game.SowEvent.Type type = events.get(i).type;
            if (type == Game.SowEvent.Type.PICKUP) pickups++;
            if (type != Game.SowEvent.Type.CAPTURE) continue;
            if (who[i] >= 0) gained[who[i]] += events.get(i).seedCount;
            if (i > 0 && events.get(i - 1).type == Game.SowEvent.Type.CAPTURE) sweep = true;
        }
        int other = -1;                     // the opponent who gained most from this turn
        for (int p = 0; p < gained.length; p++) {
            if (p != mover && gained[p] > 0 && (other < 0 || gained[p] > gained[other])) other = p;
        }

        String name = players.get(mover).getName();
        String moment = null;              // what to play; quiet moves have no audio
        String line;
        if (sweep) {
            int taker = gained[mover] > 0 || other < 0 ? mover : other;
            moment = "sweep";
            line = pick("comm.sweep", players.get(taker).getName());
        } else if (gained[mover] >= 8) {
            moment = "big";
            line = pick("comm.big", name, gained[mover]);
        } else if (gained[mover] > 0) {
            moment = "capture";
            line = pick("comm.capture", name);
        } else if (other >= 0) {
            moment = "gift";
            line = pick("comm.gift", name, players.get(other).getName(), gained[other]);
        } else {
            line = pickups > 3 ? pick("comm.long", name) : pick("comm.quiet", name);
        }
        if (!sweep && gained[mover] > 0 && other >= 0) {
            line += " " + pick("comm.alsoGift", players.get(other).getName(), gained[other]);
        }

        int count = Math.min(after.length, players.size());
        int now = leader(after, null, count);
        if (now >= 0 && now != leader(after, gained, count)) {
            line += " " + pick("comm.lead", players.get(now).getName(), after[now]);
            if (moment == null) show(view, line, 0, "lead");
            else show(view, line, 0, moment, "lead");
            return;
        }
        if (moment == null) show(view, line, 0);
        else show(view, line, 0, moment);
    }

    /** The one player ahead, or -1 when level. "less" takes this turn's gains off again. */
    private static int leader(int[] scores, int[] less, int count) {
        int best = -1, top = Integer.MIN_VALUE;
        boolean level = false;
        for (int p = 0; p < count; p++) {
            int score = scores[p] - (less == null ? 0 : less[p]);
            if (score > top) { top = score; best = p; level = false; }
            else if (score == top) level = true;
        }
        return level ? -1 : best;
    }

    static void roundOver(TextView view, List<String> names, int[] scores) {
        if (!on()) return;
        int best = leader(scores, null, Math.min(names.size(), scores.length));
        show(view, best < 0 ? pick("comm.roundLevel") : pick("comm.roundLead", names.get(best), scores[best]),
                1800, best < 0 ? "level" : "round");
    }

    /** winner null means a draw. */
    static void gameOver(TextView view, String winner) {
        if (!on()) return;
        show(view, winner == null ? pick("comm.draw") : pick("comm.win", winner),
                1800, winner == null ? "draw" : "win");
    }

    private static String pick(String key, Object... args) {
        String[] choices = I18n.t(key, args).split("\\|");
        return choices[RANDOM.nextInt(choices.length)].trim();
    }

    /** Writes the line, then plays the recording for each of the moments named. */
    private static void show(TextView view, String line, int delayMillis, String... moments) {
        view.setText(line);
        view.setVisibility(View.VISIBLE);
        stop();
        if (!voiceOn()) return;
        Context context = view.getContext().getApplicationContext();
        for (String moment : moments) {
            int clip = recording(context, moment);
            if (clip != 0) queue.add(clip);
        }
        if (!queue.isEmpty()) handler.postDelayed(() -> next(context), delayMillis);
    }

    /**
     * One of res/raw/comm_(language)_(moment)_1, _2, _3... picked at random, or 0 if there are
     * none. To give a language a voice, just add files with these names: no code changes.
     */
    private static int recording(Context context, String moment) {
        String prefix = "comm_" + I18n.currentLanguage() + "_" + moment + "_";
        List<Integer> found = new ArrayList<>();
        for (int n = 1; ; n++) {
            int id = context.getResources().getIdentifier(prefix + n, "raw", context.getPackageName());
            if (id == 0) break;
            found.add(id);
        }
        return found.isEmpty() ? 0 : found.get(RANDOM.nextInt(found.size()));
    }

    private static void next(Context context) {
        if (player != null) player.release();
        player = null;
        Integer clip = queue.poll();
        if (clip == null) return;
        player = MediaPlayer.create(context, clip);
        if (player == null) return;
        player.setVolume(Sounds.volume() / 100f, Sounds.volume() / 100f);
        player.setOnCompletionListener(p -> next(context));
        player.start();
    }

    static void clear(TextView view) {
        view.setText("");
        view.setVisibility(View.GONE);
        stop();
    }

    static void stop() {
        handler.removeCallbacksAndMessages(null);
        queue.clear();
        if (player != null) player.release();
        player = null;
    }
}
