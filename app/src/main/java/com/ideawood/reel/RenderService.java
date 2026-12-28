package com.ideawood.reel;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/** Renders in a foreground service so a long video keeps going with the screen off or the app in the background. */
public class RenderService extends Service {
    public static class State {
        public boolean running;
        public String status = "";
        public double progress;
        public String error;
        public Uri result;
        public String credits = "";
        public String notes = "";
        public double duration;
    }

    public static final State state = new State();
    public static volatile Runnable listener;
    private static volatile boolean cancelRequested;
    private static String pendingKey, pendingPrompt;
    private static Pipeline.Options pendingOpts;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final String CHANNEL = "render";

    private PowerManager.WakeLock wake;

    public static void start(Context c, String key, String prompt, Pipeline.Options o) {
        pendingKey = key; pendingPrompt = prompt; pendingOpts = o; cancelRequested = false;
        synchronized (state) {
            state.running = true; state.error = null; state.result = null; state.status = "Starting..."; state.progress = 0;
            state.credits = ""; state.notes = "";
        }
        changed();
        c.startForegroundService(new Intent(c, RenderService.class));
    }

    public static void cancel() { cancelRequested = true; Ffmpeg.cancel(); synchronized (state) { state.status = "Cancelling..."; } changed(); }

    static void changed() {
        main.post(() -> { Runnable l = listener; if (l != null) l.run(); });
    }

    private Notification notif(String text, int pct, boolean done) {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Ideawood Reel Studio")
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(!done)
                .setOnlyAlertOnce(true);
        if (!done) b.setProgress(100, pct, pct <= 0);
        return b.build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Video rendering", NotificationManager.IMPORTANCE_LOW));
        startForeground(2, notif("Starting...", 0, false), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        PowerManager pm = getSystemService(PowerManager.class);
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ideawood:render");
        wake.acquire(3 * 60 * 60 * 1000L);

        final String key = pendingKey, prompt = pendingPrompt;
        final Pipeline.Options o = pendingOpts;
        new Thread(() -> {
            Ffmpeg.reset();
            String finalText;
            try {
                Pipeline p = new Pipeline(getApplicationContext(), new Cloud(key), o, new Pipeline.Callbacks() {
                    @Override public void status(String s) {
                        synchronized (state) { state.status = s; }
                        nm.notify(2, notif(s, (int) state.progress, false));
                        changed();
                    }
                    @Override public void progress(double pct) {
                        synchronized (state) { state.progress = pct; }
                        changed();
                    }
                    @Override public boolean cancelled() { return cancelRequested; }
                });
                Pipeline.Result r = p.make(prompt);
                synchronized (state) {
                    state.result = r.uri; state.duration = r.duration;
                    state.credits = Pipeline.creditsText(r.credits);
                    state.notes = String.join("\n", r.notes);
                    state.status = "Done";
                }
                finalText = "Your video is ready";
            } catch (Pipeline.Cancelled e) {
                synchronized (state) { state.status = "Cancelled"; state.error = null; }
                finalText = "Cancelled";
            } catch (Exception e) {
                synchronized (state) { state.error = e.getMessage() == null ? e.toString() : e.getMessage(); state.status = "Failed"; }
                finalText = "Video failed";
            }
            synchronized (state) { state.running = false; }
            nm.notify(3, notif(finalText, 100, true));
            changed();
            if (wake != null && wake.isHeld()) wake.release();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }).start();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
