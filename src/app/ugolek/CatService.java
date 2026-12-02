package app.ugolek;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

/** Foreground service hosting the overlay cat (sprite based) and a light effects layer. */
public class CatService extends Service implements CatBrain.Host, Choreographer.FrameCallback,
        SensorEventListener, SharedPreferences.OnSharedPreferenceChangeListener {

    static volatile boolean running;
    static final String ACT_STOP = "app.ugolek.STOP", ACT_CALL = "app.ugolek.CALL",
            ACT_DEBUG = "app.ugolek.DEBUG", ACT_RELOAD = "app.ugolek.RELOAD";

    private WindowManager wm;
    private SpriteRig rig;
    private CatBrain brain;
    private final Sfx sfx = new Sfx();
    private Vibrator vib;
    private SharedPreferences prefs;
    private SensorManager sensors;
    private float dp;
    private boolean debugPivots;
    private final Handler h = new Handler(Looper.getMainLooper());

    private CatView catView;
    private WindowManager.LayoutParams catLp;
    private float cax, cay;               // where the sprite anchor sits inside the cat window
    private boolean layoutDirty = true;
    private int layoutSide = 1;
    private boolean layoutHang;

    private FxView fxView;
    private WindowManager.LayoutParams fxLp;
    private long fxIdleSince;

    private boolean loop;
    private long lastFrame;
    private long lastShake, shakeCandidate;

    // ------------------------------------------------------------------ lifecycle

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        wm = getSystemService(WindowManager.class);
        dp = getResources().getDisplayMetrics().density;
        VibratorManager vm = getSystemService(VibratorManager.class);
        vib = vm != null ? vm.getDefaultVibrator() : getSystemService(Vibrator.class);
        prefs = Prefs.get(this);
        startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);

        sfx.init();
        sfx.enabled = prefs.getBoolean(Prefs.SOUND, true);
        debugPivots = prefs.getBoolean(Prefs.DEBUG, false);
        rig = SpriteRig.load(this, 1400);
        brain = new CatBrain(rig, this);
        applyEnv();
        brain.spawn();

        // effects layer first (below the cat); hidden whenever it has nothing to show
        fxView = new FxView(this);
        fxView.setVisibility(View.GONE);
        fxLp = baseLp(false);
        Rect b = wm.getCurrentWindowMetrics().getBounds();
        fxLp.width = b.width();
        fxLp.height = b.height();
        fxLp.alpha = 0.8f; // Android 12+: touches pass through a non-touchable overlay only at <= 0.8 opacity
        wm.addView(fxView, fxLp);

        catView = new CatView(this);
        catLp = baseLp(true);
        relayout();
        wm.addView(catView, catLp);

        prefs.registerOnSharedPreferenceChangeListener(this);
        sensors = getSystemService(SensorManager.class);
        Sensor acc = sensors != null ? sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        if (acc != null) sensors.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenRx, f);
        startLoop();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent != null ? intent.getAction() : null;
        if (ACT_STOP.equals(a)) stopSelf();
        else if ("cat.BOX".equals(a)) brain.scene.box(brain);
        else if ("cat.OUT".equals(a)) brain.scene.outside(brain);
        else if ("cat.PET".equals(a)) brain.tap();
        else if (ACT_CALL.equals(a)) brain.call();
        else if (ACT_RELOAD.equals(a)) reloadRig();
        else if (ACT_DEBUG.equals(a)) {
            int s = intent.getIntExtra("state", -1);
            if (s >= 0 && s < CatBrain.NAMES.length && s != CatBrain.DRAGGED) brain.go(s);
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        stopLoop();
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        if (sensors != null) sensors.unregisterListener(this);
        try { unregisterReceiver(screenRx); } catch (Exception ignored) { }
        purr(false);
        safeRemove(catView);
        safeRemove(fxView);
        sfx.release();
        super.onDestroy();
    }

    private void safeRemove(View v) {
        try { wm.removeViewImmediate(v); } catch (Exception ignored) { }
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyEnv();
        Rect b = wm.getCurrentWindowMetrics().getBounds();
        fxLp.width = b.width();
        fxLp.height = b.height();
        try { wm.updateViewLayout(fxView, fxLp); } catch (Exception ignored) { }
        layoutDirty = true;
    }

    /** Screen area the cat may use: whole display minus system bars and the display cutout. */
    private void readHabits(){
        brain.allowPrints=prefs.getBoolean(Prefs.PRINTS,true);
        brain.autoOutside=prefs.getBoolean("outside",true);
        brain.autoBox=prefs.getBoolean("boxes",true);
        brain.curiosity=Prefs.mischief(prefs);
    }
    private void applyEnv() {
        readHabits();
        WindowMetrics m = wm.getCurrentWindowMetrics();
        Rect b = m.getBounds();
        Insets in = m.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        float pad = 4 * dp;
        brain.setEnv(dp, Prefs.size(prefs), b.left + in.left + pad, b.top + in.top + pad,
                b.right - in.right - pad, b.bottom - in.bottom - pad);
    }

    private void reloadRig() {
        SpriteRig fresh = SpriteRig.load(this, 1400);
        float x = brain.x, y = brain.y;
        brain = new CatBrain(fresh, this);
        rig = fresh;
        applyEnv();
        brain.x = x;
        brain.y = y;
        brain.go(CatBrain.IDLE_SIT);
        layoutDirty = true;
    }

    private final BroadcastReceiver screenRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) startLoop();
            else { stopLoop(); purr(false); }
        }
    };

    private void startLoop() {
        if (loop) return;
        loop = true;
        lastFrame = 0;
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void stopLoop() {
        loop = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    private Notification buildNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel("cat", "Кошечка на экране", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "cat")
                .setSmallIcon(R.drawable.ic_paw)
                .setContentTitle(Prefs.name(prefs) + " гуляет по экрану")
                .setContentText("Позвать или отправить домой")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Позвать", svc(ACT_CALL, 2)).build())
                .addAction(new Notification.Action.Builder(null, "Домой", svc(ACT_STOP, 3)).build())
                .build();
    }

    private PendingIntent svc(String action, int code) {
        Intent i = new Intent(this, CatService.class).setAction(action);
        return PendingIntent.getService(this, code, i, PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        sfx.enabled = p.getBoolean(Prefs.SOUND, true);
        if (!sfx.enabled) sfx.purr(false);
        debugPivots = p.getBoolean(Prefs.DEBUG, false);
        readHabits();
        if (Prefs.SIZE.equals(key)) { applyEnv(); layoutDirty = true; }
        if (Prefs.REV.equals(key)) reloadRig();
    }

    // ------------------------------------------------------------------ cat window

    private WindowManager.LayoutParams baseLp(boolean touchable) {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        if (!touchable) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setCanPlayMoveAnimation(false);
        lp.setFitInsetsTypes(0);
        return lp;
    }

    /**
     * Sizes the cat window around the current sprite with a margin for bounce/scale/shake, and computes
     * where the sprite's pivot (or grab point when hanging) sits inside it. Only called on sprite /
     * mirror / mode changes, never per frame.
     */
    private final PoseChange poseChange = new PoseChange();

    private void relayout() {
        CatBrain b = brain;
        float w = Math.max(1f, b.w), hh = Math.max(1f, b.h);
        int side = b.flip >= 0 ? 1 : -1;
        // anchor straight from the sprite (the brain's per-frame outputs may not be computed yet)
        float pnx = b.sprite == null ? 0.5f : (b.hang ? b.sprite.grabX : b.sprite.pivotX);
        float pny = b.sprite == null ? 0.95f : (b.hang ? b.sprite.grabY : b.sprite.pivotY);
        if (b.hang) {
            float W = w + hh * 1.25f, H = hh * 1.25f + 12 * dp;
            catLp.width = Math.round(W);
            catLp.height = Math.round(H);
            cax = W / 2f;
            cay = 8 * dp + pny * hh;
        } else {
            float m = 0.14f * Math.max(w, hh) + 10 * dp;
            catLp.width = Math.round(w + 2 * m);
            catLp.height = Math.round(hh + 2 * m);
            cax = m + (side > 0 ? pnx : 1f - pnx) * w;
            cay = m + pny * hh;
        }
        if (b.previous != null && b.blend < 1) {
            float oldH = rig.heightPx(b.previous, dp, b.size);
            float oldW = oldH * b.previous.ratio();
            float oldPx = side > 0 ? b.previous.pivotX : 1-b.previous.pivotX;
            float left = Math.max(cax, oldW*oldPx+8*dp);
            float top = Math.max(cay, oldH*b.previous.pivotY+8*dp);
            catLp.width = Math.round(left + Math.max(catLp.width-cax, oldW*(1-oldPx)+8*dp));
            catLp.height = Math.round(top + Math.max(catLp.height-cay, oldH*(1-b.previous.pivotY)+8*dp));
            cax=left;
            cay=top;
        }
        layoutSide = side;
        layoutHang = b.hang;
        layoutDirty = false;
        catLp.x = Math.round(b.baseX - cax);
        catLp.y = Math.round(b.baseY - cay);
    }

    @Override
    public void spriteChanged() { layoutDirty = true; }

    @Override
    public void doFrame(long nanos) {
        if (!loop) return;
        // while the cat travels the window moves every frame; a steady 60 fps cadence looks smoother
        // there than 120 fps with dropped frames. Standing still or held: full refresh rate.
        boolean travelling = !brain.hang && brain.moving;
        if (travelling && lastFrame != 0 && nanos - lastFrame < 14_000_000L) {
            Choreographer.getInstance().postFrameCallback(this);
            return;
        }
        float dt = lastFrame == 0 ? 0.016f : (nanos - lastFrame) / 1e9f;
        lastFrame = nanos;
        boolean changing = brain.blend < 1;
        brain.update(dt);
        if (changing && brain.blend >= 1) layoutDirty = true;
        fx.update(dt, brain);

        int side = brain.flip >= 0 ? 1 : -1;
        boolean changed = false;
        if (layoutDirty || side != layoutSide || brain.hang != layoutHang) { relayout(); changed = true; }
        int nx = Math.round(brain.baseX - cax), ny = Math.round(brain.baseY - cay);
        if (changed || nx != catLp.x || ny != catLp.y) {
            catLp.x = nx;
            catLp.y = ny;
            try { wm.updateViewLayout(catView, catLp); } catch (Exception ignored) { }
        }
        catView.invalidate();

        if (fx.active() || brain.scene.boxVisible() || brain.tracks.visible(brain.time)) {
            if (fxView.getVisibility() != View.VISIBLE) fxView.setVisibility(View.VISIBLE);
            fxIdleSince = 0;
            fxView.invalidate();
        } else if (fxView.getVisibility() == View.VISIBLE) {
            long now = SystemClock.uptimeMillis();
            if (fxIdleSince == 0) { fxIdleSince = now; fxView.invalidate(); }
            else if (now - fxIdleSince > 800) fxView.setVisibility(View.GONE);
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    // ------------------------------------------------------------------ CatBrain.Host

    @Override
    public void sfx(int id) { sfx.play(id); }

    @Override
    public void purr(boolean on) {
        sfx.purr(on);
        if (vib == null || !vib.hasVibrator()) return;
        if (on) {
            long[] t = {0, 30, 28, 30, 28, 30, 28, 30, 60};
            int[] a = {0, 45, 0, 55, 0, 45, 0, 55, 0};
            vib.vibrate(vib.hasAmplitudeControl() ? VibrationEffect.createWaveform(t, a, 1)
                    : VibrationEffect.createWaveform(new long[]{0, 20, 40}, 1));
        } else {
            vib.cancel();
        }
    }

    @Override
    public void haptic(int kind) {
        if (vib == null || !vib.hasVibrator()) return;
        vib.vibrate(VibrationEffect.createPredefined(kind == 0 ? VibrationEffect.EFFECT_TICK : VibrationEffect.EFFECT_HEAVY_CLICK));
    }

    @Override
    public void fx(int type) { fx.spawn(type, brain, dp); }

    // ------------------------------------------------------------------ shake

    @Override
    public void onSensorChanged(SensorEvent e) {
        float x = e.values[0], y = e.values[1], z = e.values[2];
        float g = (float) Math.sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH;
        long now = SystemClock.uptimeMillis();
        if (Math.abs(g) > 14f) {
            if (now - shakeCandidate < 450 && now - lastShake > 3000) {
                lastShake = now;
                brain.shake();
            }
            shakeCandidate = now;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor s, int a) { }

    // ------------------------------------------------------------------ views

    private final class CatView extends View {
        private final int slop;
        private float downX, downY;
        private long downT;
        private boolean grabbed, down;
        private final Runnable longPress = () -> {
            if (down && !grabbed) {
                grabbed = true;
                brain.grab(downX, downY);
            }
        };

        CatView(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override
        protected void onDraw(Canvas c) {
            CatBrain b = brain;
            if (b.sprite == null || b.scene.hidden()) return;
            if (b.scene.behindRim()) c.clipRect(0,0,getWidth(),b.scene.rim(b)-catLp.y);
            float fs = Math.copySign(1f, b.flip) * (b.sprite.facesRight ? 1f : -1f);
            if (b.blend < 1 && b.previous != null && b.previous.bmp != null && b.sprite.bmp != null) {
                c.save();
                c.translate(cax+b.offX,cay+b.offY);
                c.rotate(b.rot);
                c.scale(fs,1);
                poseChange.draw(c,b.previous,b.sprite,b.h,b.blend,b.pnx,b.pny);
                c.restore();
                return;
            }
            rig.draw(c, b.sprite, cax + b.offX, cay + b.offY, b.pnx, b.pny, b.w, b.h,
                    b.rot, fs * b.sx, b.sy, b.tailAngle, debugPivots, dp);
        }

        /** Touches only count on the sprite's box; the rest of the window is just margin. */
        private boolean onSprite(float x, float y) {
            CatBrain b = brain;
            float side = b.flip >= 0 ? 1f : -1f;
            float l = cax - (side > 0 ? b.pnx : 1f - b.pnx) * b.w, t = cay - b.pny * b.h;
            return x >= l - 6 * dp && x <= l + b.w + 6 * dp && y >= t - 6 * dp && y <= t + b.h + 6 * dp;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float rx = e.getRawX(), ry = e.getRawY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (!onSprite(e.getX(), e.getY())) return false;
                    down = true;
                    grabbed = false;
                    downX = rx; downY = ry; downT = e.getEventTime();
                    SpriteRig.State d = rig.state("DRAGGED");
                    long lp = d != null ? (long) d.f("longPressMs", 420) : 420;
                    h.postDelayed(longPress, lp);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!grabbed && Math.hypot(rx - downX, ry - downY) > slop) {
                        h.removeCallbacks(longPress);
                        grabbed = true;
                        brain.grab(downX, downY);
                    }
                    if (grabbed) brain.drag(rx, ry);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(longPress);
                    down = false;
                    if (grabbed) brain.release();
                    else if (e.getActionMasked() == MotionEvent.ACTION_UP && e.getEventTime() - downT < 350) {
                        brain.tap();
                        haptic(0);
                    }
                    grabbed = false;
                    return true;
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ effects (hearts, Zzz, speech)

    private final Fx fx = new Fx();

    /** Small fixed pool of particles; no allocations per frame. */
    private static final class Fx {
        static final int N = 24;
        final int[] type = new int[N];
        final float[] x = new float[N], y = new float[N], vx = new float[N], vy = new float[N], t = new float[N], life = new float[N];
        final String[] text = new String[N];
        int count;

        boolean active() { return count > 0; }

        void spawn(int kind, CatBrain b, float dp) {
            int i = -1;
            for (int k = 0; k < N; k++) if (life[k] <= 0) { i = k; break; }
            if (i < 0) return;
            type[i] = kind;
            x[i] = b.headX() + (float) (Math.random() - 0.5) * 24 * dp;
            y[i] = b.headY();
            t[i] = 0;
            switch (kind) {
                case CatBrain.FX_HEART: vx[i] = (float) (Math.random() - 0.5) * 24 * dp; vy[i] = -55 * dp; life[i] = 1.4f; break;
                case CatBrain.FX_Z: vx[i] = 12 * dp; vy[i] = -22 * dp; life[i] = 2.4f; text[i] = "z"; break;
                case CatBrain.FX_HISS: vx[i] = 0; vy[i] = 0; life[i] = 1.3f; text[i] = "ПШШ!"; break;
                default: vx[i] = 0; vy[i] = 0; life[i] = 1.4f; text[i] = "мяу"; break;
            }
            count++;
        }

        void update(float dt, CatBrain b) {
            for (int i = 0; i < N; i++) {
                if (life[i] <= 0) continue;
                t[i] += dt;
                if (t[i] >= life[i]) { life[i] = 0; count--; continue; }
                if (type[i] == CatBrain.FX_HISS || type[i] == CatBrain.FX_MEOW) {
                    x[i] = b.headX();
                    y[i] = b.headY();
                } else {
                    x[i] += vx[i] * dt;
                    y[i] += vy[i] * dt;
                }
            }
        }
    }

    private final class FxView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path heart = new Path();
        private final RectF rf = new RectF();

        FxView(Context c) {
            super(c);
            tp.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            tp.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas c) {
            brain.tracks.draw(c,p,brain.time);
            brain.scene.drawBox(c,p,brain);
            for (int i = 0; i < Fx.N; i++) {
                if (fx.life[i] <= 0) continue;
                float lt = fx.t[i] / fx.life[i];
                float x = fx.x[i], y = fx.y[i];
                switch (fx.type[i]) {
                    case CatBrain.FX_HEART: {
                        int a = (int) (255 * Math.min(1f, (1 - lt) * 2f));
                        p.setColor((a << 24) | 0xFF5C8A);
                        float s = 11 * dp * (0.6f + 0.4f * Math.min(1f, fx.t[i] * 6));
                        heart.reset();
                        heart.moveTo(x, y + s * 0.35f);
                        heart.cubicTo(x - s * 1.1f, y - s * 0.35f, x - s * 0.45f, y - s * 1.05f, x, y - s * 0.45f);
                        heart.cubicTo(x + s * 0.45f, y - s * 1.05f, x + s * 1.1f, y - s * 0.35f, x, y + s * 0.35f);
                        c.drawPath(heart, p);
                        break;
                    }
                    case CatBrain.FX_Z: {
                        int a = (int) (230 * Math.min(1f, (1 - lt) * 1.8f));
                        tp.setColor((a << 24) | 0x7A8BB0);
                        tp.setTextSize(12 * dp * (0.7f + lt * 0.8f));
                        c.drawText("z", x, y, tp);
                        break;
                    }
                    default: {
                        float pop = Math.min(1f, fx.t[i] * 8f);
                        int a = (int) (255 * Math.min(1f, (1 - lt) * 4f));
                        tp.setTextSize(15 * dp);
                        String s = fx.text[i];
                        float tw = tp.measureText(s);
                        float bw = tw + 22 * dp, bh = 30 * dp;
                        c.save();
                        c.translate(x, y - bh * 0.7f);
                        c.scale(pop, pop);
                        p.setColor((a << 24) | 0xFFFFFF);
                        rf.set(-bw / 2, -bh / 2, bw / 2, bh / 2);
                        c.drawRoundRect(rf, bh / 2, bh / 2, p);
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(1.5f * dp);
                        p.setColor((a << 24) | 0x222222);
                        c.drawRoundRect(rf, bh / 2, bh / 2, p);
                        p.setStyle(Paint.Style.FILL);
                        tp.setColor((a << 24) | 0x222222);
                        c.drawText(s, 0, 5.5f * dp, tp);
                        c.restore();
                    }
                }
            }
        }
    }
}
