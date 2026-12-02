package app.ugolek;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

/** Things the cat drags onto the screen: notes and "gifts". */
final class Item {
    static final int NOTE = 0, YARN = 1, MOUSE = 2, FISH = 3, SOCK = 4, BOWL = 5, BOX = 6;
    /** Box geometry in box-dp units, relative to the box centre. */
    static final float BOX_FLOOR = 26f, BOX_RIM = -18f;

    final int type;
    String text;
    int tint;
    float x, y, vx, vy, rot, vrot;
    float scale = 1f, alpha = 1f;
    /** Pixels per dp used for drawing (0 = plain dp); boxes scale with the cat. */
    float u;
    /** Vertical offset (px) from the item origin to the centre of its window. */
    float oy;
    boolean carried, dragging, offscreenOk, dying, removed, hidden;
    float dieT, popT = 1f;
    // window bookkeeping (owned by the service)
    Object view, lp;
    int wPx, hPx;

    Item(int type) { this.type = type; }

    /** Size in dp of the item's box. */
    static float wDp(int type) {
        switch (type) {
            case NOTE: return 150;
            case YARN: return 46;
            case MOUSE: return 58;
            case FISH: return 62;
            case SOCK: return 44;
            case BOX: return 156;
            default: return 78;
        }
    }

    static float hDp(int type) {
        switch (type) {
            case NOTE: return 150;
            case YARN: return 46;
            case MOUSE: return 34;
            case FISH: return 30;
            case SOCK: return 56;
            case BOX: return 92;
            default: return 40;
        }
    }

    boolean knockable() {
        return type != BOWL && type != BOX && !carried && !dragging && !dying && !offscreenOk && !hidden;
    }

    // ------------------------------------------------------------------ art

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();
    private static final RectF R = new RectF();
    private static final TextPaint TP = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    /** Draws the item centred at (cx, cy); dp = pixels per dp. */
    static void draw(Canvas c, Item it, float cx, float cy, float dp, float extraScale) {
        if (it.hidden) return;
        if (it.u > 0) dp = it.u;
        if (it.type == BOX) {
            int a = (int) (255 * Math.max(0f, Math.min(1f, it.alpha)));
            c.save();
            c.translate(cx, cy);
            c.scale(it.scale, it.scale);
            drawBoxBack(c, 0, 0, dp, a);
            drawBoxFront(c, 0, 0, dp, a);
            c.restore();
            return;
        }
        c.save();
        c.translate(cx, cy);
        c.rotate(it.rot);
        float s = it.scale * extraScale;
        c.scale(s, s);
        int a = (int) (255 * Math.max(0f, Math.min(1f, it.alpha)));
        switch (it.type) {
            case NOTE: drawNote(c, it, dp, a); break;
            case YARN: drawYarn(c, it, dp, a); break;
            case MOUSE: drawMouse(c, dp, a); break;
            case FISH: drawFish(c, dp, a); break;
            case SOCK: drawSock(c, it, dp, a); break;
            default: drawBowl(c, dp, a);
        }
        c.restore();
    }

    private static int al(int color, int a) { return (color & 0x00FFFFFF) | (((color >>> 24) * a / 255) << 24); }

    private static void drawNote(Canvas c, Item it, float dp, int a) {
        float w = 132 * dp, h = 132 * dp;
        P.setStyle(Paint.Style.FILL);
        P.setColor(al(0x33000000, a));
        R.set(-w / 2 + 3 * dp, -h / 2 + 5 * dp, w / 2 + 3 * dp, h / 2 + 5 * dp);
        c.drawRoundRect(R, 4 * dp, 4 * dp, P);
        P.setColor(al(it.tint != 0 ? it.tint : 0xFFFFF1A6, a));
        R.set(-w / 2, -h / 2, w / 2, h / 2);
        c.drawRoundRect(R, 3 * dp, 3 * dp, P);
        // folded corner
        P.setColor(al(0x22000000, a));
        PATH.reset();
        PATH.moveTo(w / 2, h / 2 - 18 * dp);
        PATH.lineTo(w / 2 - 18 * dp, h / 2);
        PATH.lineTo(w / 2, h / 2);
        PATH.close();
        c.drawPath(PATH, P);
        // tape
        P.setColor(al(0x66FFFFFF, a));
        c.save();
        c.rotate(-4);
        R.set(-22 * dp, -h / 2 - 7 * dp, 22 * dp, -h / 2 + 7 * dp);
        c.drawRect(R, P);
        c.restore();
        // text
        TP.setColor(al(0xFF2B2B2B, a));
        TP.setTextSize(17 * dp);
        TP.setTypeface(Typeface.create("casual", Typeface.BOLD));
        String t = it.text == null ? "мяу" : it.text;
        StaticLayout sl = StaticLayout.Builder.obtain(t, 0, t.length(), TP, (int) (w - 22 * dp))
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0, 1.05f).build();
        c.save();
        c.translate(-w / 2 + 11 * dp, -sl.getHeight() / 2f - 6 * dp);
        sl.draw(c);
        c.restore();
        // paw stamp
        drawPaw(c, w / 2 - 26 * dp, h / 2 - 26 * dp, 9 * dp, al(0x55000000, a), -15);
    }

    static void drawPaw(Canvas c, float x, float y, float r, int color, float rot) {
        P.setStyle(Paint.Style.FILL);
        P.setColor(color);
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        R.set(-r * 0.62f, -r * 0.15f, r * 0.62f, r * 0.75f);
        c.drawOval(R, P);
        c.drawCircle(-r * 0.62f, -r * 0.45f, r * 0.24f, P);
        c.drawCircle(-r * 0.22f, -r * 0.75f, r * 0.25f, P);
        c.drawCircle(r * 0.22f, -r * 0.75f, r * 0.25f, P);
        c.drawCircle(r * 0.62f, -r * 0.45f, r * 0.24f, P);
        c.restore();
    }

    private static void drawYarn(Canvas c, Item it, float dp, int a) {
        float r = 20 * dp;
        int col = it.tint != 0 ? it.tint : 0xFFE84A6A;
        P.setStyle(Paint.Style.FILL);
        P.setColor(al(col, a));
        c.drawCircle(0, 0, r, P);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(1.6f * dp);
        P.setColor(al(0x55FFFFFF, a));
        for (int i = -2; i <= 2; i++) {
            R.set(-r * 1.6f, -r + i * 6 * dp - r * 0.4f, r * 1.6f, r + i * 6 * dp + r * 0.4f);
            c.save();
            c.clipPath(circlePath(r));
            c.drawArc(R, 200, 140, false, P);
            c.restore();
        }
        c.save();
        c.rotate(70);
        for (int i = -1; i <= 1; i++) {
            R.set(-r * 1.4f, -r + i * 7 * dp, r * 1.4f, r + i * 7 * dp);
            c.save();
            c.clipPath(circlePath(r));
            c.drawArc(R, 200, 140, false, P);
            c.restore();
        }
        c.restore();
        // loose thread
        P.setColor(al(col, a));
        P.setStrokeWidth(2f * dp);
        PATH.reset();
        PATH.moveTo(r * 0.7f, r * 0.7f);
        PATH.cubicTo(r * 1.2f, r * 1.3f, r * 0.3f, r * 1.5f, r * 1.0f, r * 1.9f);
        c.drawPath(PATH, P);
        P.setStyle(Paint.Style.FILL);
    }

    private static Path circlePath(float r) {
        Path p = new Path();
        p.addCircle(0, 0, r, Path.Direction.CW);
        return p;
    }

    private static void drawMouse(Canvas c, float dp, int a) {
        P.setStyle(Paint.Style.FILL);
        P.setColor(al(0xFF9AA0A8, a));
        R.set(-20 * dp, -11 * dp, 14 * dp, 11 * dp);
        c.drawOval(R, P);
        PATH.reset();
        PATH.moveTo(10 * dp, -9 * dp);
        PATH.lineTo(26 * dp, 0);
        PATH.lineTo(10 * dp, 9 * dp);
        PATH.close();
        c.drawPath(PATH, P);
        P.setColor(al(0xFFF3A5B8, a));
        c.drawCircle(4 * dp, -11 * dp, 6 * dp, P);
        c.drawCircle(26 * dp, 0, 2.2f * dp, P);
        P.setColor(al(0xFF202020, a));
        c.drawCircle(16 * dp, -3 * dp, 1.6f * dp, P);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(2f * dp);
        P.setStrokeCap(Paint.Cap.ROUND);
        P.setColor(al(0xFFF3A5B8, a));
        PATH.reset();
        PATH.moveTo(-20 * dp, 2 * dp);
        PATH.cubicTo(-30 * dp, 8 * dp, -24 * dp, 16 * dp, -28 * dp, 15 * dp);
        c.drawPath(PATH, P);
        P.setStyle(Paint.Style.FILL);
    }

    private static void drawFish(Canvas c, float dp, int a) {
        P.setStyle(Paint.Style.FILL);
        P.setColor(al(0xFF5DA9E9, a));
        R.set(-20 * dp, -10 * dp, 22 * dp, 10 * dp);
        c.drawOval(R, P);
        PATH.reset();
        PATH.moveTo(-16 * dp, 0);
        PATH.lineTo(-30 * dp, -10 * dp);
        PATH.lineTo(-27 * dp, 0);
        PATH.lineTo(-30 * dp, 10 * dp);
        PATH.close();
        c.drawPath(PATH, P);
        P.setColor(al(0xFFFFFFFF, a));
        c.drawCircle(13 * dp, -2 * dp, 3 * dp, P);
        P.setColor(al(0xFF1B2A3A, a));
        c.drawCircle(13.6f * dp, -2 * dp, 1.6f * dp, P);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(1.4f * dp);
        P.setColor(al(0x664A86C0, a));
        for (int i = 0; i < 3; i++) {
            float x = -8 * dp + i * 7 * dp;
            c.drawArc(x - 4 * dp, -6 * dp, x + 4 * dp, 6 * dp, -60, 120, false, P);
        }
        P.setStyle(Paint.Style.FILL);
    }

    private static void drawSock(Canvas c, Item it, float dp, int a) {
        P.setStyle(Paint.Style.FILL);
        int col = it.tint != 0 ? it.tint : 0xFF7E6BD6;
        P.setColor(al(col, a));
        PATH.reset();
        PATH.moveTo(-9 * dp, -24 * dp);
        PATH.lineTo(9 * dp, -24 * dp);
        PATH.lineTo(9 * dp, 8 * dp);
        PATH.quadTo(9 * dp, 22 * dp, -4 * dp, 22 * dp);
        PATH.lineTo(-16 * dp, 22 * dp);
        PATH.quadTo(-22 * dp, 14 * dp, -14 * dp, 8 * dp);
        PATH.lineTo(-9 * dp, 4 * dp);
        PATH.close();
        c.drawPath(PATH, P);
        P.setColor(al(0xFFFFFFFF, a));
        R.set(-9 * dp, -24 * dp, 9 * dp, -17 * dp);
        c.drawRect(R, P);
        P.setColor(al(0x55FFFFFF, a));
        for (int i = 0; i < 3; i++) c.drawRect(-9 * dp, (-11 + i * 7) * dp, 9 * dp, (-9 + i * 7) * dp, P);
    }

    // ------------------------------------------------------------------ cardboard box

    private static final int BOX_EDGE = 0xFF7A4F2A;

    private static void poly(Canvas c, float d, float cx, float cy, int color, float... xy) {
        PATH.reset();
        PATH.moveTo(cx + xy[0] * d, cy + xy[1] * d);
        for (int i = 2; i < xy.length; i += 2) PATH.lineTo(cx + xy[i] * d, cy + xy[i + 1] * d);
        PATH.close();
        P.setStyle(Paint.Style.FILL);
        P.setColor(color);
        c.drawPath(PATH, P);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeJoin(Paint.Join.ROUND);
        P.setStrokeWidth(1.6f * d);
        P.setColor(BOX_EDGE);
        c.drawPath(PATH, P);
        P.setStyle(Paint.Style.FILL);
    }

    /** Interior, back flap and side flaps: everything that is behind a cat sitting in the box. */
    static void drawBoxBack(Canvas c, float cx, float cy, float d, int a) {
        poly(c, d, cx, cy, al(0xFFC28A52, a), -44, -30, 44, -30, 40, -48, -40, -48);
        poly(c, d, cx, cy, al(0xFFD69C60, a), -52, -18, -44, -30, -72, -42, -76, -27);
        poly(c, d, cx, cy, al(0xFFD69C60, a), 52, -18, 44, -30, 72, -42, 76, -27);
        poly(c, d, cx, cy, al(0xFF5E3D20, a), -44, -30, 44, -30, 52, -18, -52, -18);
    }

    /** Front panel: drawn over the cat. */
    static void drawBoxFront(Canvas c, float cx, float cy, float d, int a) {
        poly(c, d, cx, cy, al(0xFFCF9459, a), -52, -18, 52, -18, 52, 34, -52, 34);
        P.setColor(al(0x22000000, a));
        R.set(cx - 52 * d, cy + 26 * d, cx + 52 * d, cy + 34 * d);
        c.drawRect(R, P);
        P.setColor(al(0x44FFFFFF, a));
        R.set(cx - 30 * d, cy - 4 * d, cx + 2 * d, cy + 4 * d);
        c.drawRoundRect(R, 2 * d, 2 * d, P);
        drawPaw(c, cx + 34 * d, cy + 12 * d, 7 * d, al(0x557A4F2A, a), 10);
    }

    /** Upside-down box the cat walks under (only paws and tail stick out). */
    static void drawBoxUpside(Canvas c, float cx, float cy, float d) {
        float hw = 66 * d, hh = 33 * d;
        poly(c, d, cx, cy, 0xFFCF9459, -66, -33, 66, -33, 66, 33, -66, 33);
        P.setColor(0xFFB9824B);
        R.set(cx - hw, cy - hh, cx + hw, cy - hh + 9 * d);
        c.drawRect(R, P);
        P.setColor(0x66FFFFFF);
        R.set(cx - 9 * d, cy - hh, cx + 9 * d, cy + hh);
        c.drawRect(R, P);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(1.6f * d);
        P.setColor(BOX_EDGE);
        c.drawRect(cx - hw, cy - hh, cx + hw, cy + hh, P);
        P.setStyle(Paint.Style.FILL);
        drawPaw(c, cx + 38 * d, cy + 10 * d, 7 * d, 0x557A4F2A, -12);
    }

    private static void drawBowl(Canvas c, float dp, int a) {
        P.setStyle(Paint.Style.FILL);
        P.setColor(al(0xFF8B5A2B, a));
        R.set(-30 * dp, -12 * dp, 30 * dp, -2 * dp);
        c.drawOval(R, P);
        for (int i = 0; i < 9; i++) {
            P.setColor(al(i % 2 == 0 ? 0xFFA86B33 : 0xFF6E4420, a));
            c.drawCircle((-22 + i * 5.5f) * dp, (-9 + (i % 3)) * dp, 3.2f * dp, P);
        }
        P.setColor(al(0xFF3E7CB1, a));
        PATH.reset();
        PATH.moveTo(-34 * dp, -8 * dp);
        PATH.lineTo(34 * dp, -8 * dp);
        PATH.lineTo(26 * dp, 14 * dp);
        PATH.lineTo(-26 * dp, 14 * dp);
        PATH.close();
        c.drawPath(PATH, P);
        P.setColor(al(0x55FFFFFF, a));
        drawPaw(c, 0, 4 * dp, 6 * dp, al(0x66FFFFFF, a), 0);
    }
}
