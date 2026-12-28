/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package ojiuro;

/**
 * Enhanced Player class with support for 1-4 players.
 * Each player has a number (1-4), a range of owned pots, and an AI flag.
 * @author GregJava
 * @version 2.0.0
 */
public class Player implements java.io.Serializable {
    private static final long serialVersionUID = 1L;
    
    private final int playerNumber;    // 1, 2, 3, or 4
    private int startIndex;
    private int endIndex;
    private int capturedSeeds;
    private final boolean isAI;
    private String name;
    
    /**
     * Constructs a new Player.
     * 
     * @param playerNumber the player's number (1-4), used for color and identity
     * @param startIndex   first pot index owned by this player
     * @param endIndex     last pot index owned by this player
     * @param isAI         true if this player is controlled by the AI
     */
    public Player(int playerNumber, int startIndex, int endIndex, boolean isAI) {
        this.playerNumber = playerNumber;
        this.startIndex = startIndex;
        this.endIndex = endIndex;
        this.capturedSeeds = 0;
        this.isAI = isAI;
        this.name = "Player " + playerNumber;
    }
    
    // ---------- Getters ----------
    
    public String getName() { return name; }
    public void setName(String name) { 
        if (name != null && !name.trim().isEmpty()) this.name = name.trim(); 
    }
    
    public int getPlayerNumber() {
        return playerNumber;
    }
    
    public boolean isAI() {
        return isAI;
    }
    
    public int getStartIndex() {
        return startIndex;
    }
    
    public int getEndIndex() {
        return endIndex;
    }
    
    public int getCapturedSeeds() {
        return capturedSeeds;
    }
    
    /**
     * Alias for getCapturedSeeds().
     */
    public int getCaptured() {
        return capturedSeeds;
    }
    
    /**
     * @return the number of pots currently owned by this player.
     */
    public int getPotCount() {
        return endIndex - startIndex + 1;
    }
    
    // ---------- Mutators ----------
    
    public void captureSeeds(int amount) {
        this.capturedSeeds += amount;
    }
    
    /**
     * Alias for captureSeeds().
     */
    public void capture(int amount) {
        this.capturedSeeds += amount;
    }
    
    public void clearCaptured() {
        this.capturedSeeds = 0;
    }
    
    public void setPotRange(int start, int end) {
        this.startIndex = start;
        this.endIndex = end;
    }
    
    /**
     * Set captured seeds directly (for undo/replay functionality).
     */
    public void setCapturedSeeds(int amount) {
        this.capturedSeeds = amount;
    }
    
    // ---------- Convenience ----------
    
    /**
     * Returns true if the given pot index is owned by this player.
     */
    public boolean ownsPot(int potIndex) {
        return potIndex >= startIndex && potIndex <= endIndex;
    }
    
    /**
     * Checks if the player has any seeds in their pots.
     */
    public boolean hasSeeds(Board board) {
        for (int i = startIndex; i <= endIndex; i++) {
            if (board.getPot(i).getSeeds() > 0) {
                return true;
            }
        }
        return false;
    }
    
    @Override
    public String toString() {
        return String.format("Player %d[pots: %d-%d, captured: %d, AI: %s]",
            playerNumber, startIndex, endIndex, capturedSeeds, isAI ? "yes" : "no");
    }
}