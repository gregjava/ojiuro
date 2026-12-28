package ojiuro;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Deterministic "puzzle of the day": every player in the world gets the same position on the same
 * date. The player (Player 1) picks one move; moves are graded by a two-ply look-ahead (their move,
 * then the opponent's best reply) using the rule-faithful {@link GameState}.
 */
public final class DailyPuzzle {
    public enum Grade {
        PERFECT("🟩"), GOOD("🟨"), MISS("🟥");
        public final String emoji;
        Grade(String e) { emoji = e; }
    }

    public static final LocalDate EPOCH = LocalDate.of(2026, 1, 1);
    private static final double GOOD_TOLERANCE = 0.12;

    private final LocalDate date;
    private final int[] seeds = new int[12];
    private final double[] value = new double[12];
    private int bestMove = -1;
    private double bestValue = Double.NEGATIVE_INFINITY;

    private DailyPuzzle(LocalDate date) { this.date = date; }

    public static DailyPuzzle forDate(LocalDate date) {
        DailyPuzzle p = new DailyPuzzle(date);
        Random rng = new Random(date.toEpochDay() * 0x9E3779B97F4A7C15L + 0xC0FFEEL);
        for (int attempt = 0; attempt < 5000; attempt++) {
            if (p.tryGenerate(rng)) return p;
        }
        p.tryGenerate(rng, true);   // extremely unlikely: accept whatever we have
        return p;
    }

    private boolean tryGenerate(Random rng) { return tryGenerate(rng, false); }

    private boolean tryGenerate(Random rng, boolean force) {
        Arrays.fill(seeds, 0);
        int total = 14 + rng.nextInt(17);                 // 14..30 seeds on the board
        for (int placed = 0; placed < total; ) {
            int pot = rng.nextInt(12);
            if (seeds[pot] < 3) { seeds[pot]++; placed++; }   // never start a pot at 4
        }
        GameState gs = toState();
        List<Integer> legal = gs.getLegalMoves();
        if (!force && (gs.isTerminal() || legal.size() < 3)) return false;

        Arrays.fill(value, Double.NaN);
        double second = Double.NEGATIVE_INFINITY, worst = Double.POSITIVE_INFINITY;
        bestValue = Double.NEGATIVE_INFINITY;
        bestMove = -1;
        for (int m : legal) {
            double v = evaluate(gs.simulateMove(m));
            value[m] = v;
            worst = Math.min(worst, v);
            if (v > bestValue) { second = bestValue; bestValue = v; bestMove = m; }
            else if (v > second) { second = v; }
        }
        // Require a clear best move and a meaningful spread so there is something to find.
        return force || (bestValue - second >= 0.08 && bestValue - worst >= 0.2);
    }

    /** Player 1's score after the opponent's best reply (or immediately, if the round ended). */
    private static double evaluate(GameState afterMove) {
        if (afterMove.isTerminal() || afterMove.getCurrentPlayer() == 0) return afterMove.getResult(0);
        double min = Double.POSITIVE_INFINITY;
        for (int reply : afterMove.getLegalMoves()) {
            min = Math.min(min, afterMove.simulateMove(reply).getResult(0));
        }
        return min == Double.POSITIVE_INFINITY ? afterMove.getResult(0) : min;
    }

    public GameState toState() {
        Player p1 = new Player(1, 0, 5, false);
        Player p2 = new Player(2, 6, 11, false);
        Board b = new Board();
        b.setPlayers(p1, p2);
        for (int i = 0; i < 12; i++) b.getPot(i).setSeeds(seeds[i]);
        return new GameState(b, java.util.Arrays.asList(p1, p2), p1);
    }

    public LocalDate date() { return date; }
    public int number() { return (int) ChronoUnit.DAYS.between(EPOCH, date) + 1; }
    public int[] seeds() { return seeds.clone(); }
    public int bestMove() { return bestMove; }

    public boolean isLegal(int pot) { return pot >= 0 && pot < 12 && !Double.isNaN(value[pot]); }

    /** Grades a move, or returns null if it is not a legal Player 1 move. */
    public Grade grade(int pot) {
        if (!isLegal(pot)) return null;
        double v = value[pot];
        if (v >= bestValue - 1e-9) return Grade.PERFECT;
        return v >= bestValue - GOOD_TOLERANCE ? Grade.GOOD : Grade.MISS;
    }

    /**
     * Consecutive days solved, counting back from today. If today is not solved yet the streak is
     * still alive (it runs up to yesterday), so it only resets after a full day is missed.
     */
    public static int streak(LocalDate today, java.util.function.Predicate<LocalDate> solved) {
        LocalDate d = solved.test(today) ? today : today.minusDays(1);
        int n = 0;
        while (!d.isBefore(EPOCH) && solved.test(d)) { n++; d = d.minusDays(1); }
        return n;
    }

    public String shareText(List<Grade> attempts) {
        StringBuilder sb = new StringBuilder("🧩 Ojiuro Daily #").append(number()).append('\n');
        for (Grade g : attempts) sb.append(g.emoji);
        return sb.append("  (").append(attempts.size()).append("/3)").toString();
    }
}
