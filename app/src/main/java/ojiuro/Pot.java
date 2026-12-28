/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package ojiuro;

/**
 *
 * @author GregJava
 * @since  16/10/25
 * @version 0.0.1
 */
public class Pot implements java.io.Serializable {
    private int seeds;
    private Player owner;

    public Pot(int seeds) {
        this.seeds = seeds;
    }
    
    public Player getOwner(){
        return owner;
    }
    
    public void setOwner(Player owner){
        this.owner = owner;
    }

    public int getSeeds() {
        return seeds;
    }

    public void setSeeds(int seeds) {
        this.seeds = seeds;
    }

    public void addSeed() {
        seeds++;
    }

    public int takeSeeds() {
        int taken = seeds;
        seeds = 0;
        return taken;
    }
}