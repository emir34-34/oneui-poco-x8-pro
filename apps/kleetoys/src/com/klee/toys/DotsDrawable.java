package com.klee.toys;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Tek renkli ya da dort ceyrekli (kose renkleri) daire; null: renk secici icin renk tekerlegi. */
final class DotsDrawable extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] c;
    private final int edge;

    DotsDrawable(int edge, int... colors) { this.edge = edge; c = colors; }

    @Override public void draw(Canvas cv) {
        float w = getBounds().width(), h = getBounds().height(), r = Math.min(w, h) / 2;
        p.setStyle(Paint.Style.FILL);
        if (c == null) {
            p.setShader(new android.graphics.SweepGradient(w / 2, h / 2,
                    new int[]{0xffff0000, 0xffffff00, 0xff00ff00, 0xff00ffff, 0xff0000ff, 0xffff00ff, 0xffff0000}, null));
            cv.drawCircle(w / 2, h / 2, r, p);
            p.setShader(null);
        } else if (c.length == 1) {
            p.setColor(0xff000000 | c[0]); cv.drawCircle(w / 2, h / 2, r, p);
        } else for (int i = 0; i < 4; i++) { // 0 ust sol, saat yonunde
            p.setColor(0xff000000 | c[i]);
            cv.drawArc(w / 2 - r, h / 2 - r, w / 2 + r, h / 2 + r, 180 + 90 * i, 90, true, p);
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(r * 0.06f); p.setColor(edge);
        cv.drawCircle(w / 2, h / 2, r * 0.97f, p);
    }
    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
