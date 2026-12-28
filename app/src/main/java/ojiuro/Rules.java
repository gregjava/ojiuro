package ojiuro;

import java.util.function.IntUnaryOperator;

/**
 * The sowing and capture rules of one turn, in one place. {@link Game} (what people play) and
 * {@link GameState} (what the computer searches) both use it. The server's copy is
 * server/rules.php; tests/golden.json checks that the two agree.
 */
public final class Rules {
    /** Some positions sow for ever; a turn stops after this many seeds. */
    public static final int STEP_LIMIT = 200;

    private Rules() {}

    /** Told about each step, in order. */
    public interface Log {
        void step(Game.SowEvent.Type type, int pot, int seeds);
    }

    /**
     * Plays the turn that starts at {@code from}.
     *
     * @param pots    seeds in the 12 pots; changed in place
     * @param mover   index of the player moving
     * @param ownerOf index of a pot's owner, or -1
     * @param gained  seeds captured in this turn are added here, by player index
     */
    public static void sow(int[] pots, int from, int mover, IntUnaryOperator ownerOf, int[] gained, Log log) {
        int seeds = pots[from];
        pots[from] = 0;
        log.step(Game.SowEvent.Type.PICKUP, from, seeds);

        int current = from;
        boolean sowing = true;
        int steps = 0;

        while (sowing && steps++ < STEP_LIMIT) {
            current = (current + 1) % 12;
            int here = ++pots[current];
            log.step(Game.SowEvent.Type.DROP, current, here);
            seeds--;
            int capturer = -1;

            if (seeds == 0) {
                if (here == 4) {
                    capturer = mover;
                } else if (here == 1) {
                    sowing = false;
                } else {
                    seeds = pots[current];
                    pots[current] = 0;
                    log.step(Game.SowEvent.Type.PICKUP, current, seeds);
                }
            } else if (here == 4) {
                capturer = ownerOf.applyAsInt(current);       // completed mid-sow: the owner's
            }

            if (capturer >= 0) {
                gained[capturer] += 4;
                pots[current] = 0;
                log.step(Game.SowEvent.Type.CAPTURE, current, 4);
                if (seeds == 0) sowing = false;               // completed by the last seed

                // 8-seed rule: a capture that leaves only 4 seeds in play ends the round, and the
                // capturer takes them. Seeds still in the sower's hand are in play too.
                if (total(pots) + seeds == 4) {
                    if (seeds > 0) {
                        gained[capturer] += seeds;
                        log.step(Game.SowEvent.Type.CAPTURE, current, seeds);
                        seeds = 0;
                    }
                    for (int i = 0; i < 12; i++) {
                        if (pots[i] > 0) {
                            gained[capturer] += pots[i];
                            log.step(Game.SowEvent.Type.CAPTURE, i, pots[i]);
                            pots[i] = 0;
                        }
                    }
                    sowing = false;
                }
            }
        }

        // When the step limit stops a turn, the seeds still in hand go into the last pot, so that
        // none leave the game.
        while (sowing && seeds > 0) {
            log.step(Game.SowEvent.Type.DROP, current, ++pots[current]);
            seeds--;
        }
    }

    private static int total(int[] pots) {
        int sum = 0;
        for (int s : pots) sum += s;
        return sum;
    }
}
