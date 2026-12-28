package net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** The few HTTP calls the game makes. Android has no java.net.http, so this uses HttpURLConnection. */
final class Http {
    static final class Reply {
        final int status;
        final String body;
        Reply(int status, String body) { this.status = status; this.body = body; }
    }

    static Reply get(String url) throws IOException {
        return send(url, null);
    }

    static Reply post(String url, String json) throws IOException {
        return send(url, json);
    }

    private static Reply send(String url, String json) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(10_000);
            c.setReadTimeout(15_000);
            if (json != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = c.getResponseCode();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (in != null) {
                    byte[] buf = new byte[4096];
                    for (int n; (n = in.read(buf)) > 0; ) bytes.write(buf, 0, n);
                }
            }
            return new Reply(status, new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            c.disconnect();
        }
    }
}
