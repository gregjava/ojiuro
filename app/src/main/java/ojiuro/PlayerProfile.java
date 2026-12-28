package ojiuro;

import java.io.*;
import java.util.*;

public class PlayerProfile implements java.io.Serializable {
    private static final long serialVersionUID = 1L;

    public static final String[] TIERS = {"very easy", "easy", "medium", "hard", "expert"};

    private double rating;
    private int totalWins;
    private int totalGames;
    private final Map<String, Integer> winsByTier = new HashMap<>();

    /** Old format (keyed by player only). Kept so existing profiles still load; no longer read. */
    private final Map<Integer, Double> aiStrengths = new HashMap<>();

    /** Tuned AI strength per difficulty; a difficulty never played starts mid-range. */
    private Map<String, Double> aiLevels = new HashMap<>();
    /** The last two round results per difficulty, newest last: W, L or T (tie). */
    private Map<String, String> recentRounds = new HashMap<>();

    public PlayerProfile() {
        for (String t : TIERS) winsByTier.put(t, 0);
    }

    // ---- rating / wins ----

    public double getRating() { return rating; }

    public int getWins(String tier) {
        return winsByTier.getOrDefault(tier == null ? "" : tier.toLowerCase(), 0);
    }

    public void recordWin(String difficulty) {
        totalWins++;
        totalGames++;
        rating += 10.0;
        String key = difficulty == null ? "medium" : difficulty.toLowerCase();
        winsByTier.merge(key, 1, Integer::sum);
    }

    public void recordLoss() {
        totalGames++;
        rating = Math.max(0, rating - 5.0);
    }

    public int getTotalWins() { return totalWins; }
    public int getTotalGames() { return totalGames; }

    // ---- AI strength ----

    /** Each difficulty's {lowest, highest} AI strength. */
    public static double[] rangeOf(String tier) {
        switch (tierKey(tier)) {
            case "very easy": return new double[]{0.00, 0.24};
            case "easy":      return new double[]{0.25, 0.44};
            case "hard":      return new double[]{0.65, 0.84};
            case "expert":    return new double[]{0.85, 1.00};
            default:          return new double[]{0.45, 0.64};
        }
    }

    public double getAiLevel(String tier) {
        return getAiLevel("", tier);
    }

    /** The strength this person has earned; "" is the shared entry used when nobody is named. */
    public double getAiLevel(String player, String tier) {
        double[] r = rangeOf(tier);
        Double saved = aiLevels == null ? null : aiLevels.get(key(player, tier));
        // Until someone is named, the levels saved before names counted still apply.
        if (saved == null && aiLevels != null && !named()) saved = aiLevels.get(tierKey(tier));
        return saved != null ? saved : (r[0] + r[1]) / 2;
    }

    /**
     * Records the person's result in one round and moves the AI's strength, inside the range:
     * 0.01 for every round won or lost, plus 0.05 if the round before went the same way,
     * or else plus 0.03 if the one before that did.
     */
    public double recordRound(String tier, char result) {
        return recordRound("", tier, result);
    }

    public double recordRound(String player, String tier, char result) {
        if (aiLevels == null) aiLevels = new HashMap<>();             // older profile
        if (recentRounds == null) recentRounds = new HashMap<>();
        if (!clean(player).isEmpty() && !named()) {
            // the first person named takes over what was earned so far
            for (String t : TIERS) {
                if (aiLevels.containsKey(t)) aiLevels.put(key(player, t), aiLevels.get(t));
                if (recentRounds.containsKey(t)) recentRounds.put(key(player, t), recentRounds.get(t));
            }
        }
        String key = key(player, tier);
        String before = recentRounds.getOrDefault(key, "");
        double level = getAiLevel(player, tier);
        if (result != 'T') {
            double step = 0.01;
            int n = before.length();
            if (n >= 1 && before.charAt(n - 1) == result) step += 0.05;
            else if (n >= 2 && before.charAt(n - 2) == result) step += 0.03;
            level += result == 'W' ? step : -step;
        }
        double[] r = rangeOf(tier);
        level = Math.round(Math.max(r[0], Math.min(r[1], level)) * 10000) / 10000.0;
        aiLevels.put(key, level);
        String all = before + result;
        recentRounds.put(key, all.substring(Math.max(0, all.length() - 2)));
        return level;
    }

    private boolean named() {
        for (String k : aiLevels.keySet()) if (k.indexOf('|') >= 0) return true;
        return false;
    }

    private static String clean(String player) {
        return player == null ? "" : player.trim().toLowerCase(Locale.ROOT).replace('|', ' ');
    }

    private static String key(String player, String tier) {
        String who = clean(player);
        return who.isEmpty() ? tierKey(tier) : who + "|" + tierKey(tier);
    }

    private static String tierKey(String tier) {
        return tier == null ? "medium" : tier.toLowerCase(Locale.ROOT);
    }

    // ---- save / load ----

    public void saveToFile(String filename) {
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(filename))) {
            oos.writeObject(this);
        } catch (Exception e) {
            System.err.println("Profile save failed: " + e.getMessage());
        }
    }

    public static PlayerProfile loadFromFile(String filename) {
        File f = new File(filename);
        if (!f.exists()) return new PlayerProfile();
        try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(f))) {
            PlayerProfile p = (PlayerProfile) ois.readObject();
            // Ensure the map exists after deserialisation of older profiles
            if (p.winsByTier == null) {
                // won't happen with final map, but kept safe
            }
            return p;
        } catch (Exception e) {
            System.err.println("Profile load failed: " + e.getMessage());
            return new PlayerProfile();
        }
    }
}