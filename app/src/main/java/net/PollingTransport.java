package net;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** The poll.php loop, extracted from GameClient into a NetworkTransport. */
final class PollingTransport implements NetworkTransport {

    private final GameClient owner;
    private volatile boolean running = false;
    private volatile boolean connected = true;
    private Thread thread;

    PollingTransport(GameClient owner) {
        this.owner = owner;
    }

    @Override
    public void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::run, "ojiuro-poll");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override public boolean isConnected() { return connected; }
    @Override public String name() { return "HTTP polling"; }

    private void run() {
        int failures = 0;
        while (running) {
            try {
                String url = String.format("%spoll.php?room=%s&last=%d&token=%s&player=%d",
                        ServerConfig.BASE_URL,
                        encode(owner.roomCode()),
                        owner.lastMoveNumber(),
                        encode(owner.token()),
                        owner.playerNum());
                Http.Reply response = Http.get(url);
                if (response.status >= 500) throw new IOException("Server error " + response.status);
                String body = response.body;
                failures = 0;
                if (!connected) { connected = true; owner.fireConnection(true); }
                owner.handlePollBody(body);
                Thread.sleep(owner.isGameStarted() ? (owner.lastKnownPlayerCount() > 2 ? 400 : 600) : 1500);
            } catch (InterruptedException ie) {
                return;
            } catch (Exception e) {
                failures++;
                if (failures >= 3 && connected) { connected = false; owner.fireConnection(false); }
                try { Thread.sleep(Math.min(3000L * failures, 15000L)); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);       // every Android device has UTF-8
        }
    }
}
