package app.ugolek;

import android.graphics.Matrix;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Random;

/** The cat's brain + simple physics for the cat, its toys and visual effects. All coordinates are screen px. */
final class World implements CatRig.StepListener {
    interface Host {
        void sfx(int id);
        void purr(boolean on);
        void haptic(int kind);
        void itemAdded(Item it);
        void itemRemoved(Item it);
    }

    static final int S_IDLE = 0, S_WALK = 1, S_GROOM = 2, S_STRETCH = 3, S_LOAF = 4, S_SLEEP = 5, S_FETCH = 6,
            S_KNOCK = 7, S_PLAY = 8, S_EAT = 9, S_PET = 10, S_HELD = 11, S_FALL = 12, S_STARTLE = 13,
            S_MEOW = 14, S_COME = 15, S_ZOOM = 16, S_BOX = 17, S_ROLL = 18, S_LIE = 19, S_STANDUP = 20,
            S_MELT = 21, S_COUNT = 22;

    static final int FX_HEART = 0, FX_Z = 1, FX_BUBBLE = 2, FX_DUST = 3;
    static final int BOX_IN = 0, BOX_PAWS = 1, BOX_WALK = 2;

    static final class Fx {
        int type;
        float x, y, vx, vy, t, life, size, rot;
        String text;
    }

    static final class Print {
        float x, y, rot, t;
    }

    final CatRig rig = new CatRig();
    final Random rnd = new Random();
    final Host host;
    final ArrayList<Item> items = new ArrayList<>();
    final ArrayList<Fx> fx = new ArrayList<>();
    final ArrayList<Print> prints = new ArrayList<>();

    // environment
    float dp = 3f, size = 1f, k = 3f, sw = 1080, sh = 2340;
    // settings
    boolean soundOn = true, printsOn = true, notesOn = true, giftsOn = true;
    float mischief = 0.5f;
    String name = "Ночка";

    // ground pivot (feet) & motion
    float x, y, vx, vy, tx, ty;
    boolean moving, run;
    float speedMax;
    // held pivot (scruff)
    boolean heldMode;
    float hx, hy, rot, rotVel, gox, goy, fingerX, fingerY, dragVx, fallVx, fallVy, landY, heldPLX, heldPLY;

    // box
    Item inBox;
    int boxMode = BOX_IN;
    private Item boxTarget;
    private float sinkV, sinkVel, sinkT, jumpFX, jumpFY, jumpTX, jumpTY, boxActT, boxDur;
    private int boxAct;

    int state = S_IDLE;
    private boolean enter = true;
    private float st, dur, lookTimer, fxTimer, sfxTimer;
    private int sub, count;
    private boolean annoyed;
    private float[] idlePose = CatRig.SIT;
    private float idleYaw = -1f, idleHeadCam = 0.6f;
    private float hopT = -1f, hopArc;
    private float[] sleepPose = CatRig.SLEEP;
    Item carried;
    private Item target;
    private final Matrix m = new Matrix();
    private final float[] pt2 = new float[2];

    World(Host host) {
        this.host = host;
        rig.stepListener = this;
    }

    void setEnv(float dp, float sw, float sh, float size) {
        this.dp = dp;
        this.sw = sw;
        this.sh = sh;
        this.size = size;
        this.k = 0.95f * dp * size;
    }

    void spawn() {
        x = sw * (0.3f + 0.4f * rnd.nextFloat());
        y = sh * 0.62f;
        rig.snapPose(CatRig.SIT);
        rig.setYawTarget(90f);
        setState(S_MEOW);
    }

    // ------------------------------------------------------------------ helpers

    private float rr(float a, float b) { return a + (b - a) * rnd.nextFloat(); }

    float pivotX() { return heldMode ? hx : x; }

    float pivotY() { return heldMode ? hy : y; }

    float pivLX() { return heldMode ? heldPLX : 0f; }

    float pivLY() { return heldMode ? heldPLY : 0f; }

    float rotDeg() { return heldMode ? rot : 0f; }

    void mapLocal(float lx, float ly, float[] out) {
        rig.buildMatrix(m, pivotX(), pivotY(), k, rotDeg(), pivLX(), pivLY());
        out[0] = lx;
        out[1] = ly;
        m.mapPoints(out);
    }

    /** Box size unit: px per box-dp. */
    float boxU() { return dp * size; }

    private float minX() { return 34 * dp; }

    private float maxX() { return sw - 34 * dp; }

    private float minY() { return 160 * dp; }

    private float maxY() { return sh - 50 * dp; }

    private void walkTo(float px, float py, boolean fast) {
        tx = px;
        ty = py;
        moving = true;
        run = fast;
        speedMax = (fast ? 285f : 70f) * dp * size;
    }

    private void walkToRandom(boolean fast) {
        walkTo(rr(60 * dp, sw - 60 * dp), rr(190 * dp, sh - 100 * dp), fast);
    }

    private void lookAtWorld(float wx, float wy, boolean turn) {
        mapLocal(rig.hX2, rig.hY2, pt2);
        float dx = wx - pt2[0], dy = wy - pt2[1];
        float d = Math.max(1f, (float) Math.hypot(dx, dy));
        rig.lookX.t = dx / d;
        rig.lookY.t = dy / d * 0.8f;
        if (turn && !moving && d > 30 * dp) {
            rig.setYawTarget((float) Math.toDegrees(Math.atan2(dy * 0.6f, dx)));
        }
    }

    private void lookAround(float dt) {
        lookTimer -= dt;
        if (lookTimer < 0) {
            lookTimer = rr(1.1f, 3.2f);
            rig.lookX.t = rr(-1f, 1f);
            rig.lookY.t = rr(-0.7f, 0.5f);
            if (!moving && rnd.nextFloat() < 0.18f) chooseIdleYaw();
        }
    }

    private void chooseIdleYaw() {
        float r = rnd.nextFloat();
        idleHeadCam = 0.6f;
        if (r < 0.38f) idleYaw = rig.facingSign() > 0 ? 0f : 180f;
        else if (r < 0.48f) idleYaw = rig.facingSign() > 0 ? 180f : 0f;
        else if (r < 0.85f) idleYaw = 90f;
        else { idleYaw = 270f; idleHeadCam = 1f; } // shows its back, looks over the shoulder
        rig.setYawTarget(idleYaw);
    }

    void setState(int s) {
        if (state == S_PET && s != S_PET) host.purr(false);
        if (inBox != null) leaveBox();
        state = s;
        st = 0;
        sub = 0;
        enter = true;
    }

    private boolean night() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h >= 23 || h < 7;
    }

    private Item findItem(int type) {
        for (Item it : items) if (it.type == type && !it.dying && !it.dragging && !it.offscreenOk) return it;
        return null;
    }

    private Item randomKnockable() {
        ArrayList<Item> c = new ArrayList<>();
        for (Item it : items) if (it.knockable()) c.add(it);
        return c.isEmpty() ? null : c.get(rnd.nextInt(c.size()));
    }

    private int liveItems() {
        int n = 0;
        for (Item it : items) if (!it.dying && it.type != Item.BOX) n++;
        return n;
    }

    private void decide() {
        boolean nt = night();
        float m2 = mischief * 2f;
        int live = liveItems();
        float[] w = new float[S_COUNT];
        w[S_WALK] = 24;
        w[S_IDLE] = 12;
        w[S_GROOM] = 9;
        w[S_STRETCH] = 5;
        w[S_LOAF] = nt ? 18 : 7;
        w[S_SLEEP] = nt ? 18 : 4;
        w[S_ZOOM] = (nt ? 1 : 4) * (0.5f + mischief);
        w[S_MEOW] = 5;
        w[S_COME] = 2;
        w[S_ROLL] = 5;
        w[S_LIE] = nt ? 8 : 5;
        w[S_STANDUP] = 4;
        w[S_MELT] = 3;
        w[S_BOX] = findItem(Item.BOX) != null ? 10 : 3 + 3 * mischief;
        if (notesOn && live < 6) w[S_FETCH] = 9 * m2;
        if (randomKnockable() != null) w[S_KNOCK] = 9 * m2;
        if (findItem(Item.YARN) != null) w[S_PLAY] = 12;
        float gift = (giftsOn && live < 6) ? 6 * m2 : 0;
        float sum = gift;
        for (float v : w) sum += v;
        float r = rnd.nextFloat() * sum;
        if (r < gift) { startFetch(false); return; }
        r -= gift;
        for (int i = 0; i < w.length; i++) {
            if (r < w[i]) {
                if (i == S_FETCH) startFetch(true);
                else setState(i);
                return;
            }
            r -= w[i];
        }
        setState(S_WALK);
    }

    private boolean fetchNote;

    private void startFetch(boolean note) {
        fetchNote = note;
        setState(S_FETCH);
    }

    // ------------------------------------------------------------------ input from the service

    void tap() {
        if (heldMode) return;
        if (state == S_BOX && inBox != null) {
            boxAct = 0;
            boxActT = 2.2f;
            sinkT = 0f;
            rig.mouth.t = 1f;
            host.sfx(Sfx.MRRP);
            bubble("мяу!");
            return;
        }
        if (state == S_ROLL) {
            host.sfx(Sfx.MEOW_ANGRY);
            host.haptic(1);
            bubble("кусь!");
            sub = 1;
            st = 0;
            return;
        }
        if (state == S_SLEEP || state == S_LOAF || state == S_LIE || state == S_MELT) {
            host.sfx(Sfx.MRRP);
            bubble("мрр?");
            setState(S_STRETCH);
        } else if (state == S_PET) {
            dur = st + 2.6f;
            spawnHeart();
        } else {
            setState(S_PET);
        }
    }

    void grab(float fxp, float fyp) {
        if (carried != null) dropCarried();
        if (state == S_BOX) setState(S_IDLE);
        hopT = -1;
        hopArc = 0;
        sinkV = 0;
        rig.hop = 0;
        rig.scruffLocal(pt2);
        heldPLX = pt2[0];
        heldPLY = pt2[1];
        mapLocal(heldPLX, heldPLY, pt2);
        heldMode = true;
        hx = pt2[0];
        hy = pt2[1];
        gox = hx - fxp;
        goy = hy - fyp;
        fingerX = fxp;
        fingerY = fyp;
        rot = 0;
        rotVel = 0;
        dragVx = 0;
        moving = false;
        vx = vy = 0;
        setState(S_HELD);
        host.sfx(Sfx.MEOW_ANGRY);
        host.haptic(1);
    }

    void drag(float fxp, float fyp) {
        fingerX = fxp;
        fingerY = fyp;
    }

    void release(float rvx, float rvy) {
        if (!heldMode) return;
        float lim = 2600 * dp / 3f;
        fallVx = Math.max(-lim, Math.min(lim, rvx));
        fallVy = Math.max(-lim, Math.min(lim, rvy));
        landY = Math.min(hy + 60 * dp + Math.max(0f, fallVy) * 0.12f, maxY() - 60 * dp);
        setState(S_FALL);
    }

    void shake() {
        if (heldMode || state == S_STARTLE) return;
        setState(S_STARTLE);
    }

    void feed() {
        if (heldMode) return;
        Item old = findItem(Item.BOWL);
        if (old == null) {
            Item b = new Item(Item.BOWL);
            b.x = rr(80 * dp, sw - 80 * dp);
            b.y = rr(sh * 0.55f, sh - 140 * dp);
            b.popT = 0;
            items.add(b);
            host.itemAdded(b);
            host.sfx(Sfx.PLOP);
        }
        setState(S_EAT);
    }

    void call() {
        if (heldMode) return;
        setState(S_COME);
    }

    /** Debug hook: jump straight into a behaviour. */
    void debugState(int s) {
        if (s == 100 + S_BOX) { forceBoxWalk = true; s = S_BOX; }
        if (heldMode || s < 0 || s >= S_COUNT) return;
        moving = false;
        if (s == S_FETCH) startFetch(rnd.nextBoolean()); else setState(s);
    }

    void tossItem(Item it, float ivx, float ivy) {
        it.vx = ivx;
        it.vy = ivy;
        it.vrot = ivx / (20 * dp) * 30f;
    }

    // ------------------------------------------------------------------ update

    void update(float dt) {
        if (dt > 0.05f) dt = 0.05f;
        st += dt;
        boolean wasEnter = enter;
        enter = false;

        float[] pose = CatRig.STAND;
        rig.eyesClosed = false;
        rig.tailMood = annoyed ? 2 : 0;
        rig.reach.t = 0;
        rig.mouth.t = carried != null ? 0.3f : 0f;
        rig.happy.t = 0;
        rig.sleepy.t = 0;
        rig.heldAmt.t = 0;
        rig.headCam = 0.6f;
        sinkT = 0f;
        float tiltAdd = 0, headYAdd = 0;
        float[] add = null; // extra per-parameter offsets for this frame

        switch (state) {
            case S_IDLE: {
                if (wasEnter) {
                    dur = rr(2.5f, 7f);
                    float r = rnd.nextFloat();
                    idlePose = r < 0.55f ? CatRig.SIT : r < 0.78f ? CatRig.STAND : CatRig.CURIOUS;
                    chooseIdleYaw();
                }
                pose = idlePose;
                rig.headCam = idleHeadCam;
                if (idlePose == CatRig.CURIOUS) rig.tailMood = 4;
                if (target != null && !target.removed && st < 2f) lookAtWorld(target.x, target.y, false);
                else lookAround(dt);
                if (annoyed && st > 1.6f) annoyed = false;
                if (st > dur) {
                    target = null;
                    if (annoyed) { annoyed = false; setState(S_GROOM); } else decide();
                }
                break;
            }
            case S_WALK: {
                if (wasEnter) walkToRandom(false);
                pose = CatRig.STAND;
                if (rnd.nextFloat() < dt * 0.15f) rig.tailMood = 4;
                lookAround(dt * 0.5f);
                if (!moving) setState(S_IDLE);
                break;
            }
            case S_ZOOM: {
                if (wasEnter) { count = 3 + rnd.nextInt(3); walkToRandom(true); host.sfx(Sfx.MRRP); }
                rig.tailMood = 1;
                if (!moving) {
                    if (--count > 0) walkToRandom(true);
                    else setState(rnd.nextFloat() < 0.5f ? S_MELT : S_LOAF);
                }
                break;
            }
            case S_GROOM: {
                if (wasEnter) { dur = rr(3f, 5.5f); sub = rnd.nextFloat() < 0.45f ? 1 : 0; rig.setYawTarget(sub == 1 ? 90f : rig.facingSign() > 0 ? 0f : 180f); }
                float lick = (float) Math.sin(st * 10f);
                rig.sleepy.t = 1f;
                if (sub == 1) {
                    pose = CatRig.GROOMLEG;
                    headYAdd = lick * 1.6f;
                    tiltAdd = lick * 5f;
                    rig.mouth.t = 0.25f + 0.25f * lick;
                } else {
                    pose = CatRig.GROOM;
                    rig.reach.t = st > 0.3f ? 1f : 0f;
                    rig.reachTx = rig.pv[CatRig.CX] + 11f;
                    rig.reachTy = rig.pv[CatRig.HEADY] + 14f + lick * 2.5f;
                    tiltAdd = lick * 6f;
                    rig.mouth.t = 0.25f + 0.25f * lick;
                }
                if (st > dur) { idlePose = CatRig.SIT; setState(S_IDLE); }
                break;
            }
            case S_STRETCH: {
                if (wasEnter) rig.faceSide(rig.facingSign());
                pose = st < 1.7f ? CatRig.STRETCH : CatRig.STAND;
                rig.sleepy.t = 0.8f;
                if (st > 0.4f && st < 1.3f) rig.mouth.t = 1f;
                if (st > 2.1f) setState(S_WALK);
                break;
            }
            case S_LOAF: {
                if (wasEnter) { dur = rr(6f, 14f); rig.setYawTarget(rnd.nextFloat() < 0.5f ? 90f : rig.facingSign() > 0 ? 0f : 180f); }
                pose = CatRig.LOAF;
                rig.sleepy.t = 0.75f;
                lookAround(dt * 0.4f);
                if (st > dur) {
                    if (rnd.nextFloat() < 0.45f) setState(S_SLEEP); else setState(S_IDLE);
                }
                break;
            }
            case S_SLEEP: {
                if (wasEnter) {
                    dur = night() ? rr(60, 140) : rr(25, 60);
                    float r = rnd.nextFloat();
                    sleepPose = r < 0.4f ? CatRig.SLEEP : r < 0.75f ? CatRig.BALL : CatRig.LIE;
                    rig.setYawTarget(sleepPose == CatRig.LIE ? (rig.facingSign() > 0 ? 0f : 180f)
                            : rnd.nextFloat() < 0.5f ? 90f : (rig.facingSign() > 0 ? 0f : 180f));
                }
                pose = sleepPose;
                rig.headCam = 0.4f;
                rig.eyesClosed = st > 0.6f;
                fxTimer -= dt;
                if (fxTimer < 0 && st > 1.5f) { fxTimer = 1.7f; spawnZ(); }
                if (st > dur) setState(S_STRETCH);
                break;
            }
            case S_LIE: {
                if (wasEnter) { dur = rr(6f, 14f); rig.faceSide(rig.facingSign()); }
                pose = CatRig.LIE;
                rig.sleepy.t = st > 4f ? 0.9f : 0.4f;
                rig.headCam = 0.75f;
                lookAround(dt * 0.4f);
                if (st > dur) setState(rnd.nextFloat() < 0.35f ? S_SLEEP : S_STRETCH);
                break;
            }
            case S_ROLL: {
                if (wasEnter) { dur = rr(3.5f, 6f); hopT = 0; hopArc = 10f; rig.faceSide(rig.facingSign()); }
                pose = CatRig.ROLL;
                rig.headCam = 0.7f;
                add = new float[CatRig.NP];
                if (sub == 0) {
                    float pdl = (float) Math.sin(st * 7f);
                    add[CatRig.FF] = pdl * 5f;
                    add[CatRig.FYF] = (float) Math.cos(st * 7f) * 4f;
                    add[CatRig.FH] = -pdl * 4f;
                    add[CatRig.FYH] = (float) Math.sin(st * 7f + 1f) * 4f;
                    add[CatRig.ARCH] = (float) Math.sin(st * 2.6f) * 3f;
                    rig.happy.t = (st % 2.4f) > 1.4f ? 1f : 0f;
                    rig.tailMood = 1;
                    if (st > dur) setState(S_IDLE);
                } else {
                    // grabbed the hand: front paws hug, back paws kick
                    add[CatRig.FYF] = 18f;
                    add[CatRig.FF] = 10f;
                    add[CatRig.FYH] = (float) Math.sin(st * 22f) * 7f;
                    rig.tailMood = 2;
                    if (st > 1.2f) { annoyed = false; setState(S_IDLE); }
                }
                break;
            }
            case S_STANDUP: {
                if (wasEnter) { dur = rr(2.4f, 4f); rig.setYawTarget(rr(75f, 105f)); if (rnd.nextFloat() < 0.5f) bubble("?"); }
                pose = CatRig.STANDUP;
                rig.headCam = 0.8f;
                rig.lookY.t = -1f;
                rig.lookX.t = (float) Math.sin(st * 1.3f) * 0.5f;
                add = new float[CatRig.NP];
                add[CatRig.FYF] = (float) Math.sin(st * 8f) * 4f; // kneading the air
                add[CatRig.FF] = (float) Math.cos(st * 8f) * 3f;
                if (st > dur) setState(S_IDLE);
                break;
            }
            case S_MELT: {
                if (wasEnter) { dur = rr(5f, 10f); rig.setYawTarget(90f); }
                pose = CatRig.MELT;
                rig.headCam = 0.9f;
                rig.sleepy.t = 0.6f;
                lookAround(dt * 0.5f);
                if (st > dur) setState(S_IDLE);
                break;
            }
            case S_MEOW: {
                if (wasEnter) {
                    dur = 1.1f;
                    int s = rnd.nextInt(3);
                    host.sfx(s == 0 ? Sfx.MEOW_SHORT : s == 1 ? Sfx.MEOW_LONG : Sfx.MRRP);
                    String[] t = {"мяу", "мяу!", "мрр?", "мяяяу", "МЯУ."};
                    bubble(t[rnd.nextInt(t.length)]);
                    if (rnd.nextFloat() < 0.6f) rig.setYawTarget(90f);
                }
                pose = CatRig.SIT;
                rig.headCam = 0.9f;
                float mo = st < 0.6f ? (float) Math.sin(st / 0.6f * Math.PI) : 0f;
                rig.mouth.t = mo;
                tiltAdd = -8f * mo;
                if (st > dur) { idlePose = CatRig.SIT; setState(S_IDLE); }
                break;
            }
            case S_PET: {
                if (wasEnter) { dur = 2.8f; host.purr(true); fxTimer = 0; rig.setYawTarget(90f); }
                pose = CatRig.SIT;
                rig.headCam = 0.9f;
                rig.happy.t = 1f;
                rig.tailMood = 1;
                tiltAdd = 10f * (float) Math.sin(st * 2.2f);
                fxTimer -= dt;
                if (fxTimer < 0) { fxTimer = 0.38f; spawnHeart(); }
                if (st > dur) { idlePose = CatRig.SIT; setState(S_IDLE); }
                break;
            }
            case S_EAT: {
                Item bowl = findItem(Item.BOWL);
                if (bowl == null) { setState(S_IDLE); break; }
                if (sub == 0) {
                    float side = x < bowl.x ? 1f : -1f;
                    if (wasEnter) {
                        walkTo(bowl.x - side * 40f * k, bowl.y + 20f * k, true);
                        bubble("еда?!");
                    }
                    if (!moving) { sub = 1; st = 0; rig.faceSide(side); }
                } else if (sub == 1) {
                    pose = CatRig.EAT;
                    headYAdd = (float) Math.sin(st * 13f) * 2.2f;
                    sfxTimer -= dt;
                    if (sfxTimer < 0) { sfxTimer = 0.55f; host.sfx(Sfx.CRUNCH); }
                    if (st > 0.5f && st < 0.6f) bubble("ням");
                    if (st > 5f) {
                        bowl.dying = true;
                        sub = 2;
                        st = 0;
                    }
                } else {
                    setState(S_GROOM);
                }
                break;
            }
            case S_COME: {
                if (wasEnter) walkTo(sw * 0.5f, sh * 0.62f, true);
                if (!moving) setState(S_MEOW);
                break;
            }
            case S_FETCH: {
                if (sub == 0) {
                    if (wasEnter) {
                        float side = x < sw * 0.5f ? -1f : 1f;
                        float ex = side < 0 ? -80f * k : sw + 80f * k;
                        walkTo(ex, clampY(y + rr(-220, 220) * dp), rnd.nextFloat() < 0.4f);
                    }
                    if (!moving) { sub = 1; st = 0; }
                } else if (sub == 1) {
                    if (st > 1.1f) {
                        carried = makeFetchItem();
                        sub = 2;
                        st = 0;
                        walkTo(rr(80 * dp, sw - 80 * dp), rr(220 * dp, sh - 160 * dp), false);
                    }
                } else if (sub == 2) {
                    if (!moving) {
                        dropCarried();
                        idlePose = CatRig.SIT;
                        setState(rnd.nextFloat() < 0.4f ? S_MEOW : S_IDLE);
                    }
                }
                break;
            }
            case S_KNOCK: {
                if (wasEnter) {
                    target = randomKnockable();
                    if (target == null) { setState(S_IDLE); break; }
                }
                if (target == null || target.removed || target.dying || target.dragging) { setState(S_IDLE); break; }
                float side = x < target.x ? 1f : -1f;
                float halfW = Item.wDp(target.type) * dp * 0.5f;
                if (sub == 0) {
                    if (wasEnter) walkTo(target.x - side * (halfW + 46f * k), clampY(target.y + 14 * dp), false);
                    if (!moving) { sub = 1; st = 0; dur = rr(0.9f, 1.8f); }
                } else if (sub == 1) {
                    rig.faceSide(side);
                    pose = CatRig.CROUCH;
                    rig.tailMood = 3;
                    lookAtWorld(target.x, target.y, false);
                    if (st > dur) { sub = 2; st = 0; }
                } else if (sub == 2) {
                    pose = CatRig.CROUCH;
                    rig.reach.t = st < 0.22f ? 1f : 0f;
                    rig.reachTx = rig.pv[CatRig.CX] + 30f;
                    rig.reachTy = -16f;
                    if (st > 0.12f && !target.offscreenOk) {
                        target.offscreenOk = true;
                        tossItem(target, side * rr(380, 540) * dp, rr(-60, 60) * dp);
                        host.sfx(Sfx.SWAT);
                        host.haptic(0);
                    }
                    if (st > 0.45f) { sub = 3; st = 0; }
                } else {
                    pose = CatRig.SIT;
                    if (!target.removed) lookAtWorld(target.x, target.y, false);
                    if (st > 1.5f) {
                        target = null;
                        idlePose = CatRig.SIT;
                        setState(rnd.nextFloat() < 0.4f ? S_MEOW : S_IDLE);
                    }
                }
                break;
            }
            case S_PLAY: {
                if (wasEnter) { target = findItem(Item.YARN); count = 3 + rnd.nextInt(4); }
                if (target == null || target.removed || target.dragging) { target = null; setState(S_IDLE); break; }
                rig.tailMood = 3;
                float side = x < target.x ? 1f : -1f;
                if (sub == 0) {
                    float gx = target.x - side * 30f * k, gy = clampY(target.y + 10f * k);
                    float d = (float) Math.hypot(gx - x, gy - y);
                    walkTo(gx, gy, d > 160 * dp);
                    lookAtWorld(target.x, target.y, false);
                    float bs = (float) Math.hypot(target.vx, target.vy);
                    if (d < 10 * dp && bs < 120 * dp) { moving = false; sub = 1; st = 0; }
                    if (st > 8f) setState(S_IDLE);
                } else if (sub == 1) {
                    rig.faceSide(side);
                    pose = CatRig.CROUCH;
                    lookAtWorld(target.x, target.y, false);
                    if (st > 0.35f) { sub = 2; st = 0; }
                } else {
                    pose = CatRig.CROUCH;
                    rig.reach.t = st < 0.2f ? 1f : 0f;
                    rig.reachTx = rig.pv[CatRig.CX] + 26f;
                    rig.reachTy = -12f;
                    if (st > 0.1f && sub == 2) {
                        double a = Math.toRadians(rr(-55, 55));
                        float sp = rr(280, 560) * dp;
                        tossItem(target, (float) Math.cos(a) * sp * side, (float) Math.sin(a) * sp);
                        host.sfx(Sfx.SWAT);
                        sub = 3;
                        st = 0;
                    }
                }
                if (sub == 3) {
                    pose = CatRig.STAND;
                    if (st > 0.35f) {
                        if (--count > 0) { sub = 0; st = 0; } else { target = null; setState(S_IDLE); }
                    }
                }
                break;
            }
            case S_BOX: {
                pose = updateBox(wasEnter, dt);
                break;
            }
            case S_STARTLE: {
                if (wasEnter) { hopT = 0; hopArc = 26f; host.sfx(Sfx.HISS); host.haptic(1); bubble("ПШШ!"); moving = false; rig.faceSide(rig.facingSign()); }
                if (sub == 0) {
                    pose = CatRig.STARTLE;
                    rig.tailMood = 2;
                    if (st > 1.1f) {
                        sub = 1;
                        float fx2 = x < sw / 2 ? sw - 70 * dp : 70 * dp;
                        float fy2 = y < sh / 2 ? sh - 140 * dp : 220 * dp;
                        walkTo(fx2, fy2, true);
                    }
                } else {
                    rig.tailMood = 2;
                    if (!moving) { annoyed = true; idlePose = CatRig.STAND; setState(S_IDLE); }
                }
                break;
            }
            case S_HELD: {
                pose = CatRig.HELD;
                rig.heldAmt.t = 1f;
                rig.tailMood = 2;
                rig.headCam = 0.7f;
                float decay = (float) Math.exp(-dt * 8f);
                gox *= decay;
                goy *= decay;
                float nhx = fingerX + gox, nhy = fingerY + goy;
                float inst = (nhx - hx) / Math.max(dt, 1e-3f);
                dragVx += (inst - dragVx) * (1f - (float) Math.exp(-dt * 12f));
                hx = nhx;
                hy = nhy;
                float fs = rig.facingSign();
                float tgt = -58f * fs + Math.max(-40f, Math.min(40f, -dragVx / dp * 0.05f));
                rotSpring(tgt, 7f, 0.22f, dt);
                break;
            }
            case S_FALL: {
                pose = CatRig.STAND;
                rig.heldAmt.t = 0f;
                rig.tailMood = 2;
                fallVy += 1000f * dp * dt;
                fallVx *= (float) Math.exp(-dt * 1.5f);
                hx += fallVx * dt;
                hy += fallVy * dt;
                if (hx < minX()) { hx = minX(); fallVx = Math.abs(fallVx) * 0.4f; }
                if (hx > maxX()) { hx = maxX(); fallVx = -Math.abs(fallVx) * 0.4f; }
                if (hy < 40 * dp) { hy = 40 * dp; fallVy = Math.abs(fallVy) * 0.3f; }
                rotSpring(0f, 11f, 0.7f, dt);
                if ((st > 0.22f && hy >= landY && fallVy > 0) || st > 1.6f) land();
                break;
            }
        }

        // ---- locomotion (ground mode)
        if (!heldMode) {
            if (moving) {
                float dx = tx - x, dy = ty - y;
                float d = (float) Math.hypot(dx, dy);
                if (d < 2.5f * dp && Math.hypot(vx, vy) < 30 * dp) {
                    moving = false;
                } else {
                    float desired = speedMax * Math.min(1f, d / (speedMax * 0.45f + 1e-3f));
                    float dvx = dx / Math.max(d, 1e-3f) * desired, dvy = dy / Math.max(d, 1e-3f) * desired;
                    float a = 1f - (float) Math.exp(-dt * (run ? 5f : 3.5f));
                    vx += (dvx - vx) * a;
                    vy += (dvy - vy) * a;
                }
            }
            if (!moving) {
                float a = 1f - (float) Math.exp(-dt * 7f);
                vx -= vx * a;
                vy -= vy * a;
            }
            x += vx * dt;
            y += vy * dt;
            float spd = (float) Math.hypot(vx, vy);
            if (spd > 16 * dp) {
                // walking down the screen = coming towards you, up = walking away
                rig.setYawTarget((float) Math.toDegrees(Math.atan2(vy * 0.85f, vx)));
                rig.headCam = 0.25f;
            }
        }

        float speed = (float) Math.hypot(vx, vy);
        float spdU = heldMode ? 0f : speed / k;
        rig.speedU = spdU;
        rig.velLocalX = heldMode ? 0f : spdU;
        rig.walkAmt.t = Math.min(1f, spdU / 22f);
        rig.runAmt.t = (moving && run) ? 1f : 0f;
        if (!heldMode && spdU > 6f) rig.setPoseBlend(CatRig.WALK, CatRig.RUN, CatRig.clamp01(rig.runAmt.v));
        else rig.setPose(pose);
        rig.pt[CatRig.TILT] += tiltAdd;
        rig.pt[CatRig.HEADY] += headYAdd;
        if (add != null) for (int i = 0; i < CatRig.NP; i++) rig.pt[i] += add[i];
        if (state == S_BOX) { rig.pt[CatRig.HX] += wiggle; rig.pt[CatRig.HY] -= Math.abs(wiggle) * 0.5f; }
        if (annoyed || state == S_HELD || state == S_FALL) rig.pt[CatRig.EAR] = Math.max(rig.pt[CatRig.EAR], 0.8f);

        // hop arc (startle / roll / jumps) + sinking into the box
        if (hopT >= 0) {
            hopT += dt;
            float t = hopT / 0.45f;
            if (t >= 1f) { hopT = -1; hopArc = 0; rig.kickSquash(4f); }
        }
        float arc = 0f;
        if (hopT >= 0) {
            float t = hopT / 0.45f;
            arc = 4f * hopArc * t * (1 - t);
        }
        int n = Math.max(1, (int) Math.ceil(dt / 0.006f));
        float h = dt / n;
        for (int i = 0; i < n; i++) {
            float a = 49f * (sinkT - sinkV) - 2f * 7f * sinkVel;
            sinkVel += a * h;
            sinkV += sinkVel * h;
        }
        rig.hop = arc + jumpArc - sinkV;
        rig.heldRotDeg = rotDeg();
        rig.update(dt);

        updateItems(dt);
        updateFx(dt);
    }

    // ------------------------------------------------------------------ box behaviour

    private float jumpArc, wiggle;
    private boolean forceBoxWalk, mischiefRoll;

    private float floorY(Item b) { return b.y + Item.BOX_FLOOR * boxU(); }

    private float[] updateBox(boolean wasEnter, float dt) {
        float[] pose = CatRig.SIT;
        jumpArc = 0f;
        wiggle = 0f;
        if (wasEnter) {
            boxTarget = findItem(Item.BOX);
            if (boxTarget == null) {
                Item b = new Item(Item.BOX);
                b.u = boxU();
                b.x = rr(100 * dp, sw - 100 * dp);
                b.y = rr(sh * 0.35f, sh - 170 * dp);
                b.popT = 0f;
                items.add(b);
                host.itemAdded(b);
                host.sfx(Sfx.PLOP);
                boxTarget = b;
            }
            bubble("коробка!!");
        }
        Item b = boxTarget;
        if (b == null || b.removed || b.dying) { boxTarget = null; setState(S_IDLE); return pose; }
        float fyB = floorY(b);
        switch (sub) {
            case 0: { // run to the box
                float side = x < b.x ? 1f : -1f;
                float gx = b.x - side * 92f * boxU(), gy = fyB;
                if (wasEnter || st < 0.05f) walkTo(gx, gy, Math.hypot(gx - x, gy - y) > 220 * dp);
                lookAtWorld(b.x, b.y, false);
                if (b.dragging) walkTo(gx, gy, false);
                if (!moving) { sub = 1; st = 0; rig.faceSide(side); }
                break;
            }
            case 1: { // butt wiggle before the jump
                pose = CatRig.CROUCH;
                rig.tailMood = 3;
                lookAtWorld(b.x, b.y, false);
                wiggle = (float) Math.sin(st * 16f) * 2.2f;
                if (st > 0.9f) {
                    sub = 2; st = 0;
                    jumpFX = x; jumpFY = y; jumpTX = b.x; jumpTY = fyB;
                }
                break;
            }
            case 2: { // jump in
                float t = Math.min(1f, st / 0.5f);
                float sm = t * t * (3 - 2 * t);
                x = jumpFX + (jumpTX - jumpFX) * sm;
                y = jumpFY + (jumpTY - jumpFY) * sm;
                jumpArc = 4f * 40f * t * (1 - t);
                pose = t < 0.5f ? CatRig.STRETCH : CatRig.SIT;
                if (t >= 1f) {
                    inBox = b;
                    b.hidden = true;
                    boxMode = BOX_IN;
                    sinkV = 0;
                    boxAct = 2;
                    boxActT = 0.9f;
                    boxDur = rr(8f, 16f);
                    rig.kickSquash(3f);
                    rig.setYawTarget(90f);
                    host.sfx(Sfx.THUD);
                    sub = 3; st = 0;
                }
                break;
            }
            case 3: { // inside
                x = b.x; y = fyB;
                rig.setYawTarget(90f);
                rig.headCam = 0.8f;
                boxActT -= dt;
                if (forceBoxWalk && st > 1.5f) { forceBoxWalk = false; boxActT = -1f; mischiefRoll = true; }
                if (boxActT < 0) {
                    float r = rnd.nextFloat();
                    boxAct = r < 0.35f ? 0 : r < 0.6f ? 1 : r < 0.72f ? 2 : r < 0.9f ? 3 : 4;
                    if (boxAct == 4 && rnd.nextFloat() > mischief) boxAct = 0;
                    if (mischiefRoll) { boxAct = 4; mischiefRoll = false; }
                    boxActT = rr(1.6f, 3.2f);
                    if (boxAct == 0 && rnd.nextFloat() < 0.25f) { host.sfx(Sfx.MRRP); bubble("мрр"); }
                    if (boxAct == 4) {
                        boxMode = BOX_WALK;
                        sub = 5; st = 0;
                        walkTo(rr(100 * dp, sw - 100 * dp), rr(sh * 0.35f, sh - 150 * dp), false);
                        break;
                    }
                }
                boxMode = boxAct == 3 ? BOX_PAWS : BOX_IN;
                switch (boxAct) {
                    case 0: sinkT = 0f; lookAround(dt); break;              // peek: head & shoulders
                    case 1: sinkT = 24f; lookAround(dt * 2f); break;        // only eyes over the rim
                    case 2: sinkT = 70f; break;                              // fully hidden
                    default: pose = CatRig.LOAF; sinkT = -41f; lookAround(dt); break; // paws over the rim
                }
                if (st > boxDur) {
                    sub = 4; st = 0;
                    float side = rnd.nextFloat() < 0.5f ? -1f : 1f;
                    jumpFX = x; jumpFY = y;
                    jumpTX = Math.max(minX(), Math.min(maxX(), b.x + side * 96f * boxU()));
                    jumpTY = clampY(fyB + 10 * dp);
                    rig.faceSide(side);
                }
                break;
            }
            case 4: { // jump out
                float t = Math.min(1f, st / 0.55f);
                float sm = t * t * (3 - 2 * t);
                x = jumpFX + (jumpTX - jumpFX) * sm;
                y = jumpFY + (jumpTY - jumpFY) * sm;
                jumpArc = 4f * 46f * t * (1 - t);
                pose = CatRig.STRETCH;
                if (t > 0.5f && inBox != null) leaveBox();
                if (t >= 1f) { rig.kickSquash(3f); idlePose = CatRig.SIT; setState(S_IDLE); }
                break;
            }
            case 5: { // walking around under the box
                pose = CatRig.STAND;
                rig.headCam = 0.3f;
                if (!moving) {
                    b.x = x;
                    b.y = y - Item.BOX_FLOOR * boxU();
                    boxMode = BOX_IN;
                    boxAct = 2;
                    boxActT = 0.8f;
                    sub = 3;
                    st = Math.max(0f, boxDur - 4f);
                }
                break;
            }
        }
        return pose;
    }

    private void leaveBox() {
        if (inBox != null) inBox.hidden = false;
        inBox = null;
        boxMode = BOX_IN;
        sinkT = 0f;
        sinkV = 0f;
        jumpArc = 0f;
    }

    private void rotSpring(float target, float w, float z, float dt) {
        int n = Math.max(1, (int) Math.ceil(dt / 0.006f));
        float h = dt / n;
        for (int i = 0; i < n; i++) {
            float a = w * w * (target - rot) - 2f * z * w * rotVel;
            rotVel += a * h;
            rot += rotVel * h;
        }
    }

    private float clampY(float v) { return Math.max(minY(), Math.min(maxY(), v)); }

    private void land() {
        mapLocal(0, 0, pt2);
        heldMode = false;
        x = Math.max(minX(), Math.min(maxX(), pt2[0]));
        y = clampY(pt2[1]);
        vx = fallVx * 0.15f;
        vy = 0;
        rot = 0;
        rotVel = 0;
        rig.kickSquash(6f);
        host.sfx(Sfx.THUD);
        dust(x, y);
        annoyed = true;
        idlePose = CatRig.STAND;
        setState(S_IDLE);
    }

    // ------------------------------------------------------------------ items

    private static final String[] NOTES = {
            "Миска пустая.\nЯ в шоке.",
            "Это теперь\nмой телефон.",
            "Ты много\nскроллишь.\nПогладь кошку.",
            "Я ничего\nне роняла.\nОно само.",
            "мяу.",
            "Сплю тут.\nНе мешать.\nНо гладить можно.",
            "Твой палец —\nмоя добыча.",
            "Кто закрыл\nдверь?!",
            "Люблю тебя.\nНаверное.\nПокорми.",
            "4:00 —\nвремя бегать.",
            "Это не я\nсъела цветок.",
            "мрррр",
            "Я главная\nв этом\nтелефоне.",
            "Хочу на ручки.\nНет, отпусти.",
            "Коробка —\nлучший\nподарок.",
    };
    private static final int[] NOTE_TINTS = {0xFFFFF1A6, 0xFFFFD1DC, 0xFFCDEBFF, 0xFFD8F5C8, 0xFFFFE0B8};
    private static final int[] YARN_TINTS = {0xFFE84A6A, 0xFF4AA3E8, 0xFF8BD650, 0xFFF2A93B, 0xFFA07BE8};

    private Item makeFetchItem() {
        Item it;
        if (fetchNote) {
            it = new Item(Item.NOTE);
            it.text = NOTES[rnd.nextInt(NOTES.length)] + "\n— " + name;
            it.tint = NOTE_TINTS[rnd.nextInt(NOTE_TINTS.length)];
            it.rot = rr(-8, 8);
        } else {
            int[] types = {Item.YARN, Item.YARN, Item.MOUSE, Item.FISH, Item.SOCK};
            it = new Item(types[rnd.nextInt(types.length)]);
            it.tint = it.type == Item.YARN ? YARN_TINTS[rnd.nextInt(YARN_TINTS.length)] : 0;
        }
        it.carried = true;
        return it;
    }

    float carriedScale() {
        if (carried == null) return 1f;
        return carried.type == Item.NOTE ? 0.34f : 0.75f;
    }

    private void dropCarried() {
        Item it = carried;
        carried = null;
        if (it == null) return;
        rig.mouthLocal(pt2);
        mapLocal(pt2[0], pt2[1], pt2);
        float fs = rig.facingSign();
        float hw = Item.wDp(it.type) * dp * 0.5f, hh = Item.hDp(it.type) * dp * 0.5f;
        it.x = Math.max(hw, Math.min(sw - hw, pt2[0] + fs * hw * 0.6f));
        it.y = Math.max(hh + 40 * dp, Math.min(sh - hh - 40 * dp, pt2[1] + hh * 0.5f));
        it.carried = false;
        it.popT = 0f;
        items.add(it);
        host.itemAdded(it);
        host.sfx(Sfx.PLOP);
        target = it;
    }

    private void updateItems(float dt) {
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            if (it.popT < 1f) {
                it.popT = Math.min(1f, it.popT + dt / 0.35f);
                float t = it.popT;
                float from = it.type == Item.NOTE ? 0.34f : 0.75f;
                if (it.type == Item.BOWL || it.type == Item.BOX) from = 0.2f;
                float back = 1f + 0.18f * (float) Math.sin(t * Math.PI);
                it.scale = (from + (1f - from) * t) * back;
                if (t >= 1f) it.scale = 1f;
            }
            if (it.dying) {
                it.dieT += dt;
                it.alpha = Math.max(0f, 1f - it.dieT / 0.35f);
                it.scale = 1f - 0.4f * it.dieT / 0.35f;
                if (it.dieT > 0.35f) { removeItem(it); continue; }
            }
            if (it == inBox && boxMode == BOX_WALK) {
                it.x = x;
                it.y = y - Item.BOX_FLOOR * boxU();
                continue;
            }
            if (it.dragging || it == inBox) continue;
            float damp = it.type == Item.YARN ? 1.2f : 3.2f;
            if (it.offscreenOk) damp *= 0.35f;
            float f = (float) Math.exp(-dt * damp);
            it.vx *= f;
            it.vy *= f;
            it.vrot *= (float) Math.exp(-dt * 2f);
            it.x += it.vx * dt;
            it.y += it.vy * dt;
            if (it.type != Item.BOX) it.rot += it.vrot * dt;
            float u = it.u > 0 ? it.u : dp;
            float hw = Item.wDp(it.type) * u * 0.5f, hh = Item.hDp(it.type) * u * 0.5f;
            if (it.offscreenOk) {
                if (it.x < -hw * 2 || it.x > sw + hw * 2 || it.y < -hh * 2 || it.y > sh + hh * 2) removeItem(it);
                else if (Math.hypot(it.vx, it.vy) < 20 * dp) it.offscreenOk = false;
            } else {
                if (it.x < hw) { it.x = hw; it.vx = Math.abs(it.vx) * 0.55f; }
                if (it.x > sw - hw) { it.x = sw - hw; it.vx = -Math.abs(it.vx) * 0.55f; }
                if (it.y < hh + 30 * dp) { it.y = hh + 30 * dp; it.vy = Math.abs(it.vy) * 0.55f; }
                if (it.y > sh - hh - 20 * dp) { it.y = sh - hh - 20 * dp; it.vy = -Math.abs(it.vy) * 0.55f; }
            }
        }
    }

    void removeItem(Item it) {
        if (it.removed) return;
        it.removed = true;
        if (it == inBox) leaveBox();
        items.remove(it);
        host.itemRemoved(it);
    }

    // ------------------------------------------------------------------ effects

    @Override
    public void onStep(float px, float py, boolean front, boolean far) {
        if (!printsOn || heldMode || !front || boxMode == BOX_WALK && inBox != null) return;
        mapLocal(px, py + (far ? -6f * Math.abs(rig.cosYaw()) : 0f), pt2);
        if (pt2[0] < 0 || pt2[0] > sw || pt2[1] < 0 || pt2[1] > sh) return;
        Print p = new Print();
        p.x = pt2[0];
        p.y = pt2[1];
        p.rot = (float) Math.toDegrees(Math.atan2(vy, vx)) + 90f;
        prints.add(p);
        if (prints.size() > 160) prints.remove(0);
    }

    private void spawnHeart() {
        mapLocal(rig.hX2, rig.hY2 - 22f, pt2);
        Fx f = new Fx();
        f.type = FX_HEART;
        f.x = pt2[0] + rr(-14, 14) * dp;
        f.y = pt2[1];
        f.vx = rr(-14, 14) * dp;
        f.vy = -rr(40, 70) * dp;
        f.life = 1.4f;
        f.size = rr(9, 14) * dp;
        f.rot = rr(-15, 15);
        fx.add(f);
    }

    private void spawnZ() {
        mapLocal(rig.hX2 + 10f, rig.hY2 - 20f, pt2);
        Fx f = new Fx();
        f.type = FX_Z;
        f.x = pt2[0];
        f.y = pt2[1];
        f.vx = 12 * dp;
        f.vy = -22 * dp;
        f.life = 2.4f;
        f.size = 12 * dp;
        f.text = "z";
        fx.add(f);
    }

    void bubble(String text) {
        for (int i = fx.size() - 1; i >= 0; i--) if (fx.get(i).type == FX_BUBBLE) fx.remove(i);
        Fx f = new Fx();
        f.type = FX_BUBBLE;
        f.text = text;
        f.life = 1.5f;
        fx.add(f);
    }

    private void dust(float px, float py) {
        for (int i = 0; i < 7; i++) {
            Fx f = new Fx();
            f.type = FX_DUST;
            f.x = px + rr(-20, 20) * dp;
            f.y = py;
            f.vx = rr(-60, 60) * dp;
            f.vy = -rr(10, 40) * dp;
            f.life = 0.6f;
            f.size = rr(4, 8) * dp;
            fx.add(f);
        }
    }

    private void updateFx(float dt) {
        for (int i = fx.size() - 1; i >= 0; i--) {
            Fx f = fx.get(i);
            f.t += dt;
            if (f.t > f.life) { fx.remove(i); continue; }
            if (f.type == FX_BUBBLE) {
                mapLocal(rig.hX2 + 6f, rig.hY2 - 30f, pt2);
                f.x = pt2[0];
                f.y = pt2[1];
            } else {
                f.x += f.vx * dt;
                f.y += f.vy * dt;
                if (f.type == FX_Z) f.vx += (float) Math.sin(f.t * 3) * 10 * dp * dt;
            }
        }
        for (int i = prints.size() - 1; i >= 0; i--) {
            Print p = prints.get(i);
            p.t += dt;
            if (p.t > 9f) prints.remove(i);
        }
    }

    boolean hasEffects() { return !fx.isEmpty() || !prints.isEmpty(); }
}
