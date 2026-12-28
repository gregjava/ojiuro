package net;

import ojiuro.Board;
import ojiuro.Game;
import ojiuro.Player;
import ojiuro.PlayerProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A Game subclass that routes moves through the network server.
 * The server is authoritative; the local Game only animates the events.
 */
public class NetworkedGame extends Game {

    private final GameClient client;
    private final int localPlayerNum;

    public NetworkedGame(int localPlayerNum, GameClient client) {
        this(localPlayerNum, client, 2, null, null);
    }

    /**
     * @param playerCount players in the room (2-4)
     * @param flatRanges  server pot ranges [start0,end0,start1,end1,...]; null/short = equal split
     * @param names       display names by seat (may be null)
     */
    public NetworkedGame(int localPlayerNum, GameClient client, int playerCount, int[] flatRanges, String[] names) {
        super(Math.max(2, Math.min(4, playerCount)), new boolean[Math.max(2, Math.min(4, playerCount))], mediumDifficulties(playerCount));
        this.client = client;
        this.localPlayerNum = localPlayerNum;
        this.setTutorialMode(true);  // disables AI/stats/round-end on this side
        applyRanges(flatRanges, names);
    }

    private static String[] mediumDifficulties(int playerCount) {
        String[] d = new String[Math.max(2, Math.min(4, playerCount))];
        java.util.Arrays.fill(d, "medium");
        return d;
    }

    /** Mirrors the server's pot ownership so colours, labels and click rules match what the server enforces. */
    private void applyRanges(int[] flat, String[] names) {
        List<Player> ps = getPlayers();
        int n = ps.size();
        if (flat != null && flat.length >= n * 2) {
            for (int i = 0; i < n; i++) ps.get(i).setPotRange(flat[2 * i], flat[2 * i + 1]);
        } else {
            int per = 12 / n;
            for (int i = 0; i < n; i++) ps.get(i).setPotRange(i * per, i * per + per - 1);
        }
        getBoard().setPlayers(ps);
        if (names != null) for (int i = 0; i < n && i < names.length; i++) ps.get(i).setName(names[i]);
    }

    /**
     * Called by GameGUI when the local player clicks a pot.
     * Instead of computing the turn locally, we send the intent
     * to the server. The resulting events will arrive via the
     * polling thread and be animated by GameGUI.
     */
    public void sendLocalMove(int potIndex) {
        client.sendMove(potIndex);
    }

    /**
     * Called by GameGUI when the server broadcasts events for a turn.
     * Parses the raw JSON into Game.SowEvent objects and returns them.
     * GameGUI will feed these into the existing GameAnimator.
     */
    public List<SowEvent> parseServerEvents(String eventsJson) {
        List<SowEvent> events = new ArrayList<>();
        if (eventsJson == null || eventsJson.length() < 2) return events;

        // Events come as [{"type":"PICKUP","pot":0,"seeds":4}, ...]
        // Split on "},{", keeping the field-value extraction simple.
        String inner = eventsJson.trim();
        if (inner.startsWith("[")) inner = inner.substring(1);
        if (inner.endsWith("]")) inner = inner.substring(0, inner.length() - 1);

        String[] parts = inner.split("\\},\\s*\\{");
        for (String part : parts) {
            String block = part;
            if (!block.startsWith("{")) block = "{" + block;
            if (!block.endsWith("}")) block = block + "}";

            String type = extractString(block, "type");
            int pot = extractInt(block, "pot");
            int seeds = extractInt(block, "seeds");
            if (type == null) continue;

            SowEvent.Type t;
            switch (type) {
                case "PICKUP":  t = SowEvent.Type.PICKUP;  break;
                case "DROP":    t = SowEvent.Type.DROP;    break;
                case "CAPTURE": t = SowEvent.Type.CAPTURE; break;
                default: continue;
            }
            events.add(new SowEvent(t, pot, seeds));
        }
        return events;
    }

    /**
     * Applies the final board state from the server after animation completes.
     * This keeps the local board in sync with the server's authoritative state.
     */
    public void applyServerBoardState(int[] serverBoard) {
        Board b = getBoard();
        for (int i = 0; i < 12 && i < serverBoard.length; i++) {
            b.getPot(i).setSeeds(serverBoard[i]);
        }
    }

    public int getLocalPlayerNum() {
        return localPlayerNum;
    }

    public boolean isLocalTurn(int currentTurnPlayerNum) {
        return currentTurnPlayerNum == localPlayerNum;
    }

    // --- Mini JSON parsers (same pattern as GameClient) ---

    private String extractString(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    private int extractInt(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":(\\d+)").matcher(json);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }
}