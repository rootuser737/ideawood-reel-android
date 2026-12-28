package com.ideawood.reel;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Client for the Reel Studio (QuoteTube) API: plan, narration and media search. Same calls as the desktop app. */
public class Cloud {
    public static class CloudException extends Exception {
        public final boolean auth;
        public CloudException(String m, boolean auth) { super(m); this.auth = auth; }
    }

    static final String BASE = "https://quotetube.lovable.app";
    private final String key;

    public Cloud(String key) { this.key = key == null ? "" : key.trim(); }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }

    private static String serverMessage(String raw) {
        try {
            JSONObject o = new JSONObject(raw);
            String m = o.optString("error", o.optString("message", ""));
            return m.isEmpty() ? "" : ": " + m;
        } catch (JSONException e) {
            return "";
        }
    }

    private JSONObject post(String path, JSONObject body) throws CloudException {
        if (key.isEmpty()) throw new CloudException("Please paste your API key first.", true);
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(BASE + path).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(30000);
            c.setReadTimeout(120000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "IdeawoodReelAndroid/1.0");
            c.setRequestProperty("Authorization", "Bearer " + key);
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes("UTF-8")); }
            int code = c.getResponseCode();
            String raw = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code == 401) throw new CloudException("The server rejected the API key (401)" + serverMessage(raw)
                    + ". Check that it is current, complete and not revoked.", true);
            if (code == 403) throw new CloudException("Access denied (403)" + serverMessage(raw), false);
            if (code >= 400) throw new CloudException("Server error " + code + serverMessage(raw), false);
            return new JSONObject(raw);
        } catch (CloudException e) {
            throw e;
        } catch (JSONException e) {
            throw new CloudException("The server sent an unreadable response.", false);
        } catch (IOException e) {
            throw new CloudException("Cannot reach the server: " + e.getMessage(), false);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public JSONObject compose(String prompt) throws CloudException {
        try {
            return post("/api/public/v1/ideas", new JSONObject().put("action", "compose").put("prompt", prompt));
        } catch (JSONException e) { throw new CloudException(e.getMessage(), false); }
    }

    /** Returns raw MP3 bytes. */
    public byte[] tts(String text, String voice) throws CloudException {
        try {
            JSONObject r = post("/api/public/v1/tts", new JSONObject().put("text", text).put("voice", voice));
            String b64 = r.optString("audioBase64", "");
            if (b64.isEmpty()) throw new CloudException("No audio in the narration response.", false);
            return Base64.decode(b64, Base64.DEFAULT);
        } catch (JSONException e) { throw new CloudException(e.getMessage(), false); }
    }

    public JSONArray media(String kind, String query, String orientation) throws CloudException {
        try {
            JSONObject b = new JSONObject().put("kind", kind).put("query", query).put("page", 1);
            if (orientation != null) b.put("orientation", orientation);
            JSONArray items = post("/api/public/v1/media", b).optJSONArray("items");
            return items == null ? new JSONArray() : items;
        } catch (JSONException e) { throw new CloudException(e.getMessage(), false); }
    }

    /** Downloads a media URL (relative proxy paths get the key; other hosts never do). Returns the saved file. */
    public File download(String url, File destNoExt) throws CloudException {
        HttpURLConnection c = null;
        try {
            String full = url.startsWith("http") ? url : BASE + (url.startsWith("/") ? "" : "/") + url;
            URL u = new URL(full);
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(30000);
            c.setReadTimeout(120000);
            c.setRequestProperty("User-Agent", "IdeawoodReelAndroid/1.0");
            if (u.getHost().equals(new URL(BASE).getHost())) c.setRequestProperty("Authorization", "Bearer " + key);
            int code = c.getResponseCode();
            if (code >= 400) throw new CloudException("Download failed (" + code + ").", false);
            String type = c.getContentType() == null ? "" : c.getContentType().split(";")[0].trim().toLowerCase();
            String ext;
            switch (type) {
                case "image/jpeg": ext = ".jpg"; break;
                case "image/png": ext = ".png"; break;
                case "image/webp": ext = ".webp"; break;
                case "video/mp4": ext = ".mp4"; break;
                case "video/webm": ext = ".webm"; break;
                case "audio/mpeg": case "audio/mp3": ext = ".mp3"; break;
                case "audio/wav": ext = ".wav"; break;
                case "audio/ogg": ext = ".ogg"; break;
                default: {
                    String p = u.getPath();
                    int dot = p.lastIndexOf('.');
                    ext = dot >= 0 && p.length() - dot <= 5 ? p.substring(dot) : ".bin";
                }
            }
            File out = new File(destNoExt.getPath() + ext);
            long size = 0, max = 80_000_000L;
            try (InputStream in = c.getInputStream(); FileOutputStream f = new FileOutputStream(out)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) {
                    size += n;
                    if (size > max) { f.close(); out.delete(); throw new CloudException("Media file too large, skipped.", false); }
                    f.write(buf, 0, n);
                }
            }
            return out;
        } catch (CloudException e) {
            throw e;
        } catch (IOException e) {
            throw new CloudException("Download failed: " + e.getMessage(), false);
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
