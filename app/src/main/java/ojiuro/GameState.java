package ojiuro;

import java.util.*;

/**
 * Lightweight, copyable simulation of a Ojiuro round used by MCTS.
 * Sows with {@link Rules}, the same code as the game itself:
 *  - a pot reaching 4 mid-sow is captured by the pot's OWNER;
 *  - a pot reaching 4 with the LAST seed is captured by the MOVER;
 *  - after any capture, if exactly 4 seeds remain on the board the capturer takes them;
 *  - a round ends when 0 or 4 seeds remain, or every remaining seed sits in one owner's pots.
 */
public class GameState implements java.io.Serializable {
    private static final long serialVersionUID = 3L;
    private static final int POTS = 12;

    private final int[] board;
    private int currentPlayerIdx;
    private final int[] capturedSeeds;
    private final int[] pStart;
    private final int[] pEnd;
    private final int numPlayers;

    public GameState(Board initialBoard, List<Player> players, Player current) {
        this.numPlayers = players.size();
        this.board = new int[POTS];
        for (int i = 0; i < POTS; i++) board[i] = initialBoard.getPot(i).getSeeds();
        this.capturedSeeds = new int[numPlayers];
        this.pStart = new int[numPlayers];
        this.pEnd = new int[numPlayers];
        for (int i = 0; i < numPlayers; i++) {
            Player p = players.get(i);
            capturedSeeds[i] = p.getCapturedSeeds();
            pStart[i] = p.getStartIndex();
            pEnd[i] = p.getEndIndex();
        }
        this.currentPlayerIdx = Math.max(0, players.indexOf(current));
    }

    private GameState(GameState o) {
        this.board = o.board.clone();
        this.currentPlayerIdx = o.currentPlayerIdx;
        this.capturedSeeds = o.capturedSeeds.clone();
        this.pStart = o.pStart;
        this.pEnd = o.pEnd;
        this.numPlayers = o.numPlayers;
    }

    public List<Integer> getLegalMoves() {
        List<Integer> moves = new ArrayList<>();
        if (isTerminal()) return moves;
        for (int i = pStart[currentPlayerIdx]; i <= pEnd[currentPlayerIdx]; i++) {
            if (board[i] > 0) moves.add(i);
        }
        return moves;
    }

    public GameState simulateMove(int move) {
        GameState next = new GameState(this);
        next.applyMove(move);
        return next;
    }

    private int ownerOf(int pot) {
        for (int i = 0; i < numPlayers; i++) if (pot >= pStart[i] && pot <= pEnd[i]) return i;
        return -1;
    }

    private void applyMove(int move) {
        int[] gained = new int[numPlayers];
        Rules.sow(board, move, currentPlayerIdx, this::ownerOf, gained, (type, pot, seeds) -> {});
        for (int i = 0; i < numPlayers; i++) capturedSeeds[i] += gained[i];

        // Advance to next player with moves
        for (int step = 0; step < numPlayers; step++) {
            currentPlayerIdx = (currentPlayerIdx + 1) % numPlayers;
            if (hasMoves(currentPlayerIdx)) break;
        }
    }

    private boolean hasMoves(int p) {
        for (int i = pStart[p]; i <= pEnd[p]; i++) if (board[i] > 0) return true;
        return false;
    }

    private int totalSeeds() {
        int t = 0;
        for (int s : board) t += s;
        return t;
    }

    /** Same condition as Game.isEndOfRound(). */
    public boolean isTerminal() {
        int total = totalSeeds();
        if (total == 0 || total == 4) return true;
        int lastOwner = -2;
        for (int i = 0; i < POTS; i++) {
            if (board[i] > 0) {
                int o = ownerOf(i);
                if (lastOwner == -2) lastOwner = o;
                else if (o != lastOwner) return false;
            }
        }
        return true;
    }

    /**
     * Score in [-1, 1] for the given player: normalised margin over the best opponent,
     * counting seeds still on the board for their pot owners (as handleRoundEnd does).
     */
    public double getResult(int playerIdx) {
        if (playerIdx < 0 || playerIdx >= numPlayers) return 0;
        int[] totals = new int[numPlayers];
        for (int i = 0; i < numPlayers; i++) totals[i] = capturedSeeds[i];
        for (int pot = 0; pot < POTS; pot++) {
            int o = ownerOf(pot);
            if (o >= 0) totals[o] += board[pot];
        }
        int bestOther = Integer.MIN_VALUE;
        for (int i = 0; i < numPlayers; i++) if (i != playerIdx) bestOther = Math.max(bestOther, totals[i]);
        if (bestOther == Integer.MIN_VALUE) return 0;
        return Math.max(-1.0, Math.min(1.0, (totals[playerIdx] - bestOther) / 24.0));
    }

    public int getCurrentPlayer() { return currentPlayerIdx; }
    public int getCaptured(int playerIdx) {
        if (playerIdx < 0 || playerIdx >= numPlayers) return 0;
        return capturedSeeds[playerIdx]; 
    }
    public int[] getBoardSeeds() { return board.clone(); }
    public int getSeedsAt(int potIndex) { return (potIndex < 0 || potIndex >= POTS) ? 0 : board[potIndex]; }
}