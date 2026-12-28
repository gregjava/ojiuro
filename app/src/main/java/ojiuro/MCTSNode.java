package ojiuro;

import java.util.*;

public class MCTSNode {
    private final GameState state;
    private final MCTSNode parent;
    private final List<MCTSNode> children = new ArrayList<>();
    private final List<Integer> untriedMoves;
    private final int move;
    /** Player index who made the move leading to this node (-1 for the root). */
    private final int moverIdx;
    private int visits;
    private double totalScore;

    public MCTSNode(GameState state) {
        this(state, null, -1);
    }

    public MCTSNode(GameState state, MCTSNode parent, int move) {
        this.state = state;
        this.parent = parent;
        this.move = move;
        this.moverIdx = (parent == null) ? -1 : parent.state.getCurrentPlayer();
        this.untriedMoves = new ArrayList<>(state.getLegalMoves());
        Collections.shuffle(untriedMoves);
    }

    public GameState getState() { return state; }
    public MCTSNode getParent() { return parent; }
    public List<MCTSNode> getChildren() { return children; }
    public int getVisits() { return visits; }
    public double getTotalScore() { return totalScore; }
    public int getMove() { return move; }
    public int getMoverIdx() { return moverIdx; }

    public void incrementVisits() { visits++; }
    public void addScore(double score) { totalScore += score; }

    /** Removes and returns an untried move, or -1 if none remain. */
    public int pollUntriedMove() {
        return untriedMoves.isEmpty() ? -1 : untriedMoves.remove(untriedMoves.size() - 1);
    }

    public boolean isFullyExpanded() { return untriedMoves.isEmpty(); }
    public boolean isLeaf() { return children.isEmpty(); }
}
