/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package ojiuro;

import java.util.*;

/**
 * Enhanced AI Player with progressive difficulty tiers and elastic strength.
 * Works with any number of players (1-4).
 * 
 * @author GregJava
 * @version 2.0.0
 */
public class AIPlayer implements java.io.Serializable {
    private static final long serialVersionUID = 1L;
    
    private MCTS mcts;
    private DRLStrengthRegulator regulator;
    private int gamesWon;
    private int gamesPlayed;
    private Random random;
    
    public AIPlayer(double initialStrength) {
        this.regulator = new DRLStrengthRegulator(initialStrength);
        this.mcts = new MCTS(initialStrength);
        this.gamesWon = 0;
        this.gamesPlayed = 0;
        this.random = new Random();
    }
    
    /**
     * How often the AI plays its searched move at a given strength. Very Easy stays nearly
     * random (0-24%); Easy starts around half and Expert reaches 100%.
     */
    public static double bestMoveChance(double strength) {
        return strength < 0.25 ? Math.max(0, strength) : Math.min(1.0, 0.25 + 0.75 * strength);
    }

    public int getMove(Game game, Player aiPlayer, Board board) {
        try {
            List<Integer> validMoves = new ArrayList<>();
            for (int i = aiPlayer.getStartIndex(); i <= aiPlayer.getEndIndex(); i++) {
                if (board.getPot(i).getSeeds() > 0) validMoves.add(i);
            }
            if (validMoves.isEmpty()) return -1;

            // The rest of the time the AI plays any legal move: this is what lets a person beat it
            if (random.nextDouble() >= bestMoveChance(regulator.getStrength())) {
                return validMoves.get(random.nextInt(validMoves.size()));
            }

            GameState currentState = new GameState(board, game.getPlayers(), aiPlayer);
            int timeLimit = 300 + (int)(2700 * mcts.getStrength());
            int move = mcts.getBestMove(currentState, timeLimit);
            
            if (move == -1 || !validMoves.contains(move)) {
                move = getSmartFallbackMove(game, aiPlayer, board, validMoves);
            }
            return move;
        } catch (Exception e) {
            System.err.println("AI search failed, using fallback: " + e);
            try {
                return getSmartFallbackMove(game, aiPlayer, board, new ArrayList<>());
            } catch (Exception again) {
                return -1;
            }
        }
    }
    
    private int getSmartFallbackMove(Game game, Player aiPlayer, Board board, List<Integer> validMoves) {
        if (validMoves.isEmpty()) {
            for (int i = aiPlayer.getStartIndex(); i <= aiPlayer.getEndIndex(); i++) {
                if (board.getPot(i).getSeeds() > 0) validMoves.add(i);
            }
        }
        if (validMoves.isEmpty()) return -1;
        GameState state = new GameState(board, game.getPlayers(), aiPlayer);
        int me = state.getCurrentPlayer();
        int best = validMoves.get(0);
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int m : validMoves) {
            double score = state.simulateMove(m).getResult(me) + random.nextDouble() * 1e-6;
            if (score > bestScore) { bestScore = score; best = m; }
        }
        return best;
    }

    public void recordGameResult(boolean won, double opponentStrength) {
        recordGameResult(won ? 1.0 : -1.0);
    }

    /** @param reward +1 win, 0 draw, -1 loss */
    public void recordGameResult(double reward) {
        gamesPlayed++;
        if (reward > 0) gamesWon++;
        System.out.printf("🤖 AI Strength: %.4f | Wins: %d/%d%n", 
                regulator.getStrength(), gamesWon, gamesPlayed);
    }
    
    public void setStrength(double s) {
        regulator.setStrength(s);
        mcts.setStrength(s);
    }

    public double getCurrentStrength() { return regulator.getStrength(); }
    
    public void reinitializeAfterLoad() {
        this.random = new Random();
        this.mcts = new MCTS(regulator.getStrength());
    }
}