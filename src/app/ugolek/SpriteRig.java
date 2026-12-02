package app.ugolek;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;

/**
 * Asset-driven cat: reads cat_rig.json and the sprite images, and draws a sprite with
 * transforms around its normalized pivot. The cat's body is NEVER drawn with primitives:
 * a missing image is shown as a technical placeholder naming the expected file.
 *
 * Lookup order for each sprite: app files on the phone (getExternalFilesDir()/cat/..., filled by the
 * in-app importer or adb push) -> APK assets (assets/cat/...) -> res/drawable "cat_<key>" (vectors).
 * cat_rig.json is read from getExternalFilesDir()/cat_rig.json if present, else from assets.
 */
final class SpriteRig {

    static final class Sprite {
        String key, file, source;
        float pivotX = 0.5f, pivotY = 0.97f, grabX = 0.5f, grabY = 0.1f, scale = 1f, aspect = 1f;
        boolean facesRight = true, optional;
        Bitmap bmp;
        Drawable drawable;
        Bitmap[] blink;
        Gait gait;
        Gesture gesture;
        float[] landmarks;
        final float[] mesh = new float[2 * 17 * 25];

        boolean present() { return bmp != null || drawable != null; }

        /** width / height of the real image (or of the placeholder). */
        float ratio() {
            if (bmp != null) return bmp.getWidth() / (float) bmp.getHeight();
            if (drawable != null && drawable.getIntrinsicHeight() > 0)
                return drawable.getIntrinsicWidth() / (float) drawable.getIntrinsicHeight();
            return aspect;
        }
    }

    static final class State {
        final String name;
        final JSONObject cfg;
        final String[] nextKeys;
        final float[] nextW;

        State(String name, JSONObject cfg) {
            this.name = name;
            this.cfg = cfg;
            JSONObject n = cfg.optJSONObject("next");
            ArrayList<String> k = new ArrayList<>();
            ArrayList<Float> w = new ArrayList<>();
            if (n != null) {
                for (Iterator<String> it = n.keys(); it.hasNext(); ) {
                    String key = it.next();
                    k.add(key);
                    w.add((float) n.optDouble(key, 0));
                }
            }
            nextKeys = k.toArray(new String[0]);
            nextW = new float[w.size()];
            for (int i = 0; i < nextW.length; i++) nextW[i] = w.get(i);
        }

        float f(String key, float def) { return (float) cfg.optDouble(key, def); }

        float min(String key, float def) {
            JSONArray a = cfg.optJSONArray(key);
            return a != null ? (float) a.optDouble(0, def) : f(key, def);
        }

        float max(String key, float def) {
            JSONArray a = cfg.optJSONArray(key);
            return a != null ? (float) a.optDouble(1, def) : f(key, def);
        }

        String s(String key) { String v = cfg.optString(key, ""); return v.isEmpty() ? null : v; }

        /** "sprites": [...] or a single "sprite". */
        String[] spriteList() {
            JSONArray a = cfg.optJSONArray("sprites");
            if (a != null) {
                String[] r = new String[a.length()];
                for (int i = 0; i < r.length; i++) r[i] = a.optString(i);
                return r;
            }
            String one = s("sprite");
            return one == null ? new String[0] : new String[]{one};
        }
    }

    final LinkedHashMap<String, Sprite> sprites = new LinkedHashMap<>();
    final LinkedHashMap<String, State> states = new LinkedHashMap<>();
    float baseHeightDp = 120f;
    JSONObject motion = new JSONObject();
    // optional separate tail layer
    String tailKey;
    float tailSwing = 9f, tailPeriod = 1.9f;
    final LinkedHashMap<String, float[]> tailAnchors = new LinkedHashMap<>();
    String configSource = "assets";
    String error;

    // drawing helpers (no allocations per frame)
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint phFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint phStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint phText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dbg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private float dashFor = -1f;

    private SpriteRig() {
        phFill.setColor(0x26FF7A4D);
        phStroke.setStyle(Paint.Style.STROKE);
        phStroke.setColor(0xFFFF7A4D);
        phText.setColor(0xFFB2441F);
        phText.setTextAlign(Paint.Align.CENTER);
        dbg.setStyle(Paint.Style.STROKE);
    }

    static File userDir(Context c) {
        File d = c.getExternalFilesDir(null);
        return d != null ? d : c.getFilesDir();
    }

    static SpriteRig load(Context c, int maxSidePx) {
        SpriteRig r = new SpriteRig();
        try {
            String json;
            File override = new File(userDir(c), "cat_rig.json");
            if (override.isFile()) {
                json = read(new FileInputStream(override));
                r.configSource = override.getAbsolutePath();
            } else {
                json = read(c.getAssets().open("cat_rig.json"));
            }
            JSONObject root = new JSONObject(json);
            r.baseHeightDp = (float) root.optDouble("baseHeightDp", 120);
            JSONObject m = root.optJSONObject("motion");
            if (m != null) r.motion = m;
            JSONObject sp = root.getJSONObject("sprites");
            for (Iterator<String> it = sp.keys(); it.hasNext(); ) {
                String key = it.next();
                JSONObject o = sp.getJSONObject(key);
                Sprite s = new Sprite();
                s.key = key;
                s.landmarks = PoseChange.landmarks(key);
                s.file = o.optString("file", "cat/" + key + ".png");
                JSONArray pv = o.optJSONArray("pivot");
                if (pv != null) { s.pivotX = (float) pv.optDouble(0, 0.5); s.pivotY = (float) pv.optDouble(1, 0.97); }
                JSONArray gb = o.optJSONArray("grab");
                if (gb != null) { s.grabX = (float) gb.optDouble(0, 0.5); s.grabY = (float) gb.optDouble(1, 0.1); }
                s.scale = (float) o.optDouble("scale", 1);
                s.aspect = (float) o.optDouble("aspect", 1);
                s.facesRight = o.optBoolean("facesRight", true);
                s.optional = o.optBoolean("optional", false);
                r.loadImage(c, s, maxSidePx);
                r.sprites.put(key, s);
            }
            JSONObject st = root.getJSONObject("states");
            for (Iterator<String> it = st.keys(); it.hasNext(); ) {
                String key = it.next();
                r.states.put(key, new State(key, st.getJSONObject(key)));
            }
            JSONObject tail = root.optJSONObject("tail");
            if (tail != null) {
                r.tailKey = tail.optString("sprite", null);
                r.tailSwing = (float) tail.optDouble("swingDeg", 9);
                r.tailPeriod = (float) tail.optDouble("period", 1.9);
                JSONObject an = tail.optJSONObject("anchors");
                if (an != null) {
                    for (Iterator<String> it = an.keys(); it.hasNext(); ) {
                        String key = it.next();
                        JSONArray a = an.getJSONArray(key);
                        r.tailAnchors.put(key, new float[]{(float) a.optDouble(0), (float) a.optDouble(1)});
                    }
                }
            }
        } catch (Exception e) {
            r.error = "cat_rig.json: " + e.getMessage();
        }
        return r;
    }

    private static String read(InputStream in) throws Exception {
        try (InputStream is = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        }
    }

    private void loadImage(Context c, Sprite s, int maxSide) {
        // 1. user files on the phone
        File f = new File(userDir(c), s.file);
        if (f.isFile()) {
            s.bmp = decode(() -> new FileInputStream(f), maxSide);
            if (s.bmp != null) { s.source = "телефон"; return; }
        }
        // 2. APK assets
        try {
            c.getAssets().open(s.file).close();
            s.bmp = decode(() -> c.getAssets().open(s.file), maxSide);
            if (s.bmp != null) {
                s.source = "APK";
                if (!s.key.startsWith("walk_") && !s.key.equals("sit_front")) s.gesture = new Gesture(s.key);
                if ("walk_side".equals(s.key) || "walk_front".equals(s.key) || "walk_back".equals(s.key)) {
                    Bitmap[] parts = new Bitmap[5];
                    boolean complete = true;
                    for (int i = 0; i < parts.length; i++) {
                        final String file = "cat/" + s.key + "_layer" + i + ".png";
                        parts[i] = decode(() -> c.getAssets().open(file), maxSide);
                        complete &= parts[i] != null;
                    }
                    if (complete) { s.gait = new Gait(parts, !s.key.equals("walk_side")); s.gait.rear = s.key.equals("walk_back"); }
                }
                if ("sit_front".equals(s.key)) {
                    s.blink = new Bitmap[5];
                    s.blink[0] = s.bmp;
                    for (int i = 1; i < 5; i++) {
                        final String file = "cat/idle_blink_" + i + ".png";
                        Bitmap frame = decode(() -> c.getAssets().open(file), 2048);
                        s.blink[i] = frame == null ? s.bmp : frame;
                    }
                }
                return;
            }
        } catch (Exception ignored) { }
        // 3. res/drawable cat_<key> (e.g. a VectorDrawable converted from SVG)
        int id = c.getResources().getIdentifier("cat_" + s.key, "drawable", c.getPackageName());
        if (id != 0) {
            try {
                s.drawable = c.getDrawable(id);
                if (s.drawable != null) s.source = "res";
            } catch (Exception ignored) { }
        }
    }

    interface Opener { InputStream open() throws Exception; }

    private static Bitmap decode(Opener op, int maxSide) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream is = op.open()) { BitmapFactory.decodeStream(is, null, o); }
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > maxSide) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            try (InputStream is = op.open()) { return BitmapFactory.decodeStream(is, null, o2); }
        } catch (Exception e) {
            return null;
        }
    }

    Sprite sprite(String key) { return key == null ? null : sprites.get(key); }

    boolean has(String key) { Sprite s = sprite(key); return s != null && s.present(); }

    State state(String name) { return states.get(name); }

    float motion(String key, float def) { return (float) motion.optDouble(key, def); }

    /** On-screen size of a sprite in px. */
    float heightPx(Sprite s, float px1dp, float userSize) { return baseHeightDp * s.scale * px1dp * userSize; }

    float widthPx(Sprite s, float px1dp, float userSize) { return heightPx(s, px1dp, userSize) * s.ratio(); }

    /**
     * Draws a sprite so that its normalized point (pnx, pny) lands on (ax, ay), then applies
     * rotation and scale around that point. flip mirrors horizontally (also through 0 for a turn).
     */
    void draw(Canvas c, Sprite s, float ax, float ay, float pnx, float pny, float w, float h,
              float rotDeg, float sx, float sy, float tailAngle, boolean debug, float px1dp) {
        c.save();
        c.translate(ax, ay);
        c.rotate(rotDeg);
        c.scale(sx, sy);
        c.translate(-pnx * w, -pny * h);
        // separate tail layer behind the body, swinging around its own pivot
        Sprite tail = sprite(tailKey);
        float[] ta = tailAnchors.get(s.key);
        if (tail != null && tail.present() && ta != null) {
            float th = h / s.scale * tail.scale, tw = th * tail.ratio();
            c.save();
            c.translate(ta[0] * w, ta[1] * h);
            c.rotate(tailAngle);
            c.translate(-tail.pivotX * tw, -tail.pivotY * th);
            image(c, tail, tw, th);
            c.restore();
        }
        if (s.present()) image(c, s, w, h);
        else placeholder(c, s, w, h, px1dp);
        if (debug) {
            dbg.setStrokeWidth(1.2f * px1dp / Math.max(0.2f, Math.abs(sx)));
            dbg.setColor(0xAA2A9DF4);
            rf.set(0, 0, w, h);
            c.drawRect(rf, dbg);
            dbg.setColor(0xFFFF2D55);
            float r = 4f * px1dp;
            c.drawLine(s.pivotX * w - r, s.pivotY * h, s.pivotX * w + r, s.pivotY * h, dbg);
            c.drawLine(s.pivotX * w, s.pivotY * h - r, s.pivotX * w, s.pivotY * h + r, dbg);
            dbg.setColor(0xFF34C759);
            c.drawCircle(s.grabX * w, s.grabY * h, r * 0.7f, dbg);
        }
        c.restore();
    }

    private void image(Canvas c, Sprite s, float w, float h) {
        rf.set(0, 0, w, h);
        if (s.bmp != null) {
            if (s.blink != null) drawIdle(c, s, w, h);
            else if (s.gait != null) s.gait.draw(c, w, h, bmpPaint);
            else if (s.gesture != null) s.gesture.draw(c,s,w,h,bmpPaint);
            else c.drawBitmap(s.bmp, null, rf, bmpPaint);
        } else if (s.drawable != null) {
            s.drawable.setBounds(0, 0, Math.round(w), Math.round(h));
            s.drawable.draw(c);
        }
    }

    private void drawIdle(Canvas canvas, Sprite sprite, float width, float height) {
        long now = android.os.SystemClock.uptimeMillis();
        int phase = (int)(now % 4230);
        int blink = phase < 216 ? Math.min(4, Math.min(phase, 216 - phase) / 21) : 0;
        float sway = (float)Math.sin((now % 3700) * (2 * Math.PI / 3700));
        float earPulse = Math.max(0f, 1f - Math.abs((now % 6100) - 350f) / 200f);
        float gaze = (float)Math.sin((now % 7300) * (2 * Math.PI / 7300));
        int index = 0;
        for (int row = 0; row <= 24; row++) {
            float y = row / 24f;
            for (int col = 0; col <= 16; col++) {
                float x = col / 16f;
                float tail = Math.max(0, (x - .61f) / .39f) * Math.min(1, Math.max(0, (y - .82f) * 12));
                float ear = Math.max(0f, 1f - y / .16f) * earPulse;
                float eyeDistance = Math.min(Math.abs(x - .34f), Math.abs(x - .59f));
                float eye = Math.max(0f, 1f - eyeDistance / .08f) * Math.max(0f, 1f - Math.abs(y - .22f) / .05f);
                sprite.mesh[index++] = width * (x + .012f * ear + .007f * eye * gaze);
                sprite.mesh[index++] = height * (y + .014f * tail * tail * sway);
            }
        }
        canvas.drawBitmapMesh(sprite.blink[blink], 16, 24, sprite.mesh, 0, null, 0, bmpPaint);
    }

    /** Technical placeholder: dashed frame + the expected file name. Not a cat on purpose. */
    private void placeholder(Canvas c, Sprite s, float w, float h, float px1dp) {
        float rad = 10f * px1dp;
        rf.set(0, 0, w, h);
        c.drawRoundRect(rf, rad, rad, phFill);
        if (dashFor != px1dp) {
            dashFor = px1dp;
            phStroke.setStrokeWidth(1.6f * px1dp);
            phStroke.setPathEffect(new DashPathEffect(new float[]{6f * px1dp, 4f * px1dp}, 0));
        }
        c.drawRoundRect(rf, rad, rad, phStroke);
        String l1 = "missing:", l2 = s.file;
        float ts = 11f * px1dp;
        phText.setTextSize(ts);
        float tw = phText.measureText(l2);
        if (tw > w * 0.92f) { ts *= w * 0.92f / tw; phText.setTextSize(ts); }
        c.drawText(l1, w / 2f, h / 2f - ts * 0.3f, phText);
        c.drawText(l2, w / 2f, h / 2f + ts * 1.0f, phText);
    }
}
