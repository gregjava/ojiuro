package ojiuro;

import java.util.List;

/**
 * Works out which player each CAPTURE event of a turn belongs to, mirroring
 * {@link Game#processTurnLogic(int)}: a pot completed mid-sow goes to the pot's owner, a pot
 * completed by the last seed goes to the mover, and the 8-seed bonus goes to whoever made the
 * capture just before it. Used so the score label can step up as captures animate.
 */
public final class ScoreAttribution {
    private ScoreAttribution() {}

    /** @return per-event player index (into players) for CAPTURE events, -1 for everything else. */
    public static int[] capturers(List<Game.SowEvent> events, List<Player> players, int moverIdx) {
        int[] out = new int[events.size()];
        java.util.Arrays.fill(out, -1);
        int last = -1;
        int hand = 0;     // seeds the sower is still holding: more than 0 means "mid-sow"
        for (int i = 0; i < events.size(); i++) {
            Game.SowEvent e = events.get(i);
            if (e.type == Game.SowEvent.Type.PICKUP) hand = e.seedCount;
            if (e.type == Game.SowEvent.Type.DROP) hand--;
            if (e.type != Game.SowEvent.Type.CAPTURE) continue;
            boolean prevIsCapture = i > 0 && events.get(i - 1).type == Game.SowEvent.Type.CAPTURE;
            int idx;
            if (prevIsCapture) {
                idx = last;
            } else if (hand > 0) {
                idx = -1;
                for (int p = 0; p < players.size(); p++) if (players.get(p).ownsPot(e.potIndex)) { idx = p; break; }
            } else {
                idx = moverIdx;
            }
            out[i] = idx;
            last = idx;
        }
        return out;
    }
}
