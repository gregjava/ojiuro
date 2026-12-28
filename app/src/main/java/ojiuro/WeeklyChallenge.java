package ojiuro;

import java.util.List;

/**
 * The rules of the weekly challenge, written so that the server can repeat them exactly
 * (server/weekly_verify.php). The position depends only on the week and the AI has no chance in
 * it, so a list of the player's moves fully decides the score.
 *
 * Any change here must be made in the PHP file too.
 */
public final class WeeklyChallenge {
    /** A challenge that never settles is stopped after this many turns (both sides counted). */
    public static final int MAX_TURNS = 200;
    private static final int DEPTH = 4;

    private WeeklyChallenge() {}

    public static long week(long millis) { return millis / (7 * 86_400_000L); }

    /** The 12 pots at the start of a week: 14-30 seeds, no pot above 3, at least 3 choices. */
    public static int[] position(long week) {
        long x = (week * 1000003L + 12345L) % 2147483647L;
        while (true) {
            int[] seeds = new int[12];
            x = x * 48271L % 2147483647L;
            int total = 14 + (int) (x % 17);
            for (int placed = 0; placed < total; ) {
                x = x * 48271L % 2147483647L;
                int pot = (int) (x % 12);
                if (seeds[pot] < 3) { seeds[pot]++; placed++; }
            }
            GameState start = state(seeds);
            if (!start.isTerminal() && start.getLegalMoves().size() >= 3) return seeds;
        }
    }

    private static GameState state(int[] seeds) {
        Player p1 = new Player(1, 0, 5, false);
        Player p2 = new Player(2, 6, 11, true);
        Board board = new Board();
        board.setPlayers(p1, p2);
        for (int i = 0; i < 12; i++) board.getPot(i).setSeeds(seeds[i]);
        return new GameState(board, java.util.Arrays.asList(p1, p2), p1);
    }

    /** The AI's move (player 2): four turns ahead, the lowest pot winning a tie. */
    public static int aiMove(GameState position) {
        int best = -1, bestValue = Integer.MIN_VALUE;
        for (int move : position.getLegalMoves()) {
            int value = search(position.simulateMove(move), DEPTH - 1);
            if (value > bestValue) { bestValue = value; best = move; }
        }
        return best;
    }

    /** The AI's lead, counting the seeds left in each side's pots. */
    private static int search(GameState s, int depth) {
        List<Integer> moves = depth == 0 ? java.util.Collections.<Integer>emptyList() : s.getLegalMoves();
        if (moves.isEmpty()) {
            int lead = s.getCaptured(1) - s.getCaptured(0);
            for (int i = 0; i < 12; i++) lead += i >= 6 ? s.getSeedsAt(i) : -s.getSeedsAt(i);
            return lead;
        }
        boolean ai = s.getCurrentPlayer() == 1;
        int best = ai ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        for (int move : moves) {
            int value = search(s.simulateMove(move), depth - 1);
            best = ai ? Math.max(best, value) : Math.min(best, value);
        }
        return best;
    }

    /** Replays the player's moves. Returns the score, or -1 if they are not a finished game. */
    public static int replay(long week, List<Integer> playerMoves) {
        GameState s = state(position(week));
        int used = 0;
        for (int turn = 0; turn < MAX_TURNS && !s.isTerminal(); turn++) {
            int move;
            if (s.getCurrentPlayer() == 0) {
                if (used >= playerMoves.size()) return -1;
                move = playerMoves.get(used++);
                if (!s.getLegalMoves().contains(move)) return -1;
            } else {
                move = aiMove(s);
            }
            s = s.simulateMove(move);
        }
        return used == playerMoves.size() ? s.getCaptured(0) : -1;
    }
}
