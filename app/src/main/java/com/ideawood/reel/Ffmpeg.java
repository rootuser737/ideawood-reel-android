package com.ideawood.reel;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/** Runs the FFmpeg program bundled inside the app (libffmpeg.so), one clip at a time, so memory use stays flat. */
public class Ffmpeg {
    public interface Progress { void onSeconds(double seconds); }

    private static volatile Process current;
    private static volatile boolean cancelled;

    public static File binary(Context c) { return new File(c.getApplicationInfo().nativeLibraryDir, "libffmpeg.so"); }

    public static void cancel() {
        cancelled = true;
        Process p = current;
        if (p != null) p.destroy();
    }

    public static void reset() { cancelled = false; }

    /** First line of "ffmpeg -version", or throws if the bundled engine cannot start. */
    public static String version(Context c) throws IOException {
        File bin = binary(c);
        if (!bin.exists()) throw new IOException("Video engine file is missing from this build.");
        Process p = new ProcessBuilder(bin.getAbsolutePath(), "-version").redirectErrorStream(true).start();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line = r.readLine();
            p.waitFor();
            if (line == null) throw new IOException("Video engine gave no output.");
            return line;
        } catch (InterruptedException e) {
            throw new IOException("Interrupted");
        }
    }

    public static void run(Context c, List<String> args, Progress progress) throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>();
        cmd.add(binary(c).getAbsolutePath());
        cmd.add("-y"); cmd.add("-nostdin"); cmd.add("-hide_banner");
        cmd.add("-loglevel"); cmd.add("error");
        cmd.add("-progress"); cmd.add("pipe:1"); cmd.add("-nostats");
        cmd.addAll(args);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(c.getCacheDir());
        Process pr = pb.start();
        current = pr;
        final StringBuilder err = new StringBuilder();
        final InputStream es = pr.getErrorStream();
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(es))) {
                String l;
                while ((l = r.readLine()) != null) {
                    synchronized (err) {
                        err.append(l).append('\n');
                        if (err.length() > 3000) err.delete(0, err.length() - 3000);
                    }
                }
            } catch (IOException ignored) { }
        });
        t.start();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (progress != null && line.startsWith("out_time_us=")) {
                    try { progress.onSeconds(Long.parseLong(line.substring(12).trim()) / 1e6); } catch (NumberFormatException ignored) { }
                }
            }
        }
        int rc = pr.waitFor();
        t.join(2000);
        current = null;
        if (cancelled) throw new InterruptedException("cancelled");
        if (rc != 0) {
            String tail;
            synchronized (err) { tail = err.toString().trim(); }
            throw new IOException("FFmpeg failed (" + rc + "): " + (tail.isEmpty() ? "no details" : tail));
        }
    }
}
