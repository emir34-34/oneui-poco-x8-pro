package com.klee.toys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Sayfanin ustundeki cizim karti (Samsung Ayarlar'daki tanitim animasyonlari gibi): telefonun arkasi ve kamera halkalari.
 * Isik iki mercegin caminin icindeki, yan yana ince cizgilerden olusan halkalarda yanar: ust halkanin sol/sag yarisi
 * LED 0/1, alt halkanin sag/sol yarisi LED 2/3.
 * Isik aciksa LED'e giden kareler, kapaliysa secili efektin tanitimi cizilir; LED'e yazmaz.
 */
public class RingPreviewView extends View {
    interface OnCorner { void pick(int corner); }

    private final LedController led;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF r = new RectF();
    private final int[] rgb = new int[4];
    private final float[] smooth = new float[12];
    private static final int TICKS = 56;
    private final float[] cos = new float[TICKS], sin = new float[TICKS];
    private final Runnable changed = this::invalidate;
    private boolean moving;
    private OnCorner onCorner;
    private float s, px, pw, lx, ly1, ly2, lr;   // s: genislik; telefon ve mercek olculeri
    private Shader card, body;

    public RingPreviewView(Context c, AttributeSet a) {
        super(c, a);
        led = LedController.get(c);
        setContentDescription(c.getString(R.string.title));
    }

    void setOnCorner(OnCorner o) { onCorner = o; }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, Math.round(width * 0.518f)); // Samsung kartinin orani
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        s = w;
        pw = s * 0.70f; px = (s - pw) / 2; lr = pw * 0.130f;
        lx = px + pw * 0.235f; ly1 = h * 0.10f + pw * 0.205f; ly2 = ly1 + pw * 0.295f;
        for (int i = 0; i < TICKS; i++) { double a = 2 * Math.PI * (i + 0.5) / TICKS; cos[i] = (float) Math.cos(a); sin[i] = (float) Math.sin(a); }
        clip.reset();
        float rad = 26 * getResources().getDisplayMetrics().density;
        clip.addRoundRect(0, 0, w, h, rad, rad, Path.Direction.CW);
        card = new LinearGradient(0, 0, w, h, getContext().getColor(R.color.art_from), getContext().getColor(R.color.art_to), Shader.TileMode.CLAMP);
        body = new LinearGradient(px, 0, px + pw, h, getContext().getColor(R.color.art_body1), getContext().getColor(R.color.art_body2), Shader.TileMode.CLAMP);
    }

    private void compute() {
        moving = false;
        if (led.isOn()) System.arraycopy(led.engine.led.shown, 0, rgb, 0, 4);
        else {
            float t = SystemClock.uptimeMillis() / 1000f;
            if (led.mode() == LedController.STATIC) System.arraycopy(led.colors(), 0, rgb, 0, 4);
            else if (led.mode() == LedController.ANIM) Engine.frame(led.anim(), t % 3600, led.accent(), rgb);
            else { // muzik tanitimi: her vurusta kirmizi, arada mavi
                float beat = (float) Math.exp(-(t % 0.6f) * 6), mid = 0.35f + 0.25f * (float) Math.sin(t * 5);
                int c = ((int) (255 * beat) << 16) | (int) (255 * mid * (1 - beat));
                for (int i = 0; i < 4; i++) rgb[i] = c;
            }
        }
        for (int i = 0; i < 4; i++) for (int k = 0; k < 3; k++) {
            float v = (rgb[i] >> (16 - 8 * k)) & 255;
            float d = v - smooth[i * 3 + k];
            if (Math.abs(d) > 1) moving = true;
            smooth[i * 3 + k] += d * 0.45f;
        }
    }

    /** Kosenin rengi (tam parlak) ve parlakligi (alfa olarak). */
    private int color(int i, float alpha) {
        float a = smooth[i * 3], b = smooth[i * 3 + 1], c = smooth[i * 3 + 2], m = Math.max(a, Math.max(b, c));
        if (m < 2) return 0;
        float k = 255 / m, dim = 0.55f + 0.45f * led.engine.led.brightness;
        return ((int) (255 * alpha * dim * m / 255) << 24) | ((int) (a * k) << 16) | ((int) (b * k) << 8) | (int) (c * k);
    }

    private void glow(Canvas c, float x, float y, float rad, int col) {
        if (col >>> 24 == 0) return;
        p.setShader(new RadialGradient(x, y, rad, new int[]{col, (col & 0xffffff) | ((col >>> 24) * 2 / 5 << 24), col & 0xffffff},
                new float[]{0, 0.42f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, rad, p);
        p.setShader(null);
    }

    private void fill(int color) { p.setStyle(Paint.Style.FILL); p.setShader(null); p.setColor(color); }

    @Override protected void onDraw(Canvas c) {
        compute();
        int h = getHeight();
        c.save();
        c.clipPath(clip);
        fill(0xff000000); p.setShader(card); c.drawRect(0, 0, s, h, p); fill(0xff000000);
        if (led.mode() == LedController.MUSIC) bars(c, h);

        // telefonun arkasi
        r.set(px, h * 0.10f, px + pw, h * 2f);
        float rad = pw * 0.15f;
        fill(getContext().getColor(R.color.art_edge)); c.drawRoundRect(r, rad, rad, p);
        r.inset(s * 0.006f, s * 0.006f);
        fill(0xff000000); p.setShader(body); c.drawRoundRect(r, rad * 0.96f, rad * 0.96f, p);
        // kamera adasi
        float pad = lr * 1.34f;
        r.set(lx - pad, ly1 - pad, lx + pad, ly2 + pad);
        fill(getContext().getColor(R.color.art_island)); c.drawRoundRect(r, pad, pad, p);
        fill(0xff000000);
        halo(c, ly1, 0, 1); halo(c, ly2, 3, 2);
        lens(c, ly1); lens(c, ly2);
        ring(c, ly1, 0, 1); ring(c, ly2, 3, 2);
        // flas
        fill(getContext().getColor(R.color.art_edge)); c.drawCircle(px + pw * 0.505f, ly1, lr * 0.36f, p);
        fill(0xfffff3da); c.drawCircle(px + pw * 0.505f, ly1, lr * 0.24f, p);
        c.restore();
        if (isShown() && (moving || led.mode() != LedController.STATIC)) postInvalidateDelayed(16);
    }

    /** Camdan disari tasan hafif isik; gercekte de cok belirsiz. */
    private void halo(Canvas c, float y, int left, int right) {
        glow(c, lx - lr * 0.45f, y, lr * 1.75f, color(left, 0.38f));
        glow(c, lx + lr * 0.45f, y, lr * 1.75f, color(right, 0.38f));
    }

    /** Camin icindeki cizgili halka: sol ve sag LED'in rengi tepe ve altta birbirine karisir. */
    private void ring(Canvas c, float y, int left, int right) {
        int a = color(left, 1), b = color(right, 1);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT);
        for (int pass = 0; pass < 2; pass++) { // 0: bulanik parilti, 1: cizgiler
            p.setStrokeWidth(lr * (pass == 0 ? 0.13f : 0.052f));
            float r1 = lr * (pass == 0 ? 0.55f : 0.60f), r2 = lr * (pass == 0 ? 0.82f : 0.77f);
            for (int i = 0; i < TICKS; i++) {
                float w = Math.max(0, Math.min(1, 0.5f + cos[i] * 1.6f)); // 0 sol, 1 sag
                int col = blend(a, b, w);
                if (pass == 0) { if (col >>> 24 < 8) continue; col = (col & 0xffffff) | ((col >>> 24) / 5 << 24); }
                else { p.setColor(0xff262a33); c.drawLine(lx + cos[i] * r1, y + sin[i] * r1, lx + cos[i] * r2, y + sin[i] * r2, p); }
                p.setColor(col);
                c.drawLine(lx + cos[i] * r1, y + sin[i] * r1, lx + cos[i] * r2, y + sin[i] * r2, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static int blend(int a, int b, float w) {
        float aa = (a >>> 24) * (1 - w), ba = (b >>> 24) * w, t = aa + ba;
        if (t < 1) return 0;
        int r = 0;
        for (int k = 16; k >= 0; k -= 8) r |= (int) ((((a >> k) & 255) * aa + ((b >> k) & 255) * ba) / t) << k;
        return (int) t << 24 | r;
    }

    private void lens(Canvas c, float y) {
        fill(getContext().getColor(R.color.art_ring)); c.drawCircle(lx, y, lr * 1.06f, p);
        fill(0xff0b0c10); c.drawCircle(lx, y, lr * 0.98f, p);
        fill(0xff14161c); c.drawCircle(lx, y, lr * 0.48f, p);
        fill(0xff07080b); c.drawCircle(lx, y, lr * 0.36f, p);
        fill(0xff2c4a86); c.drawCircle(lx, y, lr * 0.17f, p);
        fill(0x66ffffff); c.drawCircle(lx - lr * 0.16f, y - lr * 0.18f, lr * 0.06f, p);
    }

    /** Muzik modunda telefonun iki yaninda seviyeye gore oynayan cubuklar. */
    private void bars(Canvas c, int h) {
        float lvl = 0, t = SystemClock.uptimeMillis() / 1000f;
        for (float v : smooth) lvl = Math.max(lvl, v / 255);
        float w = s * 0.016f, gap = s * 0.034f, cy = h * 0.56f;
        fill(0xff4d84f5);
        for (int side = 0; side < 2; side++) for (int i = 0; i < 3; i++) {
            float x = side == 0 ? px / 2 + (i - 1) * gap : s - px / 2 + (i - 1) * gap;
            float k = 0.12f + 0.88f * lvl * (0.55f + 0.45f * (float) Math.sin(t * (7 + i * 1.7f) + side * 2 + i));
            float half = Math.max(w / 2, h * 0.17f * k);
            c.drawRoundRect(x - w / 2, cy - half, x + w / 2, cy + half, w / 2, w / 2, p);
        }
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); led.listen(changed); }
    @Override protected void onDetachedFromWindow() { led.unlisten(changed); super.onDetachedFromWindow(); }
    @Override public void onVisibilityAggregated(boolean visible) { super.onVisibilityAggregated(visible); if (visible) invalidate(); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (onCorner == null || led.mode() != LedController.STATIC) return false;
        if (Math.abs(e.getX() - lx) > lr * 2.6f || e.getY() < ly1 - lr * 2 || e.getY() > ly2 + lr * 2) return false;
        if (e.getAction() == MotionEvent.ACTION_UP) {
            boolean left = e.getX() < lx, top = e.getY() < (ly1 + ly2) / 2;
            performClick();
            onCorner.pick(top ? (left ? 0 : 1) : (left ? 3 : 2));
        }
        return true;
    }
    @Override public boolean performClick() { return super.performClick(); }
}
