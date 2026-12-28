/**
 * Dynamic Reinforcement Learning strength regulator.
 * Adjusts AI strength within its current tier based on recent performance.
 * Reward is +1 for a win, -1 for a loss, 0 for a draw.
 */
package ojiuro;

/**
 *
 * @author GregJava
 * @since  17/10/25
 * @version 0.0.1
 */
public class DRLStrengthRegulator implements java.io.Serializable {
    private static final long serialVersionUID = 1L;

    private double strength;
    private double minTier;
    private double maxTier;
    private final double learningRate;
    private final double momentum;
    private double lastAdjustment;

    public DRLStrengthRegulator(double initialStrength) {
        this.strength = initialStrength;
        this.learningRate = 0.005;
        this.momentum = 0.9;
        this.lastAdjustment = 0.0;
        updateTierBounds();
    }

    private void updateTierBounds() {
        if (strength < 0.25) {
            minTier = 0.0; maxTier = 0.24;
        } else if (strength < 0.45) {
            minTier = 0.25; maxTier = 0.44;
        } else if (strength < 0.65) {
            minTier = 0.45; maxTier = 0.64;
        } else if (strength < 0.85) {
            minTier = 0.65; maxTier = 0.84;
        } else {
            minTier = 0.85; maxTier = 1.0;
        }
    }

    /**
     * Adjusts strength based on the result of a game.
     * @param reward +1 for win, -1 for loss, 0 for draw.
     */
    public double regulate(double reward) {
        // Apply momentum to smooth out erratic swings
        double adjustment = (reward * learningRate) + (lastAdjustment * momentum);
        lastAdjustment = adjustment;
        
        strength += adjustment;
        
        // Clamp to current tier bounds
        strength = Math.max(minTier, Math.min(maxTier, strength));
        
        updateTierBounds();
        return strength;
    }

    public double getStrength() { return strength; }
    public void setStrength(double s) { 
        this.strength = s; 
        updateTierBounds();
    }
}