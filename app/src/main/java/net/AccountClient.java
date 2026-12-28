package net;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AccountClient {

    private AccountClient() {}

    public static final class Result {
        public final boolean ok;
        public final String error;
        public final String auth;
        public final String name;
        public final int rating;
        public final String email;
        Result(boolean ok, String error, String auth, String name, int rating, String email) {
            this.ok = ok; this.error = error; this.auth = auth; this.name = name; this.rating = rating; this.email = email;
        }
    }

    public static final class Row {
        public final String name;
        public final int rating, wins, losses, draws;
        Row(String name, int rating, int wins, int losses, int draws) {
            this.name = name; this.rating = rating; this.wins = wins; this.losses = losses; this.draws = draws;
        }
    }

    public static final class MatchRecord {
        public final String room;
        public final int date, playerCount, myScore, mySeat;
        public final boolean won, draw;
        public final int ratingDelta;
        MatchRecord(String room, int date, int playerCount, int myScore, int mySeat, boolean won, boolean draw, int ratingDelta) {
            this.room = room; this.date = date; this.playerCount = playerCount; this.myScore = myScore;
            this.mySeat = mySeat; this.won = won; this.draw = draw; this.ratingDelta = ratingDelta;
        }
    }

    public static Result register(String name, String password, String email) { 
        return credentials("register", name, password, email); 
    }
    public static Result login(String name, String password) { 
        return credentials("login", name, password, null); 
    }

    public static void updateProfile(String auth, String email) {
        String body = post(String.format("{\"action\":\"update_profile\",\"auth\":\"%s\",\"email\":\"%s\"}", esc(auth), esc(email)));
    }

    private static Result credentials(String action, String name, String password, String email) {
        String json = String.format("{\"action\":\"%s\",\"name\":\"%s\",\"password\":\"%s\"", action, esc(name), esc(password));
        if (email != null) json += String.format(",\"email\":\"%s\"", esc(email));
        json += "}";
        String body = post(json);
        return toResult(body);
    }

    public static Result me(String auth) {
        String body = post(String.format("{\"action\":\"me\",\"auth\":\"%s\"}", esc(auth)));
        return toResult(body);
    }

    public static List<MatchRecord> history(String auth) {
        String body = post(String.format("{\"action\":\"history\",\"auth\":\"%s\"}", esc(auth)));
        List<MatchRecord> list = new ArrayList<>();
        int idx = body.indexOf("["); 
        if (idx == -1) return list;
        
        Matcher m = Pattern.compile("\\{[^{}]*\\}").matcher(body.substring(idx));
        while (m.find()) {
            String o = m.group();
            list.add(new MatchRecord(
                str(o, "room"), num(o, "date"), num(o, "player_count"), num(o, "my_score"),
                num(o, "my_seat"), o.contains("\"won\":true"), o.contains("\"draw\":true"),
                num(o, "rating_delta")
            ));
        }
        return list;
    }

    public static void logout(String auth) {
        post(String.format("{\"action\":\"logout\",\"auth\":\"%s\"}", esc(auth)));
    }

    /** NEW: permanent account deletion. Returns "" on success, or the server's error message. */
    public static String deleteAccount(String auth) {
        String body = post(String.format("{\"action\":\"delete_account\",\"auth\":\"%s\"}", esc(auth)));
        String err = str(body, "error");
        if (err != null) return err;
        // The server's success reply carries a friendly "msg" too, so only "error" means failure.
        return body.contains("\"status\"") ? "" : "Could not reach the server.";
    }

    public static List<Row> leaderboard() {
        String body = post("{\"action\":\"leaderboard\"}");
        List<Row> rows = new ArrayList<>();
        Matcher m = Pattern.compile("\\{[^{}]*\\}").matcher(body.substring(Math.max(0, body.indexOf('['))));
        while (m.find()) {
            String o = m.group();
            String n = str(o, "name");
            if (n != null) rows.add(new Row(n, num(o, "rating"), num(o, "wins"), num(o, "losses"), num(o, "draws")));
        }
        return rows;
    }

    public static final class WeeklyEntry {
        public final String name;
        public final int bestScore;
        public WeeklyEntry(String name, int bestScore) {
            this.name = name;
            this.bestScore = bestScore;
        }
    }

    public static List<WeeklyEntry> weeklyBoard() {
        String body = post("{\"action\":\"weekly_board\"}");
        List<WeeklyEntry> out = new ArrayList<>();
        int idx = body.indexOf('[');
        if (idx == -1) return out;
        Matcher m = Pattern.compile("\\{[^{}]*\\}").matcher(body.substring(idx));
        while (m.find()) {
            String o = m.group();
            String n = str(o, "name");
            if (n != null) out.add(new WeeklyEntry(n, num(o, "best_score")));
        }
        return out;
    }

    /** The server replays the moves and works the score out itself. */
    public static String weeklySubmit(String auth, long week, List<Integer> moves, int score) {
        String list = moves.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        String body = post(String.format(
                "{\"action\":\"weekly_submit\",\"auth\":\"%s\",\"week\":%d,\"moves\":[%s],\"score\":%d}",
                esc(auth), week, list, score));
        String msg = str(body, "msg");
        String err = str(body, "error");
        if (err != null) return err;
        return msg != null ? msg : "";
    }

    // --- helpers ---

    static Result toResult(String body) {
        // A proxy's error page can contain the same words, so anything but a JSON object is refused.
        String t = body == null ? "" : body.trim();
        if (!t.startsWith("{") || !t.endsWith("}")) return new Result(false, "Unexpected server reply", null, null, 0, null);
        String err = str(body, "error");
        if (err != null) return new Result(false, err, null, null, 0, null);
        if (!body.contains("\"status\":\"ok\"")) return new Result(false, "Unexpected server reply", null, null, 0, null);
        return new Result(true, null, str(body, "auth"), str(body, "name"), num(body, "rating"), str(body, "email"));
    }

    static String str(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        return m.find() ? GameClient.unescapeJson(m.group(1)) : null;
    }

    static int num(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?\\d+)").matcher(json);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private static String esc(String v) {
        if (v == null) return "";
        StringBuilder sb = new StringBuilder();
        for (char c : v.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String post(String json) {
        try {
            return Http.post(ServerConfig.BASE_URL + "account.php", json).body;
        } catch (Exception e) {
            return "{\"error\":\"" + esc("Cannot reach the server: " + e.getMessage()) + "\"}";
        }
    }
}