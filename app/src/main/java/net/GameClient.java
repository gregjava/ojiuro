package net;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GameClient {
    private final String BASE_URL = ServerConfig.BASE_URL;
    private final String roomCode;
    private volatile int playerNum = -1;
    private long lastMoveNumber = 0;
    private volatile boolean gameStarted = false;
    private volatile int lastKnownPlayerCount = 0;
    private volatile String password = "";
    private volatile String authToken = "";
    private volatile MatchState lastMatchState = null;
    private volatile boolean connected = true;
    private volatile String playerName = "";
    private volatile boolean[] connectedPlayers = new boolean[0];
    private final String token;
    private NetworkTransport transport;
    private volatile boolean spectate = false;
    private static final Pattern SUCCESS = Pattern.compile("\"status\"\\s*:\\s*\"success\"");

    // --- accessors for transports -------------------------------------------------
    String roomCode()             { return roomCode; }
    String token()                { return token; }
    long   lastMoveNumber()       { return lastMoveNumber; }
    int    playerNum()            { return playerNum; }
    boolean isGameStarted()       { return gameStarted; }
    int    lastKnownPlayerCount() { return lastKnownPlayerCount; }

    // --- JSON string escaper (used in every payload we post) ----------------------
    private static String esc(String v) {
        if (v == null) return "";
        StringBuilder sb = new StringBuilder();
        for (char c : v.toCharArray()) {
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:   if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c);
            }
        }
        return sb.toString();
    }

    // --- listener interface (unchanged) -------------------------------------------
    public interface NetworkListener {
        void onPlayerJoined(int playerNum, String playerName);
        void onPlayerCountChanged(int newCount);
        void onGameStarted(int playerCount);
        void onMoveReceived(long moveNumber, String eventsJson, int nextTurn,
                            int playerCount, int[] boardState, int[] scores);
        void onError(String error);
        default void onConnectionStateChanged(boolean connected) {}
        default void onConnectedPlayersChanged(boolean[] connected) {}
        default void onMatchState(MatchState state) {}
    }

    public static final class MatchState {
        public final int[] ranges;
        public final boolean gameOver;
        public final int winner;
        public final int round;
        public final int[] ratingDeltas;
        public final int[] ratings;
        public final String[] names;

        MatchState(int[] ranges, boolean gameOver, int winner, int round, int[] ratingDeltas, int[] ratings, String[] names) {
            this.ranges = ranges; this.gameOver = gameOver; this.winner = winner; this.round = round;
            this.ratingDeltas = ratingDeltas; this.ratings = ratings; this.names = names;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof MatchState)) return false;
            MatchState m = (MatchState) o;
            return gameOver == m.gameOver && winner == m.winner && round == m.round
                && java.util.Arrays.equals(ranges, m.ranges) && java.util.Arrays.equals(ratingDeltas, m.ratingDeltas)
                && java.util.Arrays.equals(ratings, m.ratings) && java.util.Arrays.equals(names, m.names);
        }
        @Override public int hashCode() { return java.util.Objects.hash(gameOver, winner, round, java.util.Arrays.hashCode(ranges)); }
    }

    private final NetworkListener listener;

    public GameClient(String roomCode, NetworkListener listener) {
        this.roomCode = roomCode;
        this.listener = listener;
        this.token = loadOrCreateToken(roomCode);
    }

    /** A room to join, and whether this player is the one who starts the match there. */
    public static final class Match {
        public final String room;
        public final boolean host;
        Match(String room, boolean host) { this.room = room; this.host = host; }
    }

    /** Asks the server for an opponent; null if it could not. */
    public static Match quickMatch() {
        try {
            String body = Http.post(ServerConfig.BASE_URL + "api.php", "{\"action\":\"quickmatch\"}").body;
            Matcher room = Pattern.compile("\"room\":\"([a-z0-9_-]{4,40})\"").matcher(body);
            return room.find() ? new Match(room.group(1), body.contains("\"host\":true")) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String loadOrCreateToken(String room) {
        String key = "token." + room;
        String t = ojiuro.UserPrefs.get(key, "");
        if (t.isEmpty()) {
            t = UUID.randomUUID().toString();
            ojiuro.UserPrefs.set(key, t);
        }
        return t;
    }

    public void setRoomPassword(String pw) { this.password = pw == null ? "" : pw; }
    public void setAuthToken(String auth) { this.authToken = auth == null ? "" : auth; }
    public void setSpectate(boolean s) { this.spectate = s; }

    private String joinPayload() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"action\":\"join\",\"room\":\"").append(esc(roomCode))
          .append("\",\"name\":\"").append(esc(playerName))
          .append("\",\"token\":\"").append(esc(token)).append("\"")
          .append(",\"version\":\"").append(ojiuro.Version.APP).append("\"");
        if (!password.isEmpty())  sb.append(",\"password\":\"").append(esc(password)).append("\"");
        if (!authToken.isEmpty()) sb.append(",\"auth\":\"").append(esc(authToken)).append("\"");
        if (spectate)             sb.append(",\"spectate\":true");
        return sb.append("}").toString();
    }

    public void join(String playerName) {
        this.playerName = playerName;
        String response = post(joinPayload());

        if (response != null && SUCCESS.matcher(response).find()) {
            this.playerNum = extractInt(response, "playerNum");
            System.out.println("Joined room as Player " + playerNum);
            startTransport();
        } else {
            if (listener != null) listener.onError("Failed to join: " + response);
        }
    }

    public void startGame() { startGame(0); }

    public void requestAutoplay() {
        post(String.format("{\"action\":\"autoplay\",\"room\":\"%s\",\"token\":\"%s\"}", esc(roomCode), esc(token)));
    }

    public void rematch() {
        post(String.format("{\"action\":\"start\",\"room\":\"%s\",\"token\":\"%s\",\"rematch\":true}", esc(roomCode), esc(token)));
    }

    public void startGame(int starter) {
        String json = starter > 0
            ? String.format("{\"action\":\"start\",\"room\":\"%s\",\"token\":\"%s\",\"starter\":%d}", esc(roomCode), esc(token), starter)
            : String.format("{\"action\":\"start\",\"room\":\"%s\",\"token\":\"%s\"}", esc(roomCode), esc(token));
        post(json);
    }

    public void sendMove(int potIndex) {
        String json = String.format("{\"action\":\"move\",\"room\":\"%s\",\"token\":\"%s\",\"playerNum\":%d,\"pot\":%d}",
                esc(roomCode), esc(token), playerNum, potIndex);
        Thread t = new Thread(() -> {
            String resp = post(json);
            if (resp == null || resp.contains("\"error\"")) {
                if (listener != null) listener.onError("Move not sent: " + resp);
            }
        }, "ojiuro-send");
        t.setDaemon(true);
        t.start();
    }

    /** Human-readable name of the active transport, for GUI logging. */
    public String transportName() {
        return transport == null ? "?" : transport.name();
    }

    // ---- transport selection & lifecycle -----------------------------------------
    private void startTransport() {
        if (transport != null) return;
        transport = "polling".equalsIgnoreCase(ServerConfig.TRANSPORT)
                ? new PollingTransport(this)
                : new WebSocketTransport(this);
        logTransport("Using " + transport.name());
        transport.start();
    }

    /** Called by transports to signal up/down. Falls back to polling on first WS failure. */
    synchronized void fireConnection(boolean up) {
        // A lost relay is not a lost game: carry on by polling, which reports its own failures.
        if (!up && transport instanceof WebSocketTransport) {
            transport.stop();
            transport = new PollingTransport(this);
            transport.start();
            logTransport("Fell back to HTTP polling");
            return;
        }
        connected = up;
        if (listener != null) listener.onConnectionStateChanged(up);
    }

    void logTransport(String msg) {
        if (listener != null) listener.onError("[transport] " + msg);
    }

    /**
     * Shared parsing entry point. Both transports (polling loop and WebSocket listener)
     * funnel their raw JSON body into this method. The JSON shape is identical because
     * the relay republishes exactly what poll.php returns.
     */
    void handlePollBody(String body) {
        int reportedCount = extractInt(body, "player_count");
        boolean serverPlaying = body.contains("\"status\":\"playing\"");

        if (reportedCount > 0 && reportedCount != lastKnownPlayerCount) {
            lastKnownPlayerCount = reportedCount;
            if (listener != null) listener.onPlayerCountChanged(reportedCount);
        }

        if (serverPlaying && !gameStarted) {
            gameStarted = true;
            if (listener != null) {
                listener.onGameStarted(reportedCount > 0 ? reportedCount : lastKnownPlayerCount);
            }
        }

        MatchState ms = parseMatchState(body);
        if (!ms.equals(lastMatchState)) {
            lastMatchState = ms;
            if (listener != null) listener.onMatchState(ms);
        }

        String connectedJson = extractRawJson(body, "connected");
        if (!connectedJson.equals("[]")) {
            String inner = connectedJson.substring(1, connectedJson.length() - 1);
            if (!inner.trim().isEmpty()) {
                String[] parts = inner.split(",");
                boolean[] connStatus = new boolean[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    connStatus[i] = Boolean.parseBoolean(parts[i].trim());
                }
                if (!java.util.Arrays.equals(connectedPlayers, connStatus)) {
                    connectedPlayers = connStatus;
                    if (listener != null) listener.onConnectedPlayersChanged(connStatus);
                }
            }
        }

        if (body.contains("\"move_number\"")) {
            long newMoveNum = extractLong(body, "move_number");
            if (newMoveNum > lastMoveNumber) {
                int nextTurn = extractInt(body, "turn");
                int playerCount = extractInt(body, "player_count");
                String events = extractRawJson(body, "events");
                int[] boardState = extractIntArray(body, "board");
                int[] scores = extractIntArray(body, "scores");
                // Only now: if the reply was damaged and a line above failed, the next poll tries again.
                lastMoveNumber = newMoveNum;

                // A START event opens a new match (first game or rematch). Its board replaces ours, so
                // the game is restarted first and the same numbers are then applied to it.
                if (events.contains("\"type\":\"START\"")) {
                    gameStarted = false;
                    if (listener != null) {
                        listener.onGameStarted(playerCount);
                        listener.onMoveReceived(newMoveNum, "[]", nextTurn, playerCount, boardState, scores);
                    }
                } else {
                    if (listener != null) {
                        listener.onMoveReceived(newMoveNum, events, nextTurn, playerCount, boardState, scores);
                    }
                }
            }
        }
    }

    public void setGameStarted(boolean s) { this.gameStarted = s; }

    private static int[] extractIntArray(String json, String key) {
        int start = json.indexOf("\"" + key + "\":");
        if (start == -1) return new int[0];
        start = json.indexOf('[', start);
        int end = json.indexOf(']', start);
        if (start == -1 || end == -1) return new int[0];
        String inner = json.substring(start + 1, end);
        if (inner.trim().isEmpty()) return new int[0];
        String[] parts = inner.split(",");
        int[] arr = new int[parts.length];
        for (int i = 0; i < parts.length; i++) arr[i] = Integer.parseInt(parts[i].trim());
        return arr;
    }

    static MatchState parseMatchState(String body) {
        int[] ranges = new int[0];
        String rawRanges = extractRawJson(body, "ranges");
        Matcher rm = Pattern.compile("\\d+").matcher(rawRanges);
        java.util.List<Integer> flat = new java.util.ArrayList<>();
        while (rm.find()) flat.add(Integer.parseInt(rm.group()));
        if (!flat.isEmpty()) { ranges = new int[flat.size()]; for (int i = 0; i < ranges.length; i++) ranges[i] = flat.get(i); }

        java.util.List<String> names = new java.util.ArrayList<>();
        Matcher nm = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(extractRawJson(body, "names"));
        while (nm.find()) names.add(unescapeJson(nm.group(1)));

        return new MatchState(ranges, body.contains("\"game_over\":true"), Math.max(0, extractInt(body, "winner")),
                Math.max(0, extractInt(body, "round")), extractIntArray(body, "rating_deltas"),
                extractIntArray(body, "ratings"), names.toArray(new String[0]));
    }

    static String unescapeJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) { sb.append(c); continue; }
            char n = s.charAt(++i);
            switch (n) {
                case 'n': sb.append('\n'); break;
                case 't': sb.append('\t'); break;
                case 'r': sb.append('\r'); break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try { sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; break; }
                        catch (NumberFormatException ignored) {}
                    }
                    sb.append('u'); break;
                default: sb.append(n);
            }
        }
        return sb.toString();
    }

    public void stop() {
        if (transport != null) { transport.stop(); transport = null; }
    }

    public int getPlayerNum() { return playerNum; }

    private String post(String jsonPayload) {
        try {
            return Http.post(BASE_URL + "api.php", jsonPayload).body;
        } catch (Exception e) {
            return "{\"error\":\"" + esc(String.valueOf(e.getMessage())) + "\"}";
        }
    }

    private static int extractInt(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":(\\d+)").matcher(json);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private static long extractLong(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":(\\d+)").matcher(json);
        return m.find() ? Long.parseLong(m.group(1)) : -1;
    }

    private static String extractRawJson(String json, String key) {
        int start = json.indexOf("\"" + key + "\":");
        if (start == -1) return "[]";
        start = json.indexOf('[', start);
        int depth = 0;
        for (int i = start; i < json.length(); i++) {
            if (json.charAt(i) == '[') depth++;
            if (json.charAt(i) == ']') depth--;
            if (depth == 0) return json.substring(start, i + 1);
        }
        return "[]";
    }
}