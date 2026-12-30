package com.ideawood.reel;

import org.json.JSONException;
import java.net.URLEncoder;
import java.net.URL;
import java.net.HttpURLConnection;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Prompt -> finished MP4, rendered on the phone with the bundled FFmpeg. Port of the desktop "Create video".
 * Every scene is rendered and written to disk one at a time, so memory use stays flat for any video length.
 * Audio gets the same enhancement chain as Ideawood Studio on the PC.
 */
public class Pipeline {
    public static class Options {
        public int format = 0;          // 0 portrait 9:16, 1 landscape 16:9, 2 square
        public boolean hd = false;      // false = 720p (fast), true = 1080p
        public boolean narrate = true, music = true, enhance = true;
        public double lufs = -14.0;     // loudness target
    }

    public interface Callbacks {
        void status(String s);
        void progress(double pct);
        boolean cancelled();
    }

    public static class Cancelled extends Exception { }

    public static class Result {
        public Uri uri;
        public double duration;
        public int scenes;
        public final List<String> credits = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
    }

    static final int FPS = 30;
    static final double MIN_SCENE = 3.5, NARRATION_PAD = 0.9;
    static final String VOICE_FALLBACK = "alloy";
    static final String STEREO48 = "aresample=48000,aformat=sample_fmts=fltp:channel_layouts=stereo";

    private final Context ctx;
    private final Cloud cloud;
    private final Options opt;
    private final Callbacks cb;

    public Pipeline(Context ctx, Cloud cloud, Options opt, Callbacks cb) {
        this.ctx = ctx; this.cloud = cloud; this.opt = opt; this.cb = cb;
    }

    // ------------------------------------------------------------------ helpers
    private static String f2(double v) { return String.format(Locale.US, "%.2f", v); }

    static double durationOf(File f) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d == null ? 0 : Long.parseLong(d) / 1000.0;
        } catch (Exception e) {
            return 0;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private void check() throws Cancelled { if (cb.cancelled()) throw new Cancelled(); }

    private void run(List<String> args, double dur, double lo, double hi) throws Cancelled, IOException {
        check();
        try {
            Ffmpeg.run(ctx, args, s -> cb.progress(lo + (hi - lo) * Math.min(1.0, s / Math.max(dur, 0.1))));
        } catch (InterruptedException e) {
            throw new Cancelled();
        }
    }

    /** Search and download the first usable result. Returns {path, kind, credit} or null. */
    private String[] fetchMedia(String query, String[] kinds, String orientation, File destNoExt) throws Cancelled {
        for (String kind : kinds) {
            String[] orients = orientation != null ? new String[]{orientation, null} : new String[]{null};
            for (String orient : orients) {
                check();
                JSONArray items;
                try { items = cloud.media(kind, query, orient); } catch (Cloud.CloudException e) { continue; }
                for (int i = 0; i < Math.min(4, items.length()); i++) {
                    JSONObject it = items.optJSONObject(i);
                    if (it == null) continue;
                    List<String> urls = new ArrayList<>();
                    String u = it.optString("url", ""), th = it.optString("thumb", "");
                    if (!u.isEmpty()) urls.add(u);
                    if (kind.equals("image") && !th.isEmpty()) urls.add(th);
                    for (String url : urls) {
                        try {
                            File f = cloud.download(url, destNoExt);
                            return new String[]{f.getAbsolutePath(), kind, it.optString("credit", "")};
                        } catch (Cloud.CloudException ignored) { }
                    }
                }
                if (items.length() > 0) break;
            }
        }
        return null;
    }

    /** Backup music: public-domain (CC0 / PDM) tracks from Openverse. No API key needed. */
    private String[] openMusic(String query, File destNoExt) throws Cancelled {
        for (String q : new String[]{query, "ambient"}) {
            for (String category : new String[]{"&category=music", ""}) {
                check();
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL("https://api.openverse.org/v1/audio/?license=cc0,pdm&page_size=10"
                            + category + "&q=" + URLEncoder.encode(q, "UTF-8")).openConnection();
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("User-Agent", "IdeawoodReelAndroid/1.0");
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                        String line;
                        while ((line = in.readLine()) != null) body.append(line);
                    }
                    JSONArray items = new JSONObject(body.toString()).getJSONArray("results");
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject it = items.getJSONObject(i);
                        long ms = it.optLong("duration", 0);
                        if (ms < 15000 || ms > 600000) continue;
                        try {
                            File f = cloud.download(it.getString("url"), destNoExt);
                            if (!f.getName().matches(".*\\.(mp3|wav|ogg)$")) continue;
                            return new String[]{f.getAbsolutePath(), "music",
                                    "Music: " + it.optString("title", "Untitled") + " by " + it.optString("creator", "unknown") + " (public domain, via Openverse)"};
                        } catch (Cloud.CloudException ignored) { }
                    }
                } catch (IOException | JSONException ignored) {
                } finally {
                    if (c != null) c.disconnect();
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ ffmpeg commands
    private List<String> sceneCmd(File bg, String bgKind, File caption, File narration, double dur, int w, int h, File out) {
        List<String> a = new ArrayList<>();
        int n = Math.max(1, (int) (dur * FPS));
        String vf;
        if (bgKind.equals("video")) {
            a.addAll(Arrays.asList("-stream_loop", "-1", "-i", bg.getAbsolutePath()));
            vf = "[0:v]scale=" + w + ":" + h + ":force_original_aspect_ratio=increase,crop=" + w + ":" + h + ",fps=" + FPS
                    + ",setsar=1,eq=brightness=-0.08:saturation=1.05[bg]";
        } else {
            a.addAll(Arrays.asList("-i", bg.getAbsolutePath()));
            int bw = (int) (w * 1.3), bh = (int) (h * 1.3);
            vf = "[0:v]scale=" + bw + ":" + bh + ":force_original_aspect_ratio=increase,crop=" + bw + ":" + bh
                    + ",zoompan=z='1+0.12*on/" + n + "':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':d=" + n
                    + ":s=" + w + "x" + h + ":fps=" + FPS + ",setsar=1,eq=brightness=-0.08:saturation=1.05[bg]";
        }
        a.addAll(Arrays.asList("-loop", "1", "-framerate", String.valueOf(FPS), "-i", caption.getAbsolutePath()));
        String af;
        if (narration != null) {
            a.addAll(Arrays.asList("-i", narration.getAbsolutePath()));
            af = "[2:a]adelay=300|300," + STEREO48 + ",apad[a]";
        } else {
            a.addAll(Arrays.asList("-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo"));
            af = "[2:a]" + STEREO48 + "[a]";
        }
        String fade = "fade=t=in:st=0:d=0.5,fade=t=out:st=" + f2(Math.max(dur - 0.5, 0.1)) + ":d=0.5";
        String fc = vf + ";[bg][1:v]overlay=0:0:format=auto," + fade + ",format=yuv420p[v];" + af;
        a.addAll(Arrays.asList("-filter_complex", fc, "-map", "[v]", "-map", "[a]", "-t", f2(dur), "-r", String.valueOf(FPS),
                "-c:v", "libx264", "-preset", "veryfast", "-crf", opt.hd ? "21" : "24", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-b:a", "160k", "-ar", "48000", "-ac", "2", out.getAbsolutePath()));
        return a;
    }

    private List<String> concatCmd(List<File> clips, File out, File workdir) throws IOException {
        File lst = new File(workdir, "scenes.txt");
        try (FileOutputStream f = new FileOutputStream(lst)) {
            for (File c : clips) f.write(("file '" + c.getAbsolutePath().replace("'", "'\\''") + "'\n").getBytes("UTF-8"));
        }
        return Arrays.asList("-f", "concat", "-safe", "0", "-i", lst.getAbsolutePath(), "-c", "copy",
                "-movflags", "+faststart", out.getAbsolutePath());
    }

    /** Voice enhancement chain: same filters and defaults as Ideawood Studio on the PC. */
    static String voiceChain(double lufs) {
        return "highpass=f=80,afftdn=nr=12:nf=-30:tn=1,"
                + "equalizer=f=120:t=q:w=1:g=2,equalizer=f=300:t=q:w=1:g=-2,equalizer=f=3200:t=q:w=1:g=3,equalizer=f=9000:t=h:w=4000:g=1.5,"
                + "acompressor=threshold=-20dB:ratio=3:attack=5:release=120:makeup=3,"
                + "loudnorm=I=" + String.format(Locale.US, "%.1f", lufs) + ":TP=-1.5:LRA=11,"
                + "alimiter=limit=0.95," + STEREO48;
    }

    /** Final audio pass: enhance the narration, duck the music under it, limit. Video is copied untouched. */
    private List<String> audioPassCmd(File video, File music, double total, File out) {
        List<String> a = new ArrayList<>(Arrays.asList("-i", video.getAbsolutePath()));
        String voice = "[0:a]" + (opt.enhance ? voiceChain(opt.lufs) : STEREO48) + "[vo0]";
        String fc;
        if (music != null) {
            a.addAll(Arrays.asList("-stream_loop", "-1", "-i", music.getAbsolutePath()));
            fc = voice + ";[1:a]" + STEREO48 + ",volume=0.350,afade=t=out:st=" + f2(Math.max(total - 2.0, 0)) + ":d=2.0[mus];"
                    + "[vo0]asplit=2[vo][sc];[mus][sc]sidechaincompress=threshold=0.08:ratio=4:attack=20:release=500[duck];"
                    + "[vo][duck]amix=inputs=2:duration=first:dropout_transition=0:normalize=0[mix];[mix]alimiter=limit=0.95[a]";
        } else {
            fc = voice.replace("[vo0]", "[a]");
        }
        a.addAll(Arrays.asList("-filter_complex", fc, "-map", "0:v", "-map", "[a]", "-c:v", "copy",
                "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart", out.getAbsolutePath()));
        return a;
    }

    // ------------------------------------------------------------------ the pipeline
    public Result make(String prompt) throws Cancelled, Cloud.CloudException, IOException {
        int[][] sizes = opt.hd ? new int[][]{{1080, 1920}, {1920, 1080}, {1080, 1080}} : new int[][]{{720, 1280}, {1280, 720}, {720, 720}};
        String[] orients = {"vertical", "horizontal", null};
        int w = sizes[opt.format][0], h = sizes[opt.format][1];
        String orientation = orients[opt.format];
        Result res = new Result();
        File work = new File(ctx.getCacheDir(), "reel_" + System.currentTimeMillis());
        work.mkdirs();
        try {
            cb.status("Planning the video...");
            JSONObject plan = cloud.compose(prompt);
            JSONArray all = plan.optJSONArray("items");
            List<JSONObject> items = new ArrayList<>();
            if (all != null) for (int i = 0; i < all.length(); i++) {
                JSONObject it = all.optJSONObject(i);
                if (it != null && !it.optString("text", "").trim().isEmpty()) items.add(it);
            }
            if (items.isEmpty()) throw new Cloud.CloudException("The plan had no scenes. Try a more specific prompt.", false);
            String voice = plan.optString("voice", "");
            if (voice.isEmpty()) voice = VOICE_FALLBACK;
            String bgKind = "video".equals(plan.optString("backgroundKind")) ? "video" : "image";
            String[] kinds = {bgKind, bgKind.equals("video") ? "image" : "video"};
            double per = plan.optDouble("perSlideSec", 6);
            if (per <= 0 || Double.isNaN(per)) per = 6;
            int n = items.size();
            double share = 85.0 / n, total = 0;
            List<File> clips = new ArrayList<>();

            for (int i = 0; i < n; i++) {
                check();
                JSONObject it = items.get(i);
                String text = it.optString("text", "").trim();
                String author = it.optString("author", "").trim();
                double base = i * share;
                String tag = "Scene " + (i + 1) + "/" + n;
                File narration = null;
                double dur = Math.max(per, MIN_SCENE);
                if (opt.narrate) {
                    cb.status(tag + ": recording narration...");
                    try {
                        byte[] mp3;
                        try { mp3 = cloud.tts(text, voice); }
                        catch (Cloud.CloudException e) {
                            if (e.auth || voice.equals(VOICE_FALLBACK)) throw e;
                            mp3 = cloud.tts(text, VOICE_FALLBACK);
                        }
                        narration = new File(work, "s" + i + ".mp3");
                        try (FileOutputStream f = new FileOutputStream(narration)) { f.write(mp3); }
                        double nd = durationOf(narration);
                        if (nd > 0) dur = Math.max(nd + NARRATION_PAD, MIN_SCENE);
                    } catch (Cloud.CloudException e) {
                        if (e.auth) throw e;
                        res.notes.add(tag + ": narration skipped (" + e.getMessage() + ")");
                        narration = null;
                    }
                }
                check();
                cb.status(tag + ": finding visuals...");
                String[] got = null;
                String[] queries = {it.optString("visual", ""), plan.optString("backgroundQuery", ""), text.substring(0, Math.min(40, text.length()))};
                for (String q : queries) {
                    if (q == null || q.isEmpty()) continue;
                    got = fetchMedia(q, kinds, orientation, new File(work, "bg" + i));
                    if (got != null) break;
                }
                if (got == null) throw new Cloud.CloudException(tag + ": no picture or clip found for this scene.", false);
                if (!got[2].isEmpty()) res.credits.add(got[2]);
                File cap = new File(work, "cap" + i + ".png");
                Captions.render(text, author, w, h, cap);
                File clip = new File(work, "scene" + i + ".mp4");
                cb.status(tag + ": rendering...");
                run(sceneCmd(new File(got[0]), got[1], cap, narration, dur, w, h, clip), dur, base, base + share);
                // free disk early: the scene's inputs are no longer needed
                new File(got[0]).delete(); cap.delete(); if (narration != null) narration.delete();
                clips.add(clip);
                total += dur;
            }

            cb.status("Joining scenes...");
            File joined = new File(work, "joined.mp4");
            run(concatCmd(clips, joined, work), total, 85, 90);
            for (File c : clips) c.delete();

            File music = null;
            String mq = plan.optString("musicQuery", "");
            if (opt.music) {
                if (mq.isEmpty()) mq = "ambient";
                cb.status("Finding background music...");
                String[] m = fetchMedia(mq, new String[]{"music"}, null, new File(work, "music"));
                if (m == null || !m[0].matches(".*\\.(mp3|wav|ogg)$")) m = openMusic(mq, new File(work, "music"));
                if (m != null) { music = new File(m[0]); if (!m[2].isEmpty()) res.credits.add(m[2]); }
                else res.notes.add("Music skipped: nothing found for this style.");
            }

            File fin = joined;
            if (opt.enhance || music != null) {
                cb.status(opt.enhance ? "Enhancing audio (noise removal, clarity, loudness)..." : "Mixing music...");
                File mixed = new File(work, "final.mp4");
                try {
                    run(audioPassCmd(joined, music, total, mixed), total, 90, 99);
                    fin = mixed;
                } catch (IOException e) {
                    String m = e.getMessage() == null ? "mix failed" : e.getMessage();
                    res.notes.add("Audio enhancement skipped: " + m.substring(Math.max(0, m.length() - 160)));
                }
            }

            cb.status("Saving to your gallery...");
            res.uri = saveToGallery(fin);
            res.duration = total;
            res.scenes = n;
            cb.progress(100);
            cb.status("Done");
            return res;
        } finally {
            deleteTree(work);
        }
    }

    private Uri saveToGallery(File src) throws IOException {
        ContentResolver r = ctx.getContentResolver();
        String name = "Reel_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".mp4";
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Ideawood Reel");
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new IOException("Could not create the video file in the gallery.");
        try (InputStream in = new FileInputStream(src); OutputStream out = r.openOutputStream(uri)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        v.clear();
        v.put(MediaStore.Video.Media.IS_PENDING, 0);
        r.update(uri, v, null, null);
        return uri;
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    public static String creditsText(List<String> credits) {
        TreeSet<String> s = new TreeSet<>(credits);
        StringBuilder b = new StringBuilder();
        for (String c : s) b.append(c).append('\n');
        return b.toString().trim();
    }
}
