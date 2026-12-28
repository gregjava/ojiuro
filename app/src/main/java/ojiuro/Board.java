/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package ojiuro;

import java.util.List;

/**
 * Board holds the 12 pots and assigns ownership based on the player configuration.
 * Supports 1-4 players.
 * 
 * @author GregJava
 * @version 2.0.0
 */
public class Board implements java.io.Serializable {
    private static final long serialVersionUID = 1L;
    
    private final Pot[] pots = new Pot[12];
    
    public Board() {
        for (int i = 0; i < 12; i++) {
            pots[i] = new Pot(4);
        }
    }

    public Pot getPot(int index) {
        return pots[index % 12];
    }
        
    public int getPotCount() {
        return pots.length;
    }
    
    /**
     * Returns the player number (1-based) of the owner of the given pot,
     * or -1 if the pot has no owner assigned.
     */
    public int getOwner(int index) {
        Pot pot = pots[index % 12];
        if (pot.getOwner() == null) {
            return -1;
        }
        return pot.getOwner().getPlayerNumber();
    }
    
    public Pot[] getPots() {
        return pots;
    }
    
    public void clearBoard() {
        for (Pot pot : pots) {
            pot.setSeeds(0);
        }
    }
    
    /**
     * Assign pot ownership for any number of players (1-4).
     * Each player's startIndex/endIndex defines their owned pots.
     * Any pots not assigned will have null owner.
     */
    public void setPlayers(List<Player> players) {
        for (Pot pot : pots) pot.setOwner(null);
        for (Player player : players) {
            for (int i = player.getStartIndex(); i <= player.getEndIndex(); i++) {
                if (i >= 0 && i < 12) pots[i].setOwner(player);
            }
        }
    }
    
    /**
     * Convenience overload for 2-player games.
     */
    public void setPlayers(Player p1, Player p2) {
        setPlayers(java.util.Arrays.asList(p1, p2));
    }
    
    public void display() {
        System.out.println("Board:");
        for (int i = 0; i < 12; i++) {
            System.out.print("[" + pots[i].getSeeds() + "] ");
        }
        System.out.println();
    }
}