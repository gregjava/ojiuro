package net;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.security.SecureRandom;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Instant updates from the relay. Android has no WebSocket client of its own, so this is
 * the small part of the protocol (RFC 6455) that the game needs. Any failure hands over
 * to HTTP polling, as on desktop.
 */
final class WebSocketTransport implements NetworkTransport {
    private static final int MAX_MESSAGE = 256 * 1024;

    private final GameClient owner;
    private final SecureRandom random = new SecureRandom();
    private volatile boolean running, connected;
    private volatile Socket socket;
    private OutputStream out;

    WebSocketTransport(GameClient owner) {
        this.owner = owner;
    }

    @Override public String name() { return "WebSocket"; }
    @Override public boolean isConnected() { return connected; }

    @Override
    public void start() {
        if (running) return;
        running = true;
        daemon(this::run, "ojiuro-ws");
    }

    /** May be called from the screen's thread, where Android forbids network work. */
    @Override
    public void stop() {
        running = false;
        connected = false;
        final Socket s = socket;
        socket = null;
        if (s != null) daemon(() -> close(s), "ojiuro-ws-close");
    }

    private static void daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }

    private static void close(Socket s) {
        try { s.close(); } catch (IOException ignored) { }
    }

    private void run() {
        Socket s = null;
        try {
            s = open();
            socket = s;
            if (!running) return;
            connected = true;
            owner.logTransport("WebSocket connected");
            final Socket mine = s;
            daemon(() -> ping(mine), "ojiuro-ws-ping");
            read(new DataInputStream(new BufferedInputStream(s.getInputStream())));
        } catch (Exception e) {
            if (running) owner.logTransport("WebSocket failed: " + e);
        } finally {
            if (s != null) close(s);
            connected = false;
            if (running) owner.fireConnection(false);        // switches to polling
        }
    }

    private Socket open() throws IOException {
        URI uri = URI.create(ServerConfig.WS_URL);
        boolean secure = "wss".equalsIgnoreCase(uri.getScheme());
        String host = uri.getHost();
        int port = uri.getPort() > 0 ? uri.getPort() : secure ? 443 : 80;
        String target = (uri.getRawPath().isEmpty() ? "/" : uri.getRawPath())
                + "?room=" + URLEncoder.encode(owner.roomCode(), "UTF-8")
                + "&token=" + URLEncoder.encode(owner.token(), "UTF-8")
                + "&player=" + owner.playerNum();

        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), 10_000);
            s.setSoTimeout(10_000);
            if (secure) {
                SSLSocket tls = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(s, host, port, true);
                tls.startHandshake();
                // a bare SSLSocket does not check that the certificate belongs to this host
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, tls.getSession())) {
                    throw new IOException("The relay's certificate does not match " + host);
                }
                s = tls;
            }
            byte[] nonce = new byte[16];
            random.nextBytes(nonce);
            synchronized (this) {
                out = s.getOutputStream();
                out.write(("GET " + target + " HTTP/1.1\r\nHost: " + host + ":" + port
                        + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: "
                        + java.util.Base64.getEncoder().encodeToString(nonce)
                        + "\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes("US-ASCII"));
                out.flush();
            }
            // Read the reply one byte at a time, so that no frame behind it is swallowed.
            InputStream in = s.getInputStream();
            StringBuilder reply = new StringBuilder();
            while (reply.indexOf("\r\n\r\n") < 0) {
                int c = in.read();
                if (c < 0 || reply.length() > 8192) throw new IOException("No answer from the relay");
                reply.append((char) c);
            }
            if (!reply.toString().startsWith("HTTP/1.1 101")) {
                throw new IOException("Relay refused: " + reply.substring(0, Math.max(0, reply.indexOf("\r\n"))));
            }
            s.setSoTimeout(60_000);        // silence this long means the line is dead
            return s;
        } catch (IOException e) {
            close(s);
            throw e;
        }
    }

    private void read(DataInputStream in) throws IOException {
        ByteArrayOutputStream message = new ByteArrayOutputStream();
        while (running) {
            int first = in.readUnsignedByte(), second = in.readUnsignedByte();
            long length = second & 0x7F;
            if (length == 126) length = in.readUnsignedShort();
            else if (length == 127) length = in.readLong();
            if (length < 0 || length + message.size() > MAX_MESSAGE) throw new IOException("Message too large");
            byte[] data = new byte[(int) length];
            in.readFully(data);
            switch (first & 0x0F) {
                case 0x8: throw new IOException("Relay closed the connection");
                case 0x9: send(0xA, data); break;
                case 0x0:
                case 0x1:
                    message.write(data);
                    if ((first & 0x80) != 0) {
                        String body = message.toString("UTF-8");
                        message.reset();
                        if (running) {
                            try { owner.handlePollBody(body); } catch (Exception ignored) { }
                        }
                    }
                    break;
                default: break;           // pong, or something we do not use
            }
        }
    }

    private void ping(Socket mine) {
        try {
            while (running && socket == mine) {
                Thread.sleep(20_000);
                if (running && socket == mine) send(0x1, "{\"ping\":1}".getBytes("US-ASCII"));
            }
        } catch (InterruptedException | IOException ignored) {
            close(mine);
        }
    }

    /** Client frames must be masked. */
    private synchronized void send(int opcode, byte[] data) throws IOException {
        if (data.length > 125) throw new IOException("Frame too large");
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        byte[] frame = new byte[6 + data.length];
        frame[0] = (byte) (0x80 | opcode);
        frame[1] = (byte) (0x80 | data.length);
        System.arraycopy(mask, 0, frame, 2, 4);
        for (int i = 0; i < data.length; i++) frame[6 + i] = (byte) (data[i] ^ mask[i % 4]);
        out.write(frame);
        out.flush();
    }
}
