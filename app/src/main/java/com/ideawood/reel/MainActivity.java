package com.ideawood.reel;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** One screen: paste your API key, describe the video, tap Create. */
public class MainActivity extends Activity {
    static final int WOOD = 0xFF1B120C, PANEL = 0xFF2A1A0F, AMBER = 0xFFFFB02E, CREAM = 0xFFF3E7D3, DIM = 0xFFA8957C;

    private SharedPreferences sp;
    private EditText keyBox, promptBox;
    private CheckBox remember;
    private Spinner fmtSp, qualSp, lufsSp;
    private Switch narr, music, enh;
    private Button create, playBtn, shareBtn;
    private ProgressBar bar;
    private TextView statusTv, engineTv, resultTv, errorTv;
    private LinearLayout resultCard;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private TextView text(String s, int sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sizeSp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(14), dp(16), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(PANEL); g.setCornerRadius(dp(16));
        l.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        l.setLayoutParams(lp);
        return l;
    }

    private void styleInput(EditText e) {
        e.setTextColor(CREAM); e.setHintTextColor(DIM);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF140D08); g.setCornerRadius(dp(10)); g.setStroke(dp(1), 0xFF4A3220);
        e.setBackground(g);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
    }

    private Button button(String s, boolean primary) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(16); b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(primary ? 0xFF2A1604 : CREAM);
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? AMBER : 0xFF3A2515); g.setCornerRadius(dp(12));
        b.setBackground(g);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private Spinner spinner(String[] items) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            @Override public View getView(int p, View v, ViewGroup g) {
                TextView t = (TextView) super.getView(p, v, g); t.setTextColor(CREAM); return t;
            }
            @Override public View getDropDownView(int p, View v, ViewGroup g) {
                TextView t = (TextView) super.getDropDownView(p, v, g);
                t.setTextColor(CREAM); t.setBackgroundColor(PANEL); t.setPadding(dp(14), dp(12), dp(14), dp(12)); return t;
            }
        };
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        return s;
    }

    private Switch sw(String label, boolean on) {
        Switch s = new Switch(this);
        s.setText(label); s.setTextColor(CREAM); s.setChecked(on); s.setTextSize(15);
        s.setPadding(0, dp(6), 0, dp(6));
        return s;
    }

    private TextView label(String s) {
        TextView t = text(s, 12, DIM, false);
        t.setPadding(0, dp(10), 0, dp(3));
        return t;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("reel", MODE_PRIVATE);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(WOOD);
        sv.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(36), dp(16), dp(40));
        sv.addView(root);
        setContentView(sv);

        TextView title = text("IDEAWOOD REEL STUDIO", 20, AMBER, true);
        title.setLetterSpacing(0.12f);
        root.addView(title);
        root.addView(text("Describe a video. Get a finished reel with voice, music and loud, clean audio.", 13, DIM, false));
        engineTv = text("Checking video engine...", 12, DIM, false);
        engineTv.setPadding(0, dp(6), 0, 0);
        root.addView(engineTv);
        Button test = button("Test the video engine", false);
        test.setOnClickListener(v -> runEngineTest(test));
        root.addView(test);

        LinearLayout c1 = card();
        c1.addView(text("Your Reel API key", 13, CREAM, true));
        keyBox = new EditText(this);
        keyBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyBox.setHint("Paste the key from quotetube.lovable.app");
        keyBox.setSingleLine(true);
        styleInput(keyBox);
        c1.addView(keyBox);
        remember = new CheckBox(this);
        remember.setText("Remember on this phone"); remember.setTextColor(DIM); remember.setChecked(true);
        c1.addView(remember);
        root.addView(c1);

        LinearLayout c2 = card();
        c2.addView(text("What is the video about?", 13, CREAM, true));
        promptBox = new EditText(this);
        promptBox.setHint("e.g. 5 motivational quotes about discipline, cinematic");
        promptBox.setMinLines(3); promptBox.setGravity(Gravity.TOP);
        promptBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        styleInput(promptBox);
        c2.addView(promptBox);
        c2.addView(label("Format"));
        fmtSp = spinner(new String[]{"Portrait 9:16 (Reels / TikTok / Shorts)", "Landscape 16:9 (YouTube)", "Square 1:1"});
        c2.addView(fmtSp);
        c2.addView(label("Quality"));
        qualSp = spinner(new String[]{"720p - faster", "1080p - sharper, slower"});
        c2.addView(qualSp);
        root.addView(c2);

        LinearLayout c3 = card();
        c3.addView(text("Sound", 13, CREAM, true));
        narr = sw("AI narration", true);
        music = sw("Background music (ducks under the voice)", true);
        enh = sw("Enhance audio: noise removal, clarity, loudness", true);
        c3.addView(narr); c3.addView(music); c3.addView(enh);
        c3.addView(label("Loudness target"));
        lufsSp = spinner(new String[]{"-14 LUFS - standard for Reels, TikTok, Shorts", "-12 LUFS - louder", "-16 LUFS - quieter"});
        c3.addView(lufsSp);
        root.addView(c3);

        create = button("Create video", true);
        create.setOnClickListener(v -> onCreateClicked());
        root.addView(create);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(ColorStateList.valueOf(AMBER));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, dp(8));
        blp.topMargin = dp(12);
        bar.setLayoutParams(blp);
        root.addView(bar);
        statusTv = text("", 14, CREAM, false);
        statusTv.setPadding(0, dp(6), 0, 0);
        root.addView(statusTv);
        errorTv = text("", 13, 0xFFFF8A8A, false);
        root.addView(errorTv);

        resultCard = card();
        resultCard.addView(text("Your video is ready", 15, AMBER, true));
        resultTv = text("", 13, DIM, false);
        resultCard.addView(resultTv);
        playBtn = button("Play", true);
        shareBtn = button("Share", false);
        playBtn.setOnClickListener(v -> openVideo(false));
        shareBtn.setOnClickListener(v -> openVideo(true));
        resultCard.addView(playBtn); resultCard.addView(shareBtn);
        root.addView(resultCard);

        // saved settings
        keyBox.setText(sp.getString("key", ""));
        promptBox.setText(sp.getString("prompt", ""));
        fmtSp.setSelection(sp.getInt("fmt", 0));
        qualSp.setSelection(sp.getInt("qual", 0));
        lufsSp.setSelection(sp.getInt("lufs", 0));
        narr.setChecked(sp.getBoolean("narr", true));
        music.setChecked(sp.getBoolean("music", true));
        enh.setChecked(sp.getBoolean("enh", true));

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);

        new Thread(() -> {
            String msg, ok;
            try { msg = "Video engine ready: " + Ffmpeg.version(this); ok = "1"; }
            catch (Exception e) { msg = "Video engine problem: " + e.getMessage(); ok = "0"; }
            final String m = msg; final boolean good = ok.equals("1");
            runOnUiThread(() -> { engineTv.setText(m); engineTv.setTextColor(good ? 0xFF8FD694 : 0xFFFF8A8A); });
        }).start();
        refresh();
    }

    @Override protected void onResume() { super.onResume(); RenderService.listener = this::refresh; refresh(); }
    @Override protected void onPause() { super.onPause(); RenderService.listener = null; }

    private void onCreateClicked() {
        if (RenderService.state.running) { RenderService.cancel(); return; }
        String key = keyBox.getText().toString().trim(), prompt = promptBox.getText().toString().trim();
        if (key.isEmpty()) { toast("Paste your API key first."); return; }
        if (prompt.isEmpty()) { toast("Describe the video first."); return; }
        SharedPreferences.Editor e = sp.edit();
        e.putString("key", remember.isChecked() ? key : "");
        e.putString("prompt", prompt).putInt("fmt", fmtSp.getSelectedItemPosition()).putInt("qual", qualSp.getSelectedItemPosition())
                .putInt("lufs", lufsSp.getSelectedItemPosition()).putBoolean("narr", narr.isChecked())
                .putBoolean("music", music.isChecked()).putBoolean("enh", enh.isChecked()).apply();
        Pipeline.Options o = new Pipeline.Options();
        o.format = fmtSp.getSelectedItemPosition();
        o.hd = qualSp.getSelectedItemPosition() == 1;
        o.narrate = narr.isChecked(); o.music = music.isChecked(); o.enhance = enh.isChecked();
        int l = lufsSp.getSelectedItemPosition();
        o.lufs = l == 1 ? -12.0 : l == 2 ? -16.0 : -14.0;
        RenderService.start(this, key, prompt, o);
        refresh();
    }

    private void refresh() {
        RenderService.State s = RenderService.state;
        boolean run;
        String status, err, notes, credits;
        double pct; Uri res; double dur;
        synchronized (s) { run = s.running; status = s.status; err = s.error; pct = s.progress; res = s.result; notes = s.notes; credits = s.credits; dur = s.duration; }
        create.setText(run ? "Cancel" : "Create video");
        bar.setVisibility(run || pct > 0 ? View.VISIBLE : View.GONE);
        bar.setProgress((int) pct);
        statusTv.setText(status == null ? "" : (run ? status + "  (" + (int) pct + "%)" : status));
        errorTv.setText(err == null ? "" : err);
        resultCard.setVisibility(res != null && !run ? View.VISIBLE : View.GONE);
        if (res != null) {
            String t = String.format(java.util.Locale.US, "%.0f seconds. Saved in Movies / Ideawood Reel.", dur);
            if (!notes.isEmpty()) t += "\n\nNotes:\n" + notes;
            if (!credits.isEmpty()) t += "\n\nMedia credits (please keep when posting):\n" + credits;
            resultTv.setText(t);
        }
    }

    /** Renders a 3 second clip with the audio enhancement chain, to prove the engine works on this phone. */
    private void runEngineTest(Button btn) {
        btn.setEnabled(false);
        engineTv.setText("Testing... (renders a 3 second clip)");
        engineTv.setTextColor(DIM);
        new Thread(() -> {
            long t0 = System.currentTimeMillis();
            String msg; boolean ok;
            java.io.File out = new java.io.File(getCacheDir(), "selftest.mp4");
            try {
                Ffmpeg.reset();
                java.util.List<String> a = java.util.Arrays.asList("-f", "lavfi", "-i", "testsrc2=s=320x568:d=3:r=30",
                        "-f", "lavfi", "-i", "sine=f=200:d=3,volume=0.05",
                        "-filter_complex", "[1:a]" + Pipeline.voiceChain(-14.0) + "[a]",
                        "-map", "0:v", "-map", "[a]", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p",
                        "-c:a", "aac", "-b:a", "128k", "-t", "3", out.getAbsolutePath());
                Ffmpeg.run(this, a, null);
                msg = String.format(java.util.Locale.US, "Engine test passed in %.1f s: H.264 video and audio enhancement work on this phone.",
                        (System.currentTimeMillis() - t0) / 1000.0);
                ok = out.length() > 1000;
                if (!ok) msg = "Engine test produced an empty file.";
            } catch (Exception e) {
                ok = false;
                msg = "Engine test failed: " + e.getMessage();
            }
            out.delete();
            final String m = msg; final boolean good = ok;
            runOnUiThread(() -> { engineTv.setText(m); engineTv.setTextColor(good ? 0xFF8FD694 : 0xFFFF8A8A); btn.setEnabled(true); });
        }).start();
    }

    private void openVideo(boolean share) {
        Uri u = RenderService.state.result;
        if (u == null) return;
        Intent i;
        if (share) {
            i = new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i = Intent.createChooser(i, "Share video");
        } else {
            i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        try { startActivity(i); } catch (Exception e) { toast("No app found to open the video."); }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
