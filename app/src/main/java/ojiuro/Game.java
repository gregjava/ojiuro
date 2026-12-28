/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package ojiuro;

import java.io.*;
import java.util.*;

/**
 * Enhanced Game class with 1-4 player support, undo, replay, statistics,
 * elastic AI, and save/load functionality.
 * 
 * @author GregJava
 * @version 2.2.1
 */
public class Game implements java.io.Serializable {
    private static final long serialVersionUID = 5L;
    
    // ---------- Core state ----------
    private final Board board;
    private final List<Player> players;
    private final int numPlayers;
    private Player currentPlayer;
    private Player roundStarter;
    
    // ---------- AI (keyed by player number 2..4) ----------
    private final Map<Integer, AIPlayer> aiPlayers;
    private String aiDifficulty = "medium";
    private boolean vsAI = true;
    
    // ---------- Game flags ----------
    private boolean animationInProgress = false;
    private boolean gameOverFlag = false;
    private boolean soundEnabled = true;
    protected boolean tutorialMode = false;
    
    // ---------- Persistence / history ----------
    private final List<GameSnapshot> moveHistory;
    private final GameStatistics statistics;
    private PlayerProfile profile;
    private long gameStartMs = System.currentTimeMillis();
    private final List<GameEventListener> eventListeners;
    private transient Scanner input;

    private boolean roundRecorded;   // handleRoundEnd can run twice for one round
    
    // ============================================================
    // CONSTRUCTOR
    // ============================================================
    
    public Game(int numPlayers, boolean[] isAI, String[] difficulties) {
        if (numPlayers < 1 || numPlayers > 4) {
            throw new IllegalArgumentException("numPlayers must be 1-4");
        }
        this.numPlayers = numPlayers;
        
        board = new Board();
        players = new ArrayList<>();
        aiPlayers = new HashMap<>();
        
        // Load profile before creating AIs so they can inherit persisted strength
        profile = PlayerProfile.loadFromFile(StoragePaths.forFile("ojiuro_profile.dat"));
        
        int potsPerPlayer = 12 / numPlayers;
        
        for (int i = 0; i < numPlayers; i++) {
            int start = i * potsPerPlayer;
            int end = start + potsPerPlayer - 1;
            Player p = new Player(i + 1, start, end, isAI[i]);
            players.add(p);
            
            if (isAI[i]) {
                // Resume at the strength tuned for this difficulty
                aiPlayers.put(i + 1, new AIPlayer(profile.getAiLevel(difficulties[i])));
            }
        }
        
        board.setPlayers(players);
        currentPlayer = players.get(0);
        roundStarter = players.get(0);
        
        this.vsAI = !aiPlayers.isEmpty();
        this.aiDifficulty = difficulties.length > 0 ? difficulties[numPlayers > 1 ? 1 : 0] : "medium";
        
        input = new Scanner(System.in);
        moveHistory = new ArrayList<>();
        statistics = new GameStatistics();
        statistics.loadFromFile(StoragePaths.forFile("ojiuro_stats.properties"));
        eventListeners = new ArrayList<>();
        gameOverFlag = false;
    }
    
    public Game(boolean vsAI, String aiDifficulty) {
        this(2, new boolean[]{false, vsAI}, new String[]{"medium", aiDifficulty});
    }
    
    public Game() {
        this(2, new boolean[]{false, true}, new String[]{"medium", "medium"});
    }
    
    // ============================================================
    // GETTERS
    // ============================================================
    
    public PlayerProfile getProfile() { return profile; }
    public String getAIDifficulty() { return aiDifficulty; }
    public boolean isTutorialMode() { return tutorialMode; }
    public Board getBoard() { return board; }
    public Player getCurrentPlayer() { return currentPlayer; }
    public List<Player> getPlayers() { return new ArrayList<>(players); }
    public int getNumPlayers() { return numPlayers; }
    public boolean isVsAI() { return vsAI; }
    public boolean isSoundEnabled() { return soundEnabled; }
    public boolean isAnimationInProgress() { return animationInProgress; }
    public boolean isGameOverFlag() { return gameOverFlag; }
    public GameStatistics getStatistics() { return statistics; }
    public List<GameSnapshot> getMoveHistory() { return new ArrayList<>(moveHistory); }
    
    public Player getPlayer1() { return players.get(0); }
    public Player getPlayer2() {
        return players.size() > 1 ? players.get(1) : null;
    }
    
    public boolean isAITurn() {
        return !gameOverFlag && currentPlayer != null && currentPlayer.isAI();
    }
    
    public int getAIMove() {
        if (!isAITurn() || gameOverFlag) return -1;
        AIPlayer ai = aiPlayers.get(currentPlayer.getPlayerNumber());
        if (ai == null) return -1;
        return ai.getMove(this, currentPlayer, board);
    }
    
    public boolean canMove(int move) {
        if (animationInProgress || gameOverFlag) return false;
        if (move < 0 || move >= 12) return false;
        if (!currentPlayer.ownsPot(move)) return false;
        return board.getPot(move).getSeeds() > 0;
    }
    
    public boolean isValidMove(int move) {
        return canMove(move);
    }
    
    // ============================================================
    // SETTERS
    // ============================================================
    
    public void setVsAI(boolean vsAI) { this.vsAI = vsAI; }
    public void setSoundEnabled(boolean enabled) { this.soundEnabled = enabled; }
    public void setAnimationInProgress(boolean b) { this.animationInProgress = b; }
    public void setTutorialMode(boolean tutorial) { this.tutorialMode = tutorial; }
    
    public void setAIDifficulty(String difficulty) {
        this.aiDifficulty = difficulty;
        for (int i = 0; i < numPlayers; i++) {
            if (players.get(i).isAI()) {
                aiPlayers.put(i + 1, new AIPlayer(profile.getAiLevel(strengthOwner(), difficulty)));
            }
        }
    }
    
    // ============================================================
    // TURN MANAGEMENT
    // ============================================================
    
    public void switchPlayer() {
        if (isGameOver() || gameOverFlag) return;
        int idx = players.indexOf(currentPlayer);
        int next = (idx + 1) % numPlayers;
        currentPlayer = players.get(next);
    }
    
    // ============================================================
    // TURN LOGIC
    // ============================================================
    
    public TurnResult processTurnLogic(int index) {
        if (gameOverFlag) return new TurnResult(new ArrayList<>(), null);

        List<SowEvent> events = new ArrayList<>();
        GameSnapshot snapshot = new GameSnapshot(board, players, currentPlayer, index);

        int[] pots = new int[12];
        for (int i = 0; i < 12; i++) pots[i] = board.getPot(i).getSeeds();
        int[] gained = new int[numPlayers];
        Rules.sow(pots, index, players.indexOf(currentPlayer), this::ownerIndex, gained,
                (type, pot, count) -> events.add(new SowEvent(type, pot, count)));
        for (int i = 0; i < 12; i++) board.getPot(i).setSeeds(pots[i]);
        for (int i = 0; i < numPlayers; i++) players.get(i).captureSeeds(gained[i]);

        if (!tutorialMode) {
            moveHistory.add(snapshot);
            statistics.recordMove();
            checkAndHandleNoMoves();
        }

        return new TurnResult(events, snapshot);
    }
    
    private int ownerIndex(int pot) {
        Player owner = board.getPot(pot).getOwner();
        if (owner != null) return players.indexOf(owner);
        for (int i = 0; i < numPlayers; i++) if (players.get(i).ownsPot(pot)) return i;
        return -1;
    }

    public void checkAndHandleNoMoves() {
        if (gameOverFlag || tutorialMode) return;
        
        int totalSeeds = getTotalSeedsOnBoard();
        if (totalSeeds != 4) return;
        
        int withMoves = 0, withoutMoves = 0;
        Player withMovesPlayer = null;
        
        for (Player p : players) {
            if (hasValidMoves(p)) { withMoves++; withMovesPlayer = p; }
            else { withoutMoves++; }
        }
        
        if (withMoves == 1 && withoutMoves == numPlayers - 1) {
            captureAllRemainingSeeds(withMovesPlayer);
            fireEvent("captureAll", -1, totalSeeds, withMovesPlayer);
        }
    }
    
    private void captureAllRemainingSeeds(Player capturingPlayer) {
        if (gameOverFlag) return;
        
        int total = 0;
        for (int i = 0; i < board.getPotCount(); i++) {
            int seeds = board.getPot(i).getSeeds();
            if (seeds > 0) {
                capturingPlayer.captureSeeds(seeds);
                total += seeds;
                board.getPot(i).setSeeds(0);
            }
        }
        
        if (isEndOfRound()) handleRoundEnd();
    }
    
    public boolean hasValidMoves(Player player) {
        for (int i = player.getStartIndex(); i <= player.getEndIndex(); i++) {
            if (i >= 0 && i < 12 && board.getPot(i).getSeeds() > 0) {
                return true;
            }
        }
        return false;
    }
    
    private int getTotalSeedsOnBoard() {
        int total = 0;
        for (int i = 0; i < board.getPotCount(); i++) total += board.getPot(i).getSeeds();
        return total;
    }
    
    // ============================================================
    // UNDO / REPLAY
    // ============================================================
    
    public boolean undoLastMove() {
        if (moveHistory.isEmpty() || animationInProgress || gameOverFlag) return false;
        GameSnapshot last = moveHistory.remove(moveHistory.size() - 1);
        restoreSnapshot(last);
        return true;
    }
    
    public void replayMove(int index) {
        if (index < 0 || index >= moveHistory.size()) return;
        restoreSnapshot(moveHistory.get(index));
    }

    /** The position as it is now, so a replay can put it back afterwards. */
    public GameSnapshot snapshot() {
        return new GameSnapshot(board, players, currentPlayer, -1);
    }

    public void restoreSnapshot(GameSnapshot snap) {
        snap.restore(board, players);
        board.setPlayers(players);      // pot ranges may differ, so re-assign owners
        currentPlayer = snap.getCurrentPlayer(players);
    }
    
    // ============================================================
    // ROUND / GAME END
    // ============================================================
    
    public boolean isEndOfRound() {
        int totalSeeds = getTotalSeedsOnBoard();
        if (totalSeeds == 0 || totalSeeds == 4) return true;
        
        Player lastOwner = null;
        for (int i = 0; i < board.getPotCount(); i++) {
            if (board.getPot(i).getSeeds() > 0) {
                Player owner = board.getPot(i).getOwner();
                if (lastOwner == null) lastOwner = owner;
                else if (owner != lastOwner) return false;
            }
        }
        return true;
    }
    
    public boolean isGameOver() {
        if (tutorialMode) return false;
        if (!isEndOfRound()) return false;
        
        for (Player p : players) {
            int pots = p.getCaptured() / 4;
            if (numPlayers == 1) {
                if (getTotalSeedsOnBoard() == 0) return true;
            } else if (numPlayers == 2) {
                if (pots < 2) return true;
            } else {
                if (pots < 1) return true;
            }
        }
        return false;
    }
    
    public void handleRoundEnd() {
        if (gameOverFlag || tutorialMode) return;
        
        fireEvent("roundEnd");
        
        for (int i = 0; i < board.getPotCount(); i++) {
            int seeds = board.getPot(i).getSeeds();
            if (seeds > 0) {
                Player owner = board.getPot(i).getOwner();
                if (owner != null) owner.captureSeeds(seeds);
                board.getPot(i).setSeeds(0);
            }
        }
        
        if (isGameOver()) {
            gameOverFlag = true;
            declareWinner();
            Player winner = getWinner();
            statistics.recordWin(winner, players.get(0));
            int mostSeeds = 0;
            for (Player pl : players) mostSeeds = Math.max(mostSeeds, pl.getCapturedSeeds());
            long durationMs = gameStartMs > 0 ? System.currentTimeMillis() - gameStartMs : 0;
            Player person = players.stream().filter(p -> !p.isAI()).findFirst().orElse(players.get(0));
            long people = players.stream().filter(p -> !p.isAI()).count();
            statistics.recordDetails(winner == person, winner == null,
                    vsAI ? aiDifficulty : "local", mostSeeds, durationMs);
            statistics.saveToFile(StoragePaths.forFile("ojiuro_stats.properties"));
            fireEvent("gameEnd", winner);
            
            for (int i = 0; i < numPlayers; i++) {
                if (players.get(i).isAI()) {
                    boolean won = (winner == players.get(i));
                    AIPlayer ai = aiPlayers.get(i + 1);
                    ai.recordGameResult(winner == null ? 0.0 : (won ? 1.0 : -1.0));
                }
            }
            
            if (vsAI && people == 1 && winner != null) {     // rating: one person against the AI
                if (!winner.isAI()) profile.recordWin(aiDifficulty);
                else profile.recordLoss();
            }
            
            // Save the entire profile (ratings + AI strengths)
            profile.saveToFile(StoragePaths.forFile("ojiuro_profile.dat"));
        }
        tuneAI();
    }

    /**
     * Whose AI strength this game uses and changes: the first person who typed their own name,
     * otherwise the signed-in account, otherwise nobody in particular.
     */
    private String strengthOwner() {
        for (Player p : players) {
            String name = p.getName();
            int n = p.getPlayerNumber();
            if (!p.isAI() && name != null && !name.trim().isEmpty()
                    && !name.equals("Player " + n) && !name.equals(I18n.t("player.n", n))) return name;
        }
        return AccountStore.name();
    }

    public double getAiLevel() { return profile.getAiLevel(strengthOwner(), aiDifficulty); }

    /** Call after the players have been named. */
    public void applyAiStrength() {
        for (AIPlayer a : aiPlayers.values()) a.setStrength(getAiLevel());
    }

    /**
     * Tunes the AI after each round. With several people, their best score is compared with
     * the best AI's.
     */
    private void tuneAI() {
        if (roundRecorded) return;
        int person = -1, ai = -1;
        for (Player p : players) {
            if (p.isAI()) ai = Math.max(ai, p.getCapturedSeeds());
            else person = Math.max(person, p.getCapturedSeeds());
        }
        if (person < 0 || ai < 0) return;
        roundRecorded = true;

        double level = profile.recordRound(strengthOwner(), aiDifficulty, person > ai ? 'W' : person < ai ? 'L' : 'T');
        for (AIPlayer a : aiPlayers.values()) a.setStrength(level);
        profile.saveToFile(StoragePaths.forFile("ojiuro_profile.dat"));
        for (GameEventListener l : eventListeners) l.onAiTuned(level);
    }

    /** What a move would do. */
    public static final class Preview {
        public int lastPot = -1;
        public final Set<Integer> capturePots = new LinkedHashSet<>();
        public int[] gains;
        public boolean endsRound;
    }

    /** Works a move out with the real turn logic, then puts the position back. Null if illegal. */
    public Preview previewMove(int index) {
        if (!canMove(index)) return null;
        GameSnapshot before = snapshot();
        boolean wasTutorial = tutorialMode;
        tutorialMode = true;          // keeps the trial move out of history, statistics and saves
        try {
            Preview view = new Preview();
            int[] had = players.stream().mapToInt(Player::getCapturedSeeds).toArray();
            for (SowEvent e : processTurnLogic(index).events) {
                if (e.type == SowEvent.Type.DROP) view.lastPot = e.potIndex;
                if (e.type == SowEvent.Type.CAPTURE) view.capturePots.add(e.potIndex);
            }
            view.gains = new int[had.length];
            for (int i = 0; i < had.length; i++) view.gains[i] = players.get(i).getCapturedSeeds() - had[i];
            view.endsRound = isEndOfRound();
            return view;
        } finally {
            tutorialMode = wasTutorial;
            restoreSnapshot(before);
        }
    }

    /** A strong suggestion for the current player. Slow: call off the screen thread. */
    public int suggestMove(GameState position) {
        return new MCTS(1.0).getBestMove(position, 1200);
    }

    private void declareWinner() {
        Player winner = getWinner();
        if (winner != null) {
            System.out.println("🎉 Player " + winner.getPlayerNumber() + " wins!");
        } else {
            System.out.println("🤝 It's a draw!");
        }
    }
    
    public Player getWinner() {
        Player best = null;
        int bestScore = -1;
        boolean tie = false;
        for (Player p : players) {
            int score = p.getCapturedSeeds();
            for (int i = p.getStartIndex(); i <= p.getEndIndex(); i++) {
                score += board.getPot(i).getSeeds();
            }
            if (score > bestScore) {
                bestScore = score;
                best = p;
                tie = false;
            } else if (score == bestScore) {
                tie = true;
            }
        }
        return tie ? null : best;
    }
    
    public void setupNextRound() {
        if (gameOverFlag) return;
        roundRecorded = false;
        
        int totalSeeds = 0;
        for (Player p : players) totalSeeds += p.getCapturedSeeds();
        
        int[] shares = new int[numPlayers];
        int remaining = 12;
        int remainingPlayers = numPlayers;
        for (int i = 0; i < numPlayers; i++) {
            int share;
            if (i == numPlayers - 1) {
                share = remaining;
            } else {
                share = (totalSeeds > 0)
                    ? Math.max(1, (players.get(i).getCapturedSeeds() * 12) / totalSeeds)
                    : remaining / remainingPlayers;
                share = Math.min(share, remaining - (remainingPlayers - 1));
                remaining -= share;
                remainingPlayers--;
            }
            shares[i] = share;
        }
        
        int start = 0;
        for (int i = 0; i < numPlayers; i++) {
            Player p = players.get(i);
            p.setPotRange(start, start + shares[i] - 1);
            start += shares[i];
            p.clearCaptured();
        }
        
        board.clearBoard();
        for (int i = 0; i < 12; i++) board.getPot(i).setSeeds(4);
        board.setPlayers(players);
        
        int idx = players.indexOf(roundStarter);
        roundStarter = players.get((idx + 1) % numPlayers);
        currentPlayer = roundStarter;
        moveHistory.clear();            // Undo must not reach back into the finished round
    }
    
    // ============================================================
    // EVENTS
    // ============================================================
    
    public interface GameEventListener {
        void onMove(int potIndex, int seeds);
        void onCapture(int potIndex, int seeds, Player player);
        void onCaptureAll(int potIndex, int seeds, Player player);
        void onRoundEnd();
        void onGameEnd(Player winner);
        /** The AI's strength on the current difficulty after a round. */
        default void onAiTuned(double level) {}
    }
    
    public void addEventListener(GameEventListener listener) {
        eventListeners.add(listener);
    }
    
    private void fireEvent(String type, Object... args) {
        for (GameEventListener l : eventListeners) {
            switch (type) {
                case "move":       l.onMove((int) args[0], (int) args[1]); break;
                case "capture":    l.onCapture((int) args[0], (int) args[1], (Player) args[2]); break;
                case "captureAll": l.onCaptureAll((int) args[0], (int) args[1], (Player) args[2]); break;
                case "roundEnd":   l.onRoundEnd(); break;
                case "gameEnd":    l.onGameEnd((Player) args[0]); break;
            }
        }
    }
    
    // ============================================================
    // INNER CLASSES: SowEvent, TurnResult, GameSnapshot
    // ============================================================
    
    public static class SowEvent {
        public enum Type { PICKUP, DROP, CAPTURE }
        public final Type type;
        public final int potIndex;
        public final int seedCount;
        
        public SowEvent(Type type, int potIndex, int seedCount) {
            this.type = type;
            this.potIndex = potIndex;
            this.seedCount = seedCount;
        }
    }
    
    public static class TurnResult {
        public final List<SowEvent> events;
        public final GameSnapshot snapshot;
        
        public TurnResult(List<SowEvent> events, GameSnapshot snapshot) {
            this.events = events;
            this.snapshot = snapshot;
        }
    }
    
    public static class GameSnapshot implements java.io.Serializable {
        private final int[] potSeeds;
        private final int[] capturedByPlayer;
        private final int currentPlayerNumber;
        private final int[] potStarts;
        private final int[] potEnds;
        private final int movePot;
        
        public GameSnapshot(Board board, List<Player> players, Player current, int movePot) {
            this.potSeeds = new int[12];
            for (int i = 0; i < 12; i++) potSeeds[i] = board.getPot(i).getSeeds();
            
            this.capturedByPlayer = new int[players.size()];
            this.potStarts = new int[players.size()];
            this.potEnds = new int[players.size()];
            for (int i = 0; i < players.size(); i++) {
                Player p = players.get(i);
                capturedByPlayer[i] = p.getCapturedSeeds();
                potStarts[i] = p.getStartIndex();
                potEnds[i] = p.getEndIndex();
            }
            this.currentPlayerNumber = current.getPlayerNumber();
            this.movePot = movePot;
        }
        
        public int[] getPotSeeds() { return potSeeds.clone(); }
        public int getMovePot() { return movePot; }
        
        public Player getCurrentPlayer(List<Player> players) {
            for (Player p : players) {
                if (p.getPlayerNumber() == currentPlayerNumber) return p;
            }
            return players.get(0);
        }
        
        public void restore(Board board, List<Player> players) {
            for (int i = 0; i < 12; i++) board.getPot(i).setSeeds(potSeeds[i]);
            for (int i = 0; i < players.size() && i < capturedByPlayer.length; i++) {
                Player p = players.get(i);
                p.setCapturedSeeds(capturedByPlayer[i]);
                p.setPotRange(potStarts[i], potEnds[i]);
            }
        }
    }
    
    // ============================================================
    // STATISTICS
    // ============================================================
    
    public static class GameStatistics implements java.io.Serializable {
        private int gamesPlayed;
        private int player1Wins;
        private int player2Wins;
        private int draws;
        private int totalMoves;
        private long totalGameTime;
        private int currentStreak;
        private int bestStreak;
        private int bestCaptures;
        /** opponent key ("easy", "hard", "local"...) -> {games, wins} for the local (first) player. */
        private final java.util.Map<String, int[]> byOpponent = new java.util.TreeMap<>();

        public void recordDetails(boolean localWon, boolean draw, String opponentKey, int mostSeeds, long durationMs) {
            String key = opponentKey == null ? "local" : opponentKey.toLowerCase();
            int[] rec = byOpponent.computeIfAbsent(key, k -> new int[2]);
            rec[0]++;
            if (localWon) { rec[1]++; currentStreak++; bestStreak = Math.max(bestStreak, currentStreak); }
            else if (!draw) { currentStreak = 0; }
            bestCaptures = Math.max(bestCaptures, mostSeeds);
            totalGameTime += Math.max(0, durationMs);
        }

        public int getBestStreak() { return bestStreak; }
        public int getBestCaptures() { return bestCaptures; }
        public long getTotalGameTimeMs() { return totalGameTime; }
        public java.util.Map<String, int[]> getRecordsByOpponent() { return new java.util.TreeMap<>(byOpponent); }

        public String formatPlayTime() {
            long mins = totalGameTime / 60000;
            return mins >= 60 ? (mins / 60) + "h " + (mins % 60) + "m" : mins + "m";
        }
        
        public void recordWin(Player winner, Player p1) {
            gamesPlayed++;
            if (winner == null) draws++;
            else if (winner == p1) player1Wins++;
            else player2Wins++;
        }
        
        public void recordMove() { totalMoves++; }
        public void recordGameTime(long ms) { totalGameTime += ms; }
        
        public String getSummary() {
            return String.format(
                "Games: %d | P1: %d | P2: %d | Draws: %d | Moves: %d",
                gamesPlayed, player1Wins, player2Wins, draws, totalMoves);
        }
        
        public void saveToFile(String filename) {
            try (FileOutputStream out = new FileOutputStream(filename)) {
                Properties p = new Properties();
                p.setProperty("gamesPlayed", String.valueOf(gamesPlayed));
                p.setProperty("player1Wins", String.valueOf(player1Wins));
                p.setProperty("player2Wins", String.valueOf(player2Wins));
                p.setProperty("draws", String.valueOf(draws));
                p.setProperty("totalMoves", String.valueOf(totalMoves));
                p.setProperty("totalGameTime", String.valueOf(totalGameTime));
                p.setProperty("currentStreak", String.valueOf(currentStreak));
                p.setProperty("bestStreak", String.valueOf(bestStreak));
                p.setProperty("bestCaptures", String.valueOf(bestCaptures));
                for (java.util.Map.Entry<String, int[]> e : byOpponent.entrySet()) {
                    p.setProperty("opp." + e.getKey() + ".games", String.valueOf(e.getValue()[0]));
                    p.setProperty("opp." + e.getKey() + ".wins", String.valueOf(e.getValue()[1]));
                }
                p.store(out, "Ojiuro Stats");
            } catch (Exception ignored) {}
        }
        
        public void loadFromFile(String filename) {
            File f = new File(filename);
            if (!f.exists()) return;
            try (FileInputStream in = new FileInputStream(f)) {
                Properties p = new Properties();
                p.load(in);
                gamesPlayed = Integer.parseInt(p.getProperty("gamesPlayed", "0"));
                player1Wins = Integer.parseInt(p.getProperty("player1Wins", "0"));
                player2Wins = Integer.parseInt(p.getProperty("player2Wins", "0"));
                draws = Integer.parseInt(p.getProperty("draws", "0"));
                totalMoves = Integer.parseInt(p.getProperty("totalMoves", "0"));
                totalGameTime = Long.parseLong(p.getProperty("totalGameTime", "0"));
                currentStreak = Integer.parseInt(p.getProperty("currentStreak", "0"));
                bestStreak = Integer.parseInt(p.getProperty("bestStreak", "0"));
                bestCaptures = Integer.parseInt(p.getProperty("bestCaptures", "0"));
                for (String name : p.stringPropertyNames()) {
                    if (name.startsWith("opp.") && name.endsWith(".games")) {
                        String key = name.substring(4, name.length() - 6);
                        byOpponent.put(key, new int[]{
                            Integer.parseInt(p.getProperty(name, "0")),
                            Integer.parseInt(p.getProperty("opp." + key + ".wins", "0"))});
                    }
                }
            } catch (Exception ignored) {}
        }
        
        public int getGamesPlayed() { return gamesPlayed; }
        public int getPlayer1Wins() { return player1Wins; }
        public int getPlayer2Wins() { return player2Wins; }
        public int getDraws() { return draws; }
    }
    
    // ============================================================
    // SERIALIZATION
    // ============================================================
    
    public void saveGame(String filename) {
        List<GameEventListener> listeners = new ArrayList<>(eventListeners);
        eventListeners.clear();
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(filename))) {
            oos.writeObject(this);
        } catch (IOException e) {
            System.out.println("Save failed: " + e.getMessage());
        } finally {
            eventListeners.addAll(listeners);
        }
    }
    
    public static Game loadGame(String filename) {
        try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(filename))) {
            return (Game) ois.readObject();
        } catch (Exception e) {
            System.out.println("Load failed: " + e.getMessage());
            return null;
        }
    }
    
    public void reinitializeAfterLoad() {
        this.gameStartMs = System.currentTimeMillis();
        this.input = new Scanner(System.in);
        this.board.setPlayers(this.players);
        this.animationInProgress = false;   // may have been saved mid-turn
        // The save file holds old copies of these; the files on disk are newer.
        this.profile = PlayerProfile.loadFromFile(StoragePaths.forFile("ojiuro_profile.dat"));
        this.statistics.loadFromFile(StoragePaths.forFile("ojiuro_stats.properties"));

        for (Player p : this.players) {
            if (p.getName() == null || p.getName().trim().isEmpty()) {
                p.setName("Player " + p.getPlayerNumber());
            }
        }

        if (this.currentPlayer != null) {
            int foundIdx = -1;
            for (int i = 0; i < this.players.size(); i++) {
                if (this.players.get(i).getPlayerNumber() == this.currentPlayer.getPlayerNumber()) {
                    foundIdx = i;
                    this.currentPlayer = this.players.get(i);
                    break;
                }
            }
            if (foundIdx == -1) this.currentPlayer = this.players.get(0);
        } else {
            this.currentPlayer = this.players.get(0);
        }

        if (this.roundStarter != null) {
            for (int i = 0; i < this.players.size(); i++) {
                if (this.players.get(i).getPlayerNumber() == this.roundStarter.getPlayerNumber()) {
                    this.roundStarter = this.players.get(i);
                    break;
                }
            }
        } else {
            this.roundStarter = this.players.get(0);
        }

        // Re-initialize AIs, using persisted DRL strength if available
        for (int i = 0; i < numPlayers; i++) {
            Player p = players.get(i);
            if (p.isAI()) {
                // Always the strength tuned since the save, not the one stored in it
                aiPlayers.put(p.getPlayerNumber(), new AIPlayer(profile.getAiLevel(strengthOwner(), aiDifficulty)));
            }
        }
    }
}