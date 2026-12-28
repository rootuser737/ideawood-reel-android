package com.ideawood.reel;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Draws the scene text on a transparent PNG: white text on a soft dark panel (port of the desktop caption). */
public class Captions {
    public static void render(String text, String author, int w, int h, File out) throws IOException {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        int margin = (int) (w * 0.09), maxW = w - 2 * margin, maxH = (int) (h * 0.55);
        int size = Math.max(18, (int) (w * 0.055));
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        StaticLayout lay;
        while (true) {
            tp.setTextSize(size);
            lay = StaticLayout.Builder.obtain(text, 0, text.length(), tp, maxW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).build();
            if (lay.getHeight() <= maxH || size <= 18) break;
            size -= 2;
        }
        TextPaint ap = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        ap.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        ap.setTextSize(Math.max(16, (int) (size * 0.62)));
        ap.setColor(Color.rgb(255, 214, 140));
        ap.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = ap.getFontMetrics();
        int aH = author.isEmpty() ? 0 : (int) (fm.descent - fm.ascent) + 14;
        int pad = (int) (size * 0.7);
        float textW = 0;
        for (int i = 0; i < lay.getLineCount(); i++) textW = Math.max(textW, lay.getLineWidth(i));
        float panelW = Math.min(w - margin, textW + 2 * pad);
        float panelH = lay.getHeight() + aH + 2 * pad;
        float px = (w - panelW) / 2f, py = (h - panelH) / 2f;

        Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG);
        panel.setColor(Color.argb(120, 0, 0, 0));
        cv.drawRoundRect(px, py, px + panelW, py + panelH, pad * 0.6f, pad * 0.6f, panel);

        cv.save();
        cv.translate(margin + 2, py + pad + 2);
        tp.setColor(Color.argb(160, 0, 0, 0));
        lay.draw(cv);
        cv.restore();
        cv.save();
        cv.translate(margin, py + pad);
        tp.setColor(Color.WHITE);
        lay.draw(cv);
        cv.restore();

        if (!author.isEmpty()) cv.drawText(author, w / 2f, py + pad + lay.getHeight() + 8 - fm.ascent, ap);
        try (FileOutputStream f = new FileOutputStream(out)) { bmp.compress(Bitmap.CompressFormat.PNG, 100, f); }
        bmp.recycle();
    }
}
