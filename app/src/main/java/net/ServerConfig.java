package net;

/** Single place to point the game at different servers (e.g. a staging copy). */
public final class ServerConfig {
    private ServerConfig() {}

    /** HTTP API (api.php, poll.php, account.php). */
    public static final String BASE_URL = System.getProperty("ojiuro.server",
            "https://poseidon.org.uk/ojiuro-api/");

    /** WebSocket relay (Railway or any host). wss:// or ws:// scheme; path is /ws. */
    public static final String WS_URL = System.getProperty("ojiuro.wsUrl",
            "wss://ojiuro-ws-relay-production.up.railway.app/ws");

    /** "ws" (default) or "polling". Polling is the safe fallback and the only mode that works offline. */
    public static final String TRANSPORT = System.getProperty("ojiuro.transport", "ws");
}