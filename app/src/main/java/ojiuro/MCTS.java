package ojiuro;

import java.util.*;

/**
 * Monte-Carlo Tree Search with heuristic rollouts.
 * Scores are stored from the perspective of the player who made the move INTO each node,
 * so UCT at a parent always maximises the parent's mover (works for 2-4 players).
 */
public class MCTS implements java.io.Serializable {
    private static final long serialVersionUID = 2L;
    private static final double EXPLORATION = 1.41;
    private static final int MAX_ROLLOUT_MOVES = 1000;

    private final Random random = new Random();
    private double strength;

    public MCTS(double strength) {
        this.strength = clamp(strength);
    }

    public int getBestMove(GameState initialState, int timeLimitMs) {
        MCTSNode root = new MCTSNode(initialState);
        if (root.getState().getLegalMoves().isEmpty()) return -1;

        long endTime = System.currentTimeMillis() + timeLimitMs;
        int maxIterations = (int) (2000 + 5000 * strength); // Increased iterations for stronger play

        for (int it = 0; it < maxIterations && System.currentTimeMillis() < endTime; it++) {
            MCTSNode node = select(root);
            if (!node.isFullyExpanded()) node = expand(node);
            GameState end = rollout(node.getState());
            backpropagate(node, end);
        }
        return getBestMoveByVisits(root);
    }

    private MCTSNode select(MCTSNode node) {
        while (node.isFullyExpanded() && !node.isLeaf()) node = selectBestChild(node);
        return node;
    }

    private MCTSNode selectBestChild(MCTSNode node) {
        MCTSNode best = null;
        double bestValue = Double.NEGATIVE_INFINITY;
        double logN = Math.log(Math.max(1, node.getVisits()));
        for (MCTSNode c : node.getChildren()) {
            double v = (c.getVisits() == 0) ? Double.POSITIVE_INFINITY
                    : c.getTotalScore() / c.getVisits() + EXPLORATION * Math.sqrt(logN / c.getVisits());
            if (v > bestValue) { bestValue = v; best = c; }
        }
        return best;
    }

    private MCTSNode expand(MCTSNode node) {
        int move = node.pollUntriedMove();
        if (move < 0) return node;
        MCTSNode child = new MCTSNode(node.getState().simulateMove(move), node, move);
        node.getChildren().add(child);
        return child;
    }

    private GameState rollout(GameState state) {
        int guard = 0;
        while (guard++ < MAX_ROLLOUT_MOVES) {
            List<Integer> moves = state.getLegalMoves();
            if (moves.isEmpty()) break;
            int best = -1, bestVal = 0;
            for (int m : moves) {
                int v = captureValue(state, m);
                if (v > bestVal) { bestVal = v; best = m; }
            }
            state = state.simulateMove(best >= 0 ? best : moves.get(random.nextInt(moves.size())));
        }
        return state;
    }

    private int captureValue(GameState state, int move) {
        int seeds = state.getSeedsAt(move);
        if (seeds == 0) return 0;
        int landing = (move + seeds) % 12;
        int offset = (landing - move + 12) % 12;                 // distance of landing pot from origin
        int laps = seeds / 12;
        int extra = (offset >= 1 && offset <= seeds % 12) ? 1 : 0;
        int base = (landing == move) ? 0 : state.getSeedsAt(landing);   // origin pot starts empty
        return (base + laps + extra) == 4 ? 4 : 0;
    }

    private void backpropagate(MCTSNode node, GameState end) {
        while (node != null) {
            node.incrementVisits();
            if (node.getMoverIdx() >= 0) node.addScore(end.getResult(node.getMoverIdx()));
            node = node.getParent();
        }
    }

    private int getBestMoveByVisits(MCTSNode root) {
        MCTSNode best = null;
        for (MCTSNode c : root.getChildren()) {
            if (best == null || c.getVisits() > best.getVisits()
                    || (c.getVisits() == best.getVisits() && c.getTotalScore() > best.getTotalScore())) best = c;
        }
        return best != null ? best.getMove() : -1;
    }

    private static double clamp(double s) { return Math.max(0.1, Math.min(1.0, s)); }
    public void setStrength(double s) { this.strength = clamp(s); }
    public double getStrength() { return strength; }
}