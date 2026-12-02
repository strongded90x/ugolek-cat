package app.ugolek;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.Arrays;
import java.util.Random;

/**
 * Procedural 2.5D cat. The skeleton lives in a 3D "cartoon space": x forward, y down (ground y=0),
 * z towards the viewer. The whole cat turns around the vertical axis (yaw), so a turn passes through
 * a front view instead of mirror-flipping; the head has its own yaw and leads the turn. All pose
 * parameters are critically damped springs, legs use a gait cycle + 2-bone IK, the tail is a
 * follow-through chain. Drawing projects orthographically and sorts parts by depth.
 */
final class CatRig {
    // ---- pose parameters
    static final int HX = 0, HY = 1, CX = 2, CY = 3, ARCH = 4, BW = 5, HEADX = 6, HEADY = 7, TILT = 8,
            TA = 9, TC = 10, PUFF = 11, I_SIT = 12, I_LOAF = 13, FF = 14, FH = 15, FLEN = 16, HLEN = 17, EAR = 18,
            FYF = 19, FYH = 20, TZ = 21, TOAST = 22, SPREAD = 23, LEGUP = 24, NP = 25;

    private static float[] P(float fyf, float fyh, float tz, float toast, float spread, float legup, float... b) {
        float[] r = Arrays.copyOf(b, NP);
        r[FYF] = fyf; r[FYH] = fyh; r[TZ] = tz; r[TOAST] = toast; r[SPREAD] = spread; r[LEGUP] = legup;
        return r;
    }

    //                     fyf  fyh  tz   toast spr legup   HX   HY   CX   CY  ARCH BW  HDX  HDY  TILT  TA    TC  PUFF SIT LOAF FF   FH  FLEN HLEN EAR
    static final float[] STAND    = P(-5, -5, 0, 0, 0, 0, -24, -37, 21, -39, 3, 33, 40, -62, 0, -135, 6, 1, 0, 0, 2, -1, 36, 35, 0);
    static final float[] WALK     = P(-5, -5, 0, 0, 0, 0, -24, -36, 21, -38, 3, 33, 42, -59, 0, -150, 5, 1, 0, 0, 1, -1, 37, 36, 0);
    static final float[] RUN      = P(-5, -5, 0, 0, 0, 0, -25, -37, 24, -35, 0, 31, 47, -51, 5, -150, 2, 1, 0, 0, 1, -1, 36, 37, 0.3f);
    static final float[] CURIOUS  = P(-5, -5, 0, 0, 0, 0, -23, -39, 20, -38, 9, 32, 41, -61, -6, -92, 1, 1, 0, 0, 2, -1, 36, 37, 0);
    static final float[] SIT      = P(-5, -5, 1.6f, 0, 0, 0, -14, -17, 9, -47, 0, 33, 14, -71, 0, 170, -9, 1, 1, 0, 3, 16, 42, 31, 0);
    static final float[] LOAF     = P(-5, -5, 1.8f, 1, 0, 0, -22, -18, 17, -18, 3, 36, 36, -32, 0, 175, -10, 1, 0, 1, 0, 0, 30, 31, 0);
    static final float[] SLEEP    = P(-5, -5, 2f, 1, 0, 0, -22, -17, 17, -17, 3, 37, 33, -23, 12, 175, -11, 1, 0, 1, 0, 0, 30, 31, 0.2f);
    static final float[] BALL     = P(-5, -5, 2.4f, 0, 0, 0, -13, -16, 10, -16, 9, 41, 17, -13, 32, 160, -15, 1, 0, 1, 0, 0, 30, 31, 0.1f);
    static final float[] STRETCH  = P(-5, -5, 0, 0, 0, 0, -24, -47, 20, -17, -5, 31, 42, -24, -8, -110, 4, 1, 0, 0, 22, -6, 30, 41, 0.2f);
    static final float[] STARTLE  = P(-5, -5, 0, 0, 0, 0, -21, -45, 17, -47, 20, 29, 36, -64, 0, -95, 0.5f, 1.9f, 0, 0, 4, -4, 41, 41, 0.7f);
    static final float[] GROOM    = P(-5, -5, 1.6f, 0, 0, 0, -14, -17, 9, -47, 0, 33, 17, -69, 18, 170, -9, 1, 1, 0, 3, 16, 42, 31, 0);
    static final float[] GROOMLEG = P(-5, -5, 1.6f, 0, 0, 1, -12, -16, 6, -42, -4, 33, 11, -43, 40, 170, -9, 1, 1, 0, 3, 16, 38, 34, 0);
    static final float[] EAT      = P(-5, -5, 0, 0, 0, 0, -24, -39, 18, -32, 2, 33, 40, -22, 10, -140, 6, 1, 0, 0, 3, -1, 34, 38, 0);
    static final float[] CROUCH   = P(-5, -5, 0, 0, 0, 0, -24, -26, 20, -27, 1, 32, 42, -38, 0, 175, -2, 1, 0, 0, 0, -2, 28, 29, 0);
    static final float[] HELD     = P(-5, -5, 0, 0, 0, 0, -22, -30, 19, -34, -4, 31, 34, -54, -10, 90, 3, 1, 0, 0, 0, 0, 32, 33, 0.6f);
    static final float[] LIE      = P(-5, -5, 0.6f, 0, 0, 0, -26, -13, 18, -13, 2, 29, 38, -16, -6, 176, -2, 1, 0, 0, 24, -22, 25, 24, 0);
    static final float[] ROLL     = P(-40, -38, 0, 0, 0, 0, -22, -14, 18, -15, 7, 32, 35, -17, 165, 175, 4, 1, 0, 0, 4, 2, 28, 28, 0);
    static final float[] STANDUP  = P(-124, -5, 1.4f, 0, 10, 0, -4, -30, 4, -68, 0, 30, -4, -92, -12, 150, -9, 1, 0, 0, 26, 0, 46, 29, 0);
    static final float[] MELT     = P(-5, -5, 0, 0, 13, 0, -18, -11, 14, -11, 0, 27, 30, -15, 0, 178, 0, 1, 0, 0, 16, -18, 28, 28, 0);

    private static final float[] OMEGA = new float[NP];

    static {
        Arrays.fill(OMEGA, 9f);
        OMEGA[TA] = 6f;
        OMEGA[TC] = 6f;
        OMEGA[TZ] = 5f;
        OMEGA[PUFF] = 4f;
        OMEGA[EAR] = 11f;
        OMEGA[I_SIT] = 7f;
        OMEGA[I_LOAF] = 7f;
        OMEGA[TOAST] = 6f;
    }

    static final class Spr {
        float v, vel, t, w, z;

        Spr(float v, float w, float z) { this.v = v; this.t = v; this.w = w; this.z = z; }

        void step(float h) {
            float a = w * w * (t - v) - 2f * z * w * vel;
            vel += a * h;
            v += vel * h;
        }
    }

    // ---- coat
    //                                   black        ginger       grey         white        tuxedo
    static final int[] COAT_FILL    = {0xFF141414, 0xFFE8954C, 0xFF8A9099, 0xFFF5F2EC, 0xFF141414};
    static final int[] COAT_FAR     = {0xFF1D1D1D, 0xFFD5823F, 0xFF7B818A, 0xFFE5E0D7, 0xFF1D1D1D};
    static final int[] COAT_INNER   = {0xFF404040, 0xFFA4612A, 0xFF5E646C, 0xFFB5AEA2, 0xFF404040};
    static final int[] COAT_HALO    = {0xFFF4F4F4, 0xFFFFF6EC, 0xFFF4F4F4, 0xFF6A645E, 0xFFF4F4F4};
    static final int[] COAT_EAR     = {0xFFE89AAD, 0xFFF4A6A0, 0xFFE9A2B2, 0xFFF2A5B5, 0xFFE89AAD};
    static final int[] COAT_NOSE    = {0xFFE58FA5, 0xFFD9707A, 0xFFDB8899, 0xFFF0A0B2, 0xFFE58FA5};
    static final int[] COAT_IRIS    = {0xFF7BC23C, 0xFF3FA3CF, 0xFFE8B830, 0xFF4FA6E8, 0xFFE8B830};
    static final int[] COAT_IRIS2   = {0xFFD6F28E, 0xFFA6E0F4, 0xFFFFEA92, 0xFFB4DEFF, 0xFFFFEA92};
    static final int[] COAT_MOUTH   = {0xFFB86E80, 0xFF8A4A2A, 0xFF4A4E55, 0xFFB08A90, 0xFFB86E80};
    static final int[] COAT_WHISKER = {0xCCDADADA, 0xCCFFF4E6, 0xCCF2F2F2, 0xCC9A948C, 0xCCDADADA};
    static final int[] COAT_LASH    = {0xFF5A5A5A, 0xFF5A3418, 0xFF3A3E44, 0xFF6A625A, 0xFF5A5A5A};
    static final int[] COAT_BROW    = {0xFF4E4E4E, 0xFFB8692C, 0xFF60666E, 0xFFC2BAAE, 0xFF4E4E4E};
    int coat = 0;

    // ---- state
    final float[] pv = new float[NP], pvel = new float[NP], pt = new float[NP];
    final Spr yaw = new Spr(0, 8.5f, 0.68f), headYaw = new Spr(54, 13f, 0.75f);
    final Spr walkAmt = new Spr(0, 7, 1), runAmt = new Spr(0, 5, 1);
    final Spr eyeOpen = new Spr(1, 32, 1), happy = new Spr(0, 9, 1), mouth = new Spr(0, 28, 1);
    final Spr reach = new Spr(0, 16, 1), lookX = new Spr(0, 8, 1), lookY = new Spr(0, 8, 1);
    final Spr heldAmt = new Spr(0, 9, 1), squash = new Spr(0, 13, 0.32f), sleepy = new Spr(0, 4, 1);
    final Spr lid = new Spr(0.12f, 10, 1), lidTilt = new Spr(0, 8, 1), pupil = new Spr(0.6f, 7, 1);

    // inputs (set by the driver each frame)
    float speedU;          // ground speed in u/s
    float velLocalX;       // forward velocity in u/s (for tail drag)
    float headCam = 0.6f;  // 0 = head follows the body, 1 = head turns fully to the viewer
    boolean eyesClosed;
    float reachTx, reachTy;
    int tailMood;          // 0 calm, 1 happy, 2 annoyed, 3 hunting, 4 question mark
    float heldRotDeg;      // world rotation while held
    float hop;             // jump height in u (negative = sink)
    StepListener stepListener;

    interface StepListener { void onStep(float px, float py, boolean front, boolean far); }

    // gait / timers
    private float phase, time, blinkT = 2f, blinking, earTwitchT = 3f, earTwitch, turnHopT = -1f, turnHop;
    private final float[] prevP = new float[4];
    private final Random rnd = new Random();

    // computed geometry (sagittal plane)
    final float[] jx = new float[4], jy = new float[4], kx = new float[4], ky = new float[4], fx = new float[4], fy = new float[4];
    final float[] mx = new float[4], my = new float[4];
    static final int TN = 11;
    static final float TL = 5.3f;
    final float[] tx = new float[TN + 1], ty = new float[TN + 1];
    float bHx, bHy, bCx, bCy, bArch, bW, hdX, hdY, hdTilt;
    /** Projected head centre (for effects). */
    float hX2, hY2;
    private float c = 1, s = 0, ch, sh, wad;
    private boolean tailInit;

    // drawing helpers
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rf = new RectF();
    private final Matrix mtx = new Matrix();
    private static final float OL = 1.5f;
    private final float[][] lp = new float[4][8];
    private final float[] legZ = new float[4];
    private final float[] tpx = new float[TN + 1];
    private final int[] order = new int[6];
    private final float[] orderZ = new float[6];

    CatRig() {
        System.arraycopy(STAND, 0, pv, 0, NP);
        System.arraycopy(STAND, 0, pt, 0, NP);
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        update(0.016f);
    }

    void setPose(float[] p) { System.arraycopy(p, 0, pt, 0, NP); }

    void setPoseBlend(float[] a, float[] b, float t) {
        for (int i = 0; i < NP; i++) pt[i] = a[i] + (b[i] - a[i]) * t;
    }

    void snapPose(float[] p) {
        System.arraycopy(p, 0, pv, 0, NP);
        System.arraycopy(p, 0, pt, 0, NP);
        Arrays.fill(pvel, 0);
        tailInit = false;
    }

    void kickSquash(float v) { squash.vel += v; }

    // ------------------------------------------------------------------ yaw

    static float wrap180(float a) {
        a %= 360f;
        if (a > 180f) a -= 360f;
        if (a < -180f) a += 360f;
        return a;
    }

    private static float mod360(float a) {
        a %= 360f;
        return a < 0 ? a + 360f : a;
    }

    /** Turn towards an absolute yaw (0 = right, 90 = towards viewer, 180 = left, 270 = away). */
    void setYawTarget(float deg) {
        float d = wrap180(deg - yaw.v);
        if (Math.abs(d) > 150f) {
            // a cartoon turn goes through the front view, not through the back
            float a = d > 0 ? d : d + 360f;
            float toFront = mod360(90f - yaw.v);
            d = toFront <= a ? a : a - 360f;
        }
        float nt = yaw.v + d;
        if (Math.abs(nt - yaw.t) > 100f) {
            kickSquash(2.4f);
            turnHopT = 0f;
        }
        yaw.t = nt;
    }

    void faceSide(float side) { setYawTarget(side > 0 ? 0f : 180f); }

    float facingSign() { return Math.cos(Math.toRadians(yaw.v)) >= 0 ? 1f : -1f; }

    float cosYaw() { return (float) Math.cos(Math.toRadians(yaw.v)); }

    float yawTargetDeg() { return yaw.t; }

    float pX(float x, float z) { return x * c - z * s; }

    private float pZ(float x, float z) { return x * s + z * c; }

    // ------------------------------------------------------------------ update

    void update(float dt) {
        if (dt <= 0) return;
        time += dt;

        blinkT -= dt;
        if (blinkT < 0) { blinking = 0.13f; blinkT = 1.8f + rnd.nextFloat() * 4.5f; }
        if (blinking > 0) blinking -= dt;
        float sleepyOpen = 1f - 0.55f * sleepy.v;
        eyeOpen.t = eyesClosed ? 0f : (blinking > 0 ? 0.04f : sleepyOpen);
        earTwitchT -= dt;
        if (earTwitchT < 0) { earTwitch = 1f; earTwitchT = 2.5f + rnd.nextFloat() * 6f; }
        earTwitch = Math.max(0f, earTwitch - dt * 6f);

        // head leads the body: its target is derived from the body's *target*
        float off = Math.max(-120f, Math.min(120f, wrap180(90f - yaw.t))) * headCam;
        headYaw.t = yaw.t + off;
        if (Math.abs(yaw.v) > 720f) {
            float shf = 360f * Math.round(yaw.v / 360f);
            yaw.v -= shf; yaw.t -= shf; headYaw.v -= shf; headYaw.t -= shf;
        }
        if (turnHopT >= 0) {
            turnHopT += dt;
            float t = turnHopT / 0.26f;
            if (t >= 1f) { turnHopT = -1f; turnHop = 0f; } else turnHop = 4f * 5f * t * (1 - t);
        }

        // expression: upper eyelids and pupil size
        boolean scared = pv[EAR] > 0.9f && pv[PUFF] > 1.3f;
        lid.t = Math.max(0f, Math.min(0.75f, 0.13f + 0.5f * sleepy.v + (tailMood == 2 ? 0.2f : 0f)
                - (tailMood == 3 ? 0.13f : 0f) - (scared ? 0.13f : 0f) - (tailMood == 4 ? 0.08f : 0f)));
        lidTilt.t = tailMood == 2 ? 1f : 0f;
        pupil.t = tailMood == 3 ? 0.82f : scared ? 0.95f : eyesClosed ? 0.5f : 0.6f;

        int n = Math.max(1, (int) Math.ceil(dt / 0.006f));
        float h = dt / n;
        for (int st = 0; st < n; st++) {
            for (int i = 0; i < NP; i++) {
                float w = OMEGA[i];
                float a = w * w * (pt[i] - pv[i]) - 2f * w * pvel[i];
                pvel[i] += a * h;
                pv[i] += pvel[i] * h;
            }
            yaw.step(h); headYaw.step(h); walkAmt.step(h); runAmt.step(h); eyeOpen.step(h); happy.step(h);
            mouth.step(h); reach.step(h); lookX.step(h); lookY.step(h); heldAmt.step(h); squash.step(h);
            sleepy.step(h); lid.step(h); lidTilt.step(h); pupil.step(h);
        }
        double yr = Math.toRadians(yaw.v), hr = Math.toRadians(headYaw.v);
        c = (float) Math.cos(yr);
        s = (float) Math.sin(yr);
        ch = (float) Math.cos(hr);
        sh = (float) Math.sin(hr);

        float wa = clamp01(walkAmt.v), ra = clamp01(runAmt.v);
        float stride = 48f + 30f * ra;
        phase += speedU * dt / stride;
        phase -= (float) Math.floor(phase);

        float tau = (float) (Math.PI * 2);
        float bobW = (float) Math.sin(phase * 2 * tau) * 1.1f;
        float bobR = (float) Math.sin(phase * tau) * 3f;
        float bob = wa * ((1 - ra) * bobW + ra * bobR);
        wad = (float) Math.sin(phase * tau) * 2.6f * Math.abs(s) * wa;

        float breathRate = eyesClosed ? 1.3f : 2.2f;
        float breath = (float) Math.sin(time * breathRate) * (eyesClosed ? 1.0f : 0.6f);

        bHx = pv[HX];
        bHy = pv[HY] + bob;
        bCx = pv[CX];
        bCy = pv[CY] + bob * (1 - ra) - ra * wa * bobR * 0.6f - breath * 0.3f;
        bArch = pv[ARCH] + wa * ra * 7f * (float) Math.sin(phase * tau + Math.PI / 2);
        bW = pv[BW] + breath;
        hdX = pv[HEADX];
        hdY = pv[HEADY] + bob * 0.6f - breath * 0.4f;
        hdTilt = pv[TILT];
        hX2 = pX(hdX, 0) + wad;
        hY2 = hdY;

        // ---- legs: 0 hindFar, 1 frontFar, 2 hindNear, 3 frontNear
        float stf = 0.62f + (0.45f - 0.62f) * ra;
        float lift = 7f + 6f * ra;
        float[] off4 = {0.5f, 0.75f, 0f, 0.25f};
        float rotRad = (float) Math.toRadians(heldRotDeg);
        float fs = facingSign();
        float ldx = fs * (float) Math.sin(rotRad), ldy = (float) Math.cos(rotRad);
        float hAmt = clamp01(heldAmt.v);
        for (int i = 0; i < 4; i++) {
            boolean front = (i & 1) == 1;
            float zl = 6.5f + pv[SPREAD] * (front ? 1f : 0.3f);
            boolean far = i < 2;
            float farX = far ? 4f * Math.abs(c) : 0f, farY = far ? -1.5f * Math.abs(c) : 0f;
            float jX = (front ? bCx : bHx) + farX;
            float jY = (front ? bCy : bHy) + farY;
            float len = front ? pv[FLEN] : pv[HLEN];
            float sx = jX + (front ? pv[FF] : pv[FH]);
            float sy = front ? pv[FYF] : pv[FYH];
            float p = phase + off4[i];
            p -= (float) Math.floor(p);
            float dx, ly;
            if (p < stf) {
                float t = p / stf;
                dx = stride * stf * (0.5f - t);
                ly = 0f;
            } else {
                float t = (p - stf) / (1f - stf);
                float sm = t * t * (3 - 2 * t);
                dx = stride * stf * (-0.5f + sm);
                ly = (float) Math.sin(Math.PI * t) * lift;
            }
            float gx = jX + (front ? 1f : -1f) + dx, gy = -5f - ly;
            float tX = sx + (gx - sx) * wa, tY = sy + (gy - sy) * wa;
            if (i == 3) {
                float r = clamp01(reach.v);
                tX += (reachTx - tX) * r;
                tY += (reachTy - tY) * r;
            }
            if (i == 2) {
                float lu = clamp01(pv[LEGUP]);
                tX += (jX + 4f - tX) * lu;
                tY += (jY - 52f - tY) * lu;
            }
            if (hAmt > 0.001f) {
                float hx = jX + ldx * len * 0.93f, hy = jY + ldy * len * 0.93f;
                tX += (hx - tX) * hAmt;
                tY += (hy - tY) * hAmt;
            }
            if (wa > 0.5f && stepListener != null && prevP[i] > p && hAmt < 0.1f) {
                stepListener.onStep(pX(tX, far ? -zl : zl), -2f, front, far);
            }
            prevP[i] = p;
            legIK(i, jX, jY, tX, tY, len, front);
        }

        updateTail(dt, ldx, ldy, hAmt);
    }

    /**
     * Cat leg: thigh/upper arm + shin/forearm solved by 2-bone IK to the hock (hind) or wrist (front),
     * then a short metatarsal/metacarpal segment down to the paw.
     */
    private void legIK(int i, float jX, float jY, float tX, float tY, float len, boolean front) {
        float dx = tX - jX, dy = tY - jY;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 1e-3f) { dx = 0; dy = 1; d = 1e-3f; }
        float ux = dx / d, uy = dy / d;
        float bx = -uy, by = ux;                    // "backwards" relative to a downward leg
        float dist = front ? 5.5f : 9f, back = front ? 0.6f : 3.6f;
        float mX = tX - ux * dist + bx * back, mY = tY - uy * dist + by * back;
        ik(i, jX, jY, mX, mY, Math.max(4f, len - dist), front);
        float ox = fx[i] - mX, oy = fy[i] - mY;     // IK may clamp: carry the paw along
        mx[i] = fx[i]; my[i] = fy[i];
        fx[i] = tX + ox; fy[i] = tY + oy;
    }

    private void ik(int i, float jX, float jY, float tX, float tY, float len, boolean front) {
        float dx = tX - jX, dy = tY - jY;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 1e-3f) { dx = 0; dy = 1; d = 1e-3f; }
        float ux = dx / d, uy = dy / d;
        float dc = Math.max(len * 0.2f, Math.min(len * 0.999f, d));
        float ex = jX + ux * dc, ey = jY + uy * dc;
        float half = len * 0.5f;
        float hh = (float) Math.sqrt(Math.max(0f, half * half - (dc * 0.5f) * (dc * 0.5f)));
        float px = -uy, py = ux;
        float sgn = front ? 1f : -1f;
        jx[i] = jX; jy[i] = jY;
        kx[i] = (jX + ex) * 0.5f + px * hh * sgn;
        ky[i] = (jY + ey) * 0.5f + py * hh * sgn;
        fx[i] = ex; fy[i] = ey;
    }

    private void updateTail(float dt, float ldx, float ldy, float hAmt) {
        float dxB = bCx - bHx, dyB = bCy - bHy;
        float dl = (float) Math.sqrt(dxB * dxB + dyB * dyB);
        if (dl < 1e-3f) dl = 1e-3f;
        float bx = bHx - dxB / dl * bW * 0.40f, by = bHy - dyB / dl * bW * 0.40f - 3f;

        float amp, spd, tipW;
        switch (tailMood) {
            case 1: amp = 11f; spd = 2.6f; tipW = 0.5f; break;
            case 2: amp = 15f; spd = 7.5f; tipW = 1f; break;
            case 3: amp = 13f; spd = 10f; tipW = 1f; break;
            case 4: amp = 5f; spd = 2.2f; tipW = 1f; break;
            default: amp = 6f; spd = 1.6f; tipW = 0.4f;
        }
        float downAng = (float) Math.toDegrees(Math.atan2(ldy, ldx));
        float follow = 1f - (float) Math.exp(-dt * 16f);
        if (!tailInit) follow = 1f;
        tx[0] = bx;
        ty[0] = by;
        for (int i = 1; i <= TN; i++) {
            float fi = i / (float) TN;
            float sway = amp * (float) Math.sin(time * spd - i * 0.5f) * ((1 - tipW) * 0.5f + tipW * fi + 0.15f);
            float ang = pv[TA] + pv[TC] * i + sway;
            if (tailMood == 4 && i > TN - 4) ang += 30f * (i - (TN - 4));
            if (hAmt > 0.001f) ang = ang + (downAng + 4f * i - ang) * hAmt;
            float a = (float) Math.toRadians(ang);
            float gx = tx[i - 1] + TL * (float) Math.cos(a) - velLocalX * 0.0022f * i;
            float gy = ty[i - 1] + TL * (float) Math.sin(a);
            tx[i] += (gx - tx[i]) * follow;
            ty[i] += (gy - ty[i]) * follow;
            float ex = tx[i] - tx[i - 1], ey = ty[i] - ty[i - 1];
            float el = (float) Math.sqrt(ex * ex + ey * ey);
            if (el > 1e-4f) {
                tx[i] = tx[i - 1] + ex / el * TL;
                ty[i] = ty[i - 1] + ey / el * TL;
            }
            if (hAmt < 0.5f && ty[i] > -3f) ty[i] = -3f;
        }
        tailInit = true;
    }

    // ------------------------------------------------------------------ transform

    /** Matrix mapping projected cat space to canvas space. */
    void buildMatrix(Matrix m, float pvx, float pvy, float k, float rotDeg, float plx, float ply) {
        float sq = squash.v;
        m.reset();
        m.preTranslate(pvx, pvy);
        m.preRotate(rotDeg);
        m.preScale(k * (1 + sq * 0.12f), k * (1 - sq * 0.12f));
        m.preTranslate(-plx, -ply - hop - turnHop);
    }

    /** Mouth position in projected space (where carried things go). */
    void mouthLocal(float[] out) {
        float mx = 0.9f * 19f * ch, my = 9.5f;
        float a = (float) Math.toRadians(hdTilt);
        out[0] = hX2 + mx * (float) Math.cos(a) - my * (float) Math.sin(a);
        out[1] = hY2 + mx * (float) Math.sin(a) + my * (float) Math.cos(a);
    }

    /** Scruff (neck top) in projected space. */
    void scruffLocal(float[] out) {
        out[0] = pX((bCx + hdX) * 0.5f + 2f, 0) + wad;
        out[1] = Math.min(bCy, hdY) - 6f;
    }

    // ------------------------------------------------------------------ drawing
    //
    // The cat is a sculpture of 3D ellipsoids (torso slices, teardrop thighs, slim shins, skull,
    // cheeks, muzzle, chin...). Each ellipsoid is projected exactly for the current yaw, so the
    // silhouette is organic from every side. Passes: soft halo around everything, then each part
    // in depth order with a thin inner line (separating overlapping limbs) and its fill.

    // torso slices along the spine, t: 0 = rump .. 1 = chest
    private static final float[] PT = {0f, 0.12f, 0.3f, 0.5f, 0.68f, 0.85f, 1f};
    private static final float[] PH = {10.0f, 10.8f, 9.0f, 7.4f, 9.2f, 12.6f, 11.4f};  // half height
    private static final float[] PO = {0.6f, 0.6f, 2.0f, 3.2f, 1.8f, -1.4f, -0.4f};     // centre shift towards the back
    private static final float[] PW = {9.4f, 10.0f, 8.4f, 7.4f, 8.6f, 10.4f, 9.8f};      // half width
    private static final int TS = 18;
    private static final float HALO = 1.7f, INNER = 0.85f;
    private final float[] tailR = new float[TN + 1];
    private final float[] tmp3 = new float[3];
    private final Random spikeRnd = new Random();

    private static float profile(float[] v, float t) {
        for (int i = 1; i < PT.length; i++) {
            if (t <= PT[i]) {
                float u = (t - PT[i - 1]) / (PT[i] - PT[i - 1]);
                u = u * u * (3 - 2 * u);
                return v[i - 1] + (v[i] - v[i - 1]) * u;
            }
        }
        return v[v.length - 1];
    }

    private static final android.graphics.PorterDuffXfermode UNDER =
            new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OVER);
    private static final android.graphics.PorterDuffXfermode ATOP =
            new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP);
    private int pass;          // 0 halo, 1 inner line, 2 fill
    private float grow;        // how much every silhouette is inflated in this pass

    void draw(Canvas cv, float pvx, float pvy, float k, float rotDeg, float plx, float ply) {
        draw(cv, pvx, pvy, k, rotDeg, plx, ply, false, false);
    }

    void draw(Canvas cv, float pvx, float pvy, float k, float rotDeg, float plx, float ply,
              boolean clipFloor, boolean skipToast) {
        buildMatrix(mtx, pvx, pvy, k, rotDeg, plx, ply);
        cv.save();
        cv.concat(mtx);
        if (clipFloor) cv.clipRect(-600f, -900f, 600f, 0f);
        float loaf = clamp01(pv[I_LOAF]);
        boolean legsBehind = loaf > 0.5f;
        float zf = 5.5f + pv[SPREAD], zh = 6.6f + pv[SPREAD] * 0.3f;

        for (int i = 0; i < 4; i++) {
            float zl = (i & 1) == 1 ? zf : zh;
            float z = i < 2 ? -zl : zl;
            if (i == 2) z += 11f * clamp01(pv[LEGUP]);
            legZv[i] = z;
            legZ[i] = pZ(Math.max(jx[i], fx[i]), z) - (legsBehind ? 300f : 0f);
        }
        float tz = 0;
        float as = Math.abs(s);
        for (int i = 0; i <= TN; i++) {
            float zi = (pv[TZ] + 1.5f * as) * i;
            tpx[i] = pX(tx[i], zi) + wad * (1f - i / (float) TN);
            tz += pZ(tx[i], zi);
            tailR[i] = (3.1f - 0.7f * i / TN);
        }
        tz = tz / (TN + 1) - 6f;

        for (int i = 0; i < 4; i++) { order[i] = i; orderZ[i] = legZ[i]; }
        order[4] = 4; orderZ[4] = tz;
        order[5] = 5;
        orderZ[5] = Math.max(pZ(bCx + 12f, 0), pZ(bHx - 12f, 0)) * as * (1f - 0.8f * smooth(pv[I_SIT]));
        for (int i = 1; i < 6; i++) {
            int o = order[i];
            float z = orderZ[i];
            int j = i - 1;
            while (j >= 0 && orderZ[j] > z) { order[j + 1] = order[j]; orderZ[j + 1] = orderZ[j]; j--; }
            order[j + 1] = o;
            orderZ[j + 1] = z;
        }

        int body = COAT_FILL[coat], farC = COAT_FAR[coat], inner = COAT_INNER[coat];
        // one offscreen layer: silhouette, then every part back-to-front with SRC_ATOP (separating lines
        // only where parts overlap), finally a halo slid underneath with DST_OVER (outside the silhouette)
        int lay = cv.saveLayer(-118f, -152f, 118f, 30f, null);
        pass = 2; grow = 0f;
        for (int g = 0; g < 6; g++) drawGroup(cv, g, body, body);
        if (!skipToast) toastPaws(cv, body);
        fill.setXfermode(ATOP);
        stroke.setXfermode(ATOP);
        for (int oi = 0; oi < 6; oi++) {
            int g = order[oi];
            int col = (g < 4 && legZ[g] < -1f) ? farC : body;
            if (g != 5) { pass = 1; grow = INNER; drawGroup(cv, g, inner, inner); }
            pass = 2; grow = 0f;
            drawGroup(cv, g, col, coat == 4 ? 0xFFF7F5F0 : col);
            if (g == 5) { drawBib(cv); }
        }
        if (!skipToast) {
            pass = 1; grow = INNER; toastPaws(cv, inner);
            pass = 2; grow = 0f; toastPaws(cv, coat == 4 ? 0xFFF7F5F0 : body);
        }
        fill.setXfermode(UNDER);
        stroke.setXfermode(UNDER);
        pass = 0; grow = HALO;
        int halo = COAT_HALO[coat];
        for (int g = 0; g < 6; g++) drawGroup(cv, g, halo, halo);
        if (!skipToast) toastPaws(cv, halo);
        fill.setXfermode(null);
        stroke.setXfermode(null);
        cv.restoreToCount(lay);
        drawEarInsides(cv);
        drawFace(cv);
        cv.restore();
    }

    private final float[] legZv = new float[4];

    private void drawGroup(Canvas cv, int g, int color, int pawColor) {
        if (g < 4) drawLeg(cv, g, color, pawColor);
        else if (g == 4) drawTail(cv, color);
        else drawBody(cv, color);
    }

    /** Toast paws drawn on their own (used to put paws over the rim of a box). */
    void drawToast(Canvas cv, float pvx, float pvy, float k, float rotDeg, float plx, float ply) {
        buildMatrix(mtx, pvx, pvy, k, rotDeg, plx, ply);
        cv.save();
        cv.concat(mtx);
        pass = 0; grow = HALO; toastPaws(cv, COAT_HALO[coat]);
        pass = 1; grow = INNER; toastPaws(cv, COAT_INNER[coat]);
        pass = 2; grow = 0f; toastPaws(cv, coat == 4 ? 0xFFF7F5F0 : COAT_FILL[coat]);
        cv.restore();
    }

    private void toastPaws(Canvas cv, int color) {
        float toast = clamp01(pv[TOAST]);
        if (toast < 0.05f) return;
        float sm = smooth(toast);
        fill.setColor(color);
        for (int side = -1; side <= 1; side += 2) {
            float z = side * 5.5f;
            if (pZ(bCx + 15f, z) < -6f) continue;
            blob(cv, bCx + 15f, -3.2f, z, 4.2f * sm, 0, 0, 0, 2.8f * sm, 0, 0, 0, 3.2f * sm, c, s, wad);
        }
    }

    // ------------------------------------------------------------------ parts

    private void drawLeg(Canvas cv, int i, int color, int pawColor) {
        boolean front = (i & 1) == 1;
        float z = legZv[i];
        float sc = i < 2 ? 0.95f : 1f;
        float w = wad;
        fill.setColor(color);
        // separating lines only along the lower limb: shoulder and thigh grow out of the body
        boolean upperLine = pass != 1 || (!front && pv[I_SIT] > 0.5f);
        if (front) {
            // upper arm (blends into the chest), slim forearm, wrist, dainty paw
            if (upperLine) bone(cv, jx[i], jy[i], kx[i], ky[i], z, 5.4f * sc, 4.6f * sc, 1.12f, -0.05f, w);
            if (pass != 1) sphere(cv, kx[i], ky[i], z, 2.5f * sc, w * 0.6f);
            if (pass != 1) bone(cv, kx[i], ky[i], mx[i], my[i], z, 2.9f * sc, 2.6f * sc, 1.1f, -0.08f, w * 0.4f);
            else bone(cv, kx[i], ky[i], mx[i], my[i], z, 2.9f * sc, 2.6f * sc, 0.9f, 0.08f, w * 0.4f);
            bone(cv, mx[i], my[i], fx[i], fy[i], z, 2.2f * sc, 2.2f * sc, 1.15f, 0f, w * 0.2f);
        } else {
            // teardrop thigh, slim shin, hock, long metatarsus, paw
            float tdx = kx[i] - jx[i], tdy = ky[i] - jy[i];
            if (upperLine) bone(cv, jx[i] - tdx * 0.12f, jy[i] - tdy * 0.12f, kx[i], ky[i], z, 7.8f * sc, 7.4f * sc, 1.1f, -0.12f, w);
            sphere(cv, kx[i], ky[i], z, 2.7f * sc, w * 0.6f);
            bone(cv, kx[i], ky[i], mx[i], my[i], z, 2.8f * sc, 2.5f * sc, 1.1f, 0f, w * 0.4f);
            sphere(cv, mx[i], my[i], z, 2.2f * sc, w * 0.25f);
            bone(cv, mx[i], my[i], fx[i], fy[i], z, 2.0f * sc, 2.0f * sc, 1.12f, 0f, w * 0.15f);
        }
        fill.setColor(pawColor);
        boolean up = fy[i] < jy[i] - 8f;
        float pl = up ? 3.0f : 3.9f;
        blob(cv, fx[i] + (up ? 0f : 1.3f), fy[i] + 0.4f, z, pl * sc, 0, 0, 0, 2.5f * sc, 0, 0, 0, 2.9f * sc, c, s, 0f);
        if (pass == 2 && up) beans(cv, pX(fx[i], z), fy[i] + 0.4f);
    }

    /** Pink toe beans, visible when a paw is turned up (lying on the back, playing). */
    private void beans(Canvas cv, float x, float y) {
        fill.setColor(COAT_EAR[coat]);
        rf.set(x - 1.5f, y - 0.3f, x + 1.5f, y + 1.6f);
        cv.drawOval(rf, fill);
        cv.drawCircle(x - 1.7f, y - 1.3f, 0.6f, fill);
        cv.drawCircle(x, y - 1.9f, 0.6f, fill);
        cv.drawCircle(x + 1.7f, y - 1.3f, 0.6f, fill);
    }

    private void drawTail(Canvas cv, int color) {
        float puff = pv[PUFF];
        for (int i = 0; i <= TN; i++) q4tmp(i, puff);
        fill.setColor(color);
        float add = grow;
        for (int i = 0; i <= TN; i++) cv.drawCircle(tpx[i], ty[i], tailR2[i] + add, fill);
        for (int i = 0; i < TN; i++) hull(cv, tpx[i], ty[i], tailR2[i] + add, tpx[i + 1], ty[i + 1], tailR2[i + 1] + add);
        if (puff > 1.15f) {
            float amp = (puff - 1f) * 8f;
            spikeRnd.setSeed(7);
            for (int i = 2; i < TN; i++) {
                float dx = tpx[i + 1] - tpx[i - 1], dy = ty[i + 1] - ty[i - 1];
                float l = (float) Math.sqrt(dx * dx + dy * dy);
                if (l < 1e-3f) continue;
                float nx = -dy / l, ny = dx / l;
                for (int sd = -1; sd <= 1; sd += 2) {
                    float len = tailR2[i] + amp * (0.6f + 0.6f * spikeRnd.nextFloat());
                    spike(cv, tpx[i], ty[i], nx * sd, ny * sd, dx / l, dy / l, len, 2.2f);
                }
            }
        }
    }

    private final float[] tailR2 = new float[TN + 1];

    private void q4tmp(int i, float puff) { tailR2[i] = tailR[i] * (1f + (puff - 1f) * 0.9f); }

    private void drawBody(Canvas cv, int color) {
        fill.setColor(color);
        float sc = bW / 33f;
        sc = sc * sc;
        // spine: quadratic from hip to chest, bent by the arch
        float dx = bCx - bHx, dy = bCy - bHy;
        float dl = (float) Math.sqrt(dx * dx + dy * dy);
        if (dl < 1e-3f) dl = 1e-3f;
        float ax = (bHx + bCx) * 0.5f + dy / dl * bArch * 2f, ay = (bHy + bCy) * 0.5f - dx / dl * bArch * 2f;
        float spacing = dl / (TS - 1);
        float puff = pv[PUFF];
        spikeRnd.setSeed(3);
        for (int k = 0; k < TS; k++) {
            float t = k / (float) (TS - 1), u = 1f - t;
            float bx = u * u * bHx + 2 * u * t * ax + t * t * bCx;
            float by = u * u * bHy + 2 * u * t * ay + t * t * bCy;
            float tgx = 2 * u * (ax - bHx) + 2 * t * (bCx - ax), tgy = 2 * u * (ay - bHy) + 2 * t * (bCy - ay);
            float tl = (float) Math.sqrt(tgx * tgx + tgy * tgy);
            if (tl < 1e-3f) { tgx = 1; tgy = 0; tl = 1; }
            tgx /= tl; tgy /= tl;
            float nux = tgy, nuy = -tgx; // towards the back
            float hh = profile(PH, t) * sc, off = profile(PO, t) * sc, ww = profile(PW, t) * sc;
            float cx = bx + nux * off, cy = by + nuy * off;
            float d = Math.max(spacing * 2.9f, 3.5f);
            if (k == 0 || k == TS - 1) d = Math.max(d, hh * 0.9f);
            blob(cv, cx, cy, 0f, tgx * d, tgy * d, 0f, nux * hh, nuy * hh, 0f, 0f, 0f, ww, c, s, wad);
            // fur standing on end when scared
            if (puff > 1.15f && k > 0 && k < TS - 1 && (k & 1) == 0) {
                float topx = cx + nux * hh, topy = cy + nuy * hh;
                float len = (puff - 1f) * 9f * (0.6f + 0.7f * spikeRnd.nextFloat());
                spike(cv, pX(topx, 0) + wad, topy, nux, nuy, tgx, tgy, len, 2.6f);
            }
        }
        // slender neck
        bone(cv, bCx + 1f, bCy - 3f, hdX - 2f, hdY + 6f, 0f, 8.8f * Math.max(1f, sc * 0.9f), 8.4f, 1.45f, 0.06f, wad);
        // head
        cv.save();
        cv.translate(hX2, hY2);
        cv.rotate(hdTilt);
        drawEars(cv, color);
        fill.setColor(color);
        hblob(cv, 0f, -4f, 0f, 12.5f, 12f, 13f);      // skull
        hblob(cv, 6f, -5f, 0f, 8f, 7f, 10f);          // forehead
        hblob(cv, 1.5f, 3.5f, 0f, 10.5f, 8.5f, 16.2f); // cheeks
        hblob(cv, 10.5f, 6f, 0f, 6.6f, 5f, 6.8f);      // muzzle
        hblob(cv, 9.5f, 10f, 0f, 4.4f, 3.2f, 4.4f);    // chin
        cv.restore();
    }

    private void drawBib(Canvas cv) {
        if (coat != 4) return;
        fill.setColor(0xFFF7F5F0);
        blob(cv, bCx + 8.5f, bCy + 3f, 0f, 4.5f, 0, 0, 0, 8.5f, 0, 0, 0, 5.6f, c, s, wad);
    }

    // ------------------------------------------------------------------ ears

    private final float[] ep = new float[12];

    /** Computes one ear in head space: base inner, base outer, tip (x,y pairs) and its facing. */
    private float earGeom(int side, float[] o) {
        float e = clamp01(pv[EAR]) + earTwitch * 0.22f;
        float bcx = 0.5f, bcy = -12.5f, bcz = 8.6f * side;
        float ix = bcx + 5.2f, iy = bcy + 2.8f, iz = bcz - 5.2f * side;
        float ox = bcx - 4.8f, oy = bcy + 4.0f, oz = bcz + 5.4f * side;
        float tx3 = bcx - 1.2f - 8f * e, ty3 = bcy - 13.0f + 6.5f * e, tz3 = bcz + (5.4f + 3f * e) * side;
        o[0] = ix * ch - iz * sh; o[1] = iy;
        o[2] = ox * ch - oz * sh; o[3] = oy;
        o[4] = tx3 * ch - tz3 * sh; o[5] = ty3;
        // facing of the ear opening: normal of the plate, flipped to point forward
        float ux = ox - ix, uy = oy - iy, uz = oz - iz, vx = tx3 - ix, vy = ty3 - iy, vz = tz3 - iz;
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        if (nx < 0) { nx = -nx; ny = -ny; nz = -nz; }
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        return (nx * sh + nz * ch) / Math.max(1e-3f, nl);
    }

    private void earPath(float[] o, float shrink) {
        float cx = (o[0] + o[2] + o[4]) / 3f, cy = (o[1] + o[3] + o[5]) / 3f;
        float ix = o[0] + (cx - o[0]) * shrink, iy = o[1] + (cy - o[1]) * shrink;
        float ox = o[2] + (cx - o[2]) * shrink, oy = o[3] + (cy - o[3]) * shrink;
        float tx3 = o[4] + (cx - o[4]) * shrink * 0.8f, ty3 = o[5] + (cy - o[5]) * shrink * 0.8f;
        path.reset();
        path.moveTo(ix, iy);
        // gently convex edges, like a real ear
        float mx1 = (ix + tx3) * 0.5f, my1 = (iy + ty3) * 0.5f;
        float mx2 = (ox + tx3) * 0.5f, my2 = (oy + ty3) * 0.5f;
        path.quadTo(mx1 + (mx1 - cx) * 0.18f, my1 + (my1 - cy) * 0.18f, tx3, ty3);
        path.quadTo(mx2 + (mx2 - cx) * 0.18f, my2 + (my2 - cy) * 0.18f, ox, oy);
        path.close();
    }

    private void drawEars(Canvas cv, int color) {
        for (int side = -1; side <= 1; side += 2) {
            earGeom(side, ep);
            earPath(ep, 0f);
            fill.setColor(color);
            cv.drawPath(path, fill);
            stroke.setColor(color);
            stroke.setStrokeWidth(2.2f + grow * 2f);
            cv.drawPath(path, stroke);
        }
    }

    private void drawEarInsides(Canvas cv) {
        cv.save();
        cv.translate(hX2, hY2);
        cv.rotate(hdTilt);
        fill.setColor(COAT_EAR[coat]);
        for (int side = -1; side <= 1; side += 2) {
            float facing = earGeom(side, ep);
            if (facing < 0.12f) continue;
            earPath(ep, 0.3f);
            fill.setAlpha((int) (255 * Math.min(1f, (facing - 0.12f) * 4f)));
            cv.drawPath(path, fill);
        }
        fill.setAlpha(255);
        cv.restore();
    }

    // ------------------------------------------------------------------ face

    private void drawFace(Canvas cv) {
        cv.save();
        cv.translate(hX2, hY2);
        cv.rotate(hdTilt);
        float open = clamp01(eyeOpen.v);
        float hp = clamp01(happy.v);
        // almond eyes on the head sphere, set wide; far one first
        float ex0 = 0.74f, ey0 = 0.03f, ez0 = 0.67f;
        float xA = ex0 * ch - ez0 * sh, zA = ex0 * sh + ez0 * ch;      // side +1
        float xB = ex0 * ch + ez0 * sh, zB = ex0 * sh - ez0 * ch;      // side -1
        float R = 14.2f;
        float mid = (xA + xB) * 0.5f * R;
        if (zA < zB) {
            drawEye(cv, xA * R, ey0 * R + 0.6f, zA, open, hp, mid);
            drawEye(cv, xB * R, ey0 * R + 0.6f, zB, open, hp, mid);
        } else {
            drawEye(cv, xB * R, ey0 * R + 0.6f, zB, open, hp, mid);
            drawEye(cv, xA * R, ey0 * R + 0.6f, zA, open, hp, mid);
        }
        // nose, mouth, whiskers on the muzzle
        float nZ = sh, nX = ch;
        if (nZ > 0.1f) {
            float nx = nX * 16.6f, ny = 4.8f;
            float wf = Math.min(1f, 0.35f + nZ);
            fill.setColor(COAT_NOSE[coat]);
            path.reset();
            path.moveTo(nx - 1.9f * wf, ny - 0.9f);
            path.quadTo(nx, ny - 1.6f, nx + 1.9f * wf, ny - 0.9f);
            path.quadTo(nx + 0.6f * wf, ny + 0.7f, nx, ny + 1.2f);
            path.quadTo(nx - 0.6f * wf, ny + 0.7f, nx - 1.9f * wf, ny - 0.9f);
            cv.drawPath(path, fill);
            float mo = clamp01(mouth.v);
            if (mo > 0.05f) {
                fill.setColor(0xFFC24B66);
                rf.set(nx - 2.4f * wf, ny + 2.2f, nx + 2.4f * wf, ny + 2.2f + 5.6f * mo);
                cv.drawOval(rf, fill);
                fill.setColor(0xFFFFFFFF);
                cv.drawCircle(nx - 1.6f * wf, ny + 2.6f, 0.55f * mo, fill);
                cv.drawCircle(nx + 1.6f * wf, ny + 2.6f, 0.55f * mo, fill);
            }
            stroke.setColor(COAT_MOUTH[coat]);
            stroke.setStrokeWidth(0.7f);
            path.reset();
            path.moveTo(nx, ny + 1.2f);
            path.lineTo(nx, ny + 2.4f);
            path.moveTo(nx - 2.6f * wf, ny + 2.0f);
            path.quadTo(nx - 1.3f * wf, ny + 3.6f, nx, ny + 2.4f);
            path.quadTo(nx + 1.3f * wf, ny + 3.6f, nx + 2.6f * wf, ny + 2.0f);
            cv.drawPath(path, stroke);
        }
        // whiskers
        stroke.setColor(COAT_WHISKER[coat]);
        stroke.setStrokeWidth(0.45f);
        float tw = (float) Math.sin(time * 1.7f) * 0.8f;
        for (int side = -1; side <= 1; side += 2) {
            float sx = 13.5f, sy = 6.6f, sz = 4.2f * side;
            float zf = sx * sh + sz * ch;
            if (zf < -6f) continue;
            for (int w = -1; w <= 1; w++) {
                float exx = sx + 1.5f, ey = sy + w * 2.6f + tw, ez = sz + 13f * side;
                float x1 = sx * ch - sz * sh, x2 = exx * ch - ez * sh;
                path.reset();
                path.moveTo(x1, sy + w * 0.6f);
                path.quadTo((x1 + x2) * 0.5f, (sy + ey) * 0.5f - 0.8f, x2, ey);
                cv.drawPath(path, stroke);
            }
        }
        cv.restore();
    }

    private void drawEye(Canvas cv, float ex, float ey, float Z, float open, float hp, float mid) {
        if (Z < 0.05f) return;
        float wf = Math.max(0.22f, Math.min(1f, 0.1f + Z));
        float w = 7.0f * wf, h = 5.6f;
        float outer = Math.signum(ex - mid);
        if (outer == 0) outer = 1;
        int lineC = COAT_FILL[coat] == 0xFF141414 ? 0xFFD8D8D8 : 0xFF3A2E2A;
        stroke.setColor(lineC);
        stroke.setStrokeWidth(1.1f);
        if (hp > 0.5f) {             // happy ^ ^
            path.reset();
            path.moveTo(ex - w, ey + 1.2f);
            path.quadTo(ex, ey - h * 1.4f, ex + w, ey + 1.2f);
            cv.drawPath(path, stroke);
            return;
        }
        if (open < 0.18f) {          // asleep
            path.reset();
            path.moveTo(ex - w, ey);
            path.quadTo(ex, ey + h * 0.9f, ex + w, ey);
            cv.drawPath(path, stroke);
            lashes(cv, ex + outer * w, ey, outer, lineC, 0.7f);
            return;
        }
        float L = Math.max(clamp01(lid.v), 1f - open);
        float inX = ex - outer * w, inY = ey + 0.7f;
        float ouX = ex + outer * w, ouY = ey - 1.0f;
        float tilt = lidTilt.v * 1.6f;
        float topY = ey - h * 2.05f * (1f - L) + tilt;
        float botY = ey + h * 1.55f;
        path.reset();
        path.moveTo(inX, inY + tilt * 0.6f);
        path.quadTo(ex, topY, ouX, ouY);
        path.quadTo(ex + outer * w * 0.15f, botY, inX, inY + tilt * 0.6f);
        path.close();
        // iris: vertical gradient, lighter at the bottom
        int iris = COAT_IRIS[coat], iris2 = COAT_IRIS2[coat];
        if (irisShader == null || irisCoat != coat) {
            irisShader = new LinearGradient(0, -1, 0, 1, iris, iris2, Shader.TileMode.CLAMP);
            irisCoat = coat;
        }
        gradM.setScale(1f, h);
        gradM.postTranslate(0, ey);
        irisShader.setLocalMatrix(gradM);
        fill.setShader(irisShader);
        cv.drawPath(path, fill);
        fill.setShader(null);
        cv.save();
        cv.clipPath(path);
        float px = ex + lookX.v * 1.9f * wf, py = ey + lookY.v * 1.4f + 0.2f;
        // slit pupil that opens up when excited
        float dil = clamp01((pupil.v - 0.56f) / 0.36f);
        float pw = h * (0.13f + 0.62f * dil) * wf, ph = h * (0.98f - 0.12f * dil);
        fill.setColor(0xFF0B0B0B);
        rf.set(px - pw, py - ph, px + pw, py + ph);
        cv.drawOval(rf, fill);
        fill.setColor(0xFFFFFFFF);
        cv.drawCircle(px - 1.9f * wf - pw * 0.5f, py - 1.9f, 1.25f, fill);
        cv.drawCircle(px + 1.6f * wf + pw * 0.3f, py + 1.7f, 0.55f, fill);
        cv.restore();
        // dark rim + heavier upper lid line
        stroke.setColor(0xFF0B0B0B);
        stroke.setStrokeWidth(0.9f);
        cv.drawPath(path, stroke);
        stroke.setStrokeWidth(1.5f);
        path.reset();
        path.moveTo(inX, inY + tilt * 0.6f);
        path.quadTo(ex, topY, ouX, ouY);
        cv.drawPath(path, stroke);
        lashes(cv, ouX, ouY, outer, COAT_LASH[coat], 1f);
        // little brow strokes give the mood
        stroke.setColor(COAT_BROW[coat]);
        stroke.setStrokeWidth(1.0f);
        float by = ey - h - 1.4f - (tailMood == 4 ? 1.2f : 0f) + lidTilt.v * 1.0f;
        float bt = lidTilt.v * 1.8f;
        path.reset();
        path.moveTo(ex - outer * w * 0.35f, by + bt);
        path.quadTo(ex + outer * w * 0.1f, by - 1.0f, ex + outer * w * 0.55f, by - 0.5f - bt * 0.3f);
        cv.drawPath(path, stroke);
    }

    private LinearGradient irisShader;
    private int irisCoat = -1;
    private final Matrix gradM = new Matrix();

    /** A girl's lashes at the outer corner. */
    private void lashes(Canvas cv, float x, float y, float outer, int color, float k) {
        stroke.setColor(color);
        stroke.setStrokeWidth(0.6f);
        path.reset();
        path.moveTo(x - outer * 0.3f, y - 0.2f);
        path.quadTo(x + outer * 1.1f * k, y - 0.5f, x + outer * 1.9f * k, y - 1.6f * k);
        path.moveTo(x - outer * 1.4f, y - 1.0f);
        path.quadTo(x - outer * 0.5f, y - 1.9f * k, x + outer * 0.2f * k, y - 2.7f * k);
        cv.drawPath(path, stroke);
    }

    // ------------------------------------------------------------------ primitives

    /**
     * Projected silhouette of an ellipsoid: centre (x,y,z) + three orthogonal semi-axes,
     * rotated about the vertical axis (pc = cos, ps = sin), inflated by the current pass.
     */
    private void blob(Canvas cv, float x, float y, float z,
                      float a1x, float a1y, float a1z, float a2x, float a2y, float a2z,
                      float a3x, float a3y, float a3z, float pc, float ps, float offX) {
        float A1x = a1x * pc - a1z * ps, A2x = a2x * pc - a2z * ps, A3x = a3x * pc - a3z * ps;
        float sxx = A1x * A1x + A2x * A2x + A3x * A3x;
        float sxy = A1x * a1y + A2x * a2y + A3x * a3y;
        float syy = a1y * a1y + a2y * a2y + a3y * a3y;
        float tr = (sxx + syy) * 0.5f;
        float df = (float) Math.sqrt((sxx - syy) * (sxx - syy) * 0.25f + sxy * sxy);
        float r1 = (float) Math.sqrt(tr + df) + grow, r2 = (float) Math.sqrt(Math.max(1e-4f, tr - df)) + grow;
        float th = (float) Math.toDegrees(0.5 * Math.atan2(2 * sxy, sxx - syy));
        cv.save();
        cv.translate(x * pc - z * ps + offX, y);
        cv.rotate(th);
        rf.set(-r1, -r2, r1, r2);
        cv.drawOval(rf, fill);
        cv.restore();
    }

    /** Ellipsoid along a bone from (ax,ay) to (bx,by) at depth z: sagittal half-width ws, lateral wl. */
    private void bone(Canvas cv, float ax, float ay, float bx, float by, float z, float ws, float wl,
                      float ext, float shift, float offX) {
        float dx = bx - ax, dy = by - ay;
        float l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < 1e-3f) { sphere(cv, ax, ay, z, Math.max(ws, wl), offX); return; }
        float ux = dx / l, uy = dy / l;
        float half = l * 0.5f * ext;
        float cx = ax + dx * (0.5f + shift), cy = ay + dy * (0.5f + shift);
        blob(cv, cx, cy, z, ux * half, uy * half, 0f, -uy * ws, ux * ws, 0f, 0f, 0f, wl, c, s, offX);
    }

    private void sphere(Canvas cv, float x, float y, float z, float r, float offX) {
        blob(cv, x, y, z, r, 0, 0, 0, r, 0, 0, 0, r, c, s, offX);
    }

    /** Ellipsoid in head space (axis aligned there), projected with the head's own yaw. */
    private void hblob(Canvas cv, float x, float y, float z, float rx, float ry, float rz) {
        blob(cv, x, y, z, rx, 0, 0, 0, ry, 0, 0, 0, rz, ch, sh, 0f);
    }

    private void spike(Canvas cv, float x, float y, float nx, float ny, float tx2, float ty2, float len, float hw) {
        float gl = grow;
        path.reset();
        path.moveTo(x - tx2 * (hw + gl), y - ty2 * (hw + gl));
        path.lineTo(x + nx * (len + gl * 1.5f), y + ny * (len + gl * 1.5f));
        path.lineTo(x + tx2 * (hw + gl), y + ty2 * (hw + gl));
        path.close();
        cv.drawPath(path, fill);
    }

    private void hull(Canvas cv, float x1, float y1, float r1, float x2, float y2, float r2) {
        float dx = x2 - x1, dy = y2 - y1;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d <= Math.abs(r1 - r2) + 1e-3f) return;
        double a = Math.atan2(dy, dx), b = Math.acos((r1 - r2) / d);
        float c1 = (float) Math.cos(a + b), s1 = (float) Math.sin(a + b);
        float c2 = (float) Math.cos(a - b), s2 = (float) Math.sin(a - b);
        path.reset();
        path.moveTo(x1 + r1 * c1, y1 + r1 * s1);
        path.lineTo(x2 + r2 * c1, y2 + r2 * s1);
        path.lineTo(x2 + r2 * c2, y2 + r2 * s2);
        path.lineTo(x1 + r1 * c2, y1 + r1 * s2);
        path.close();
        cv.drawPath(path, fill);
    }

    static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    static float smooth(float t) { t = clamp01(t); return t * t * (3 - 2 * t); }
}
