package com.liskovsoft.leankeyboard.ime;

import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.Charset;
import javax.net.ssl.HttpsURLConnection;

/** Blocking transport, called only on a dedicated upload thread. Never logs audio, token or text. */
final class VoiceHttpClient {
    static final String ENDPOINT = "https://m-voice-server.mariusz-pucek.workers.dev/v1/transcribe";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_REPLY = 128 * 1024;
    private volatile HttpsURLConnection current;
    private volatile boolean cancelled;

    static final class Failure extends IOException {
        final int status;
        Failure(int status) { super("Voice request failed (" + status + ")"); this.status = status; }
        boolean retryable() { return status == 0 || status == 408 || status == 502 ||
                status == 503 || status == 504; }
    }

    void cancel() {
        cancelled = true;
        HttpsURLConnection c = current;
        if (c != null) c.disconnect();
    }

    String transcribe(File wav, String token, String segmentId) throws IOException {
        if (cancelled) throw new IOException("Cancelled");
        if (token == null || !token.matches("[A-Za-z0-9_-]{32,256}")) throw new Failure(401);
        if (segmentId == null || !segmentId.matches("[A-Za-z0-9_-]{1,80}"))
            throw new IOException("Invalid segment ID");
        long length = wav.length();
        if (length < 46 || length > 44L + VoiceWav.MAX_SAMPLES * 2L)
            throw new IOException("Invalid WAV length");
        HttpsURLConnection c = (HttpsURLConnection) new URL(ENDPOINT).openConnection();
        current = c;
        try {
            if (cancelled) throw new IOException("Cancelled");
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(45000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setUseCaches(false);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "audio/wav");
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "M-LeanKeyboard/3 (Android)");
            c.setRequestProperty("X-Segment-ID", segmentId);
            c.setFixedLengthStreamingMode((int) length);
            try (InputStream in = new FileInputStream(wav); OutputStream out = c.getOutputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (cancelled) throw new IOException("Cancelled");
                    out.write(buffer, 0, n);
                }
            }
            int status = c.getResponseCode();
            if (status != 200) throw new Failure(status);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (cancelled || bytes.size() + n > MAX_REPLY) throw new IOException("Invalid response");
                    bytes.write(buffer, 0, n);
                }
                JSONObject reply = new JSONObject(new String(bytes.toByteArray(), UTF8));
                if (!segmentId.equals(reply.optString("segment_id")) ||
                        !(reply.opt("text") instanceof String)) throw new IOException("Invalid response identity");
                return reply.getString("text").trim();
            } catch (JSONException e) {
                throw new IOException("Invalid voice response", e);
            }
        } finally {
            current = null;
            c.disconnect();
        }
    }
}
