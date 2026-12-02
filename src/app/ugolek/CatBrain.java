package app.ugolek;

import java.util.Random;

/**
 * State machine of the overlay cat. Works purely with sprites from {@link SpriteRig}: it picks which
 * image to show and computes transforms (offsets, rotation, scale, mirror) from cat_rig.json.
 * Coordinates are screen px. "Base" is where the window is anchored; small offsets are applied inside it.
 */
final class CatBrain {
    interface Host {
        void sfx(int id);
        void purr(boolean on);
        void haptic(int kind);
        void spriteChanged();
        void fx(int type);
    }

    static final int IDLE_SIT = 0, WALK = 1, SLEEP = 2, STRETCH = 3, PLAY_BACK = 4, DRAGGED = 5, REACT_ANGRY = 6, PROP_HIDE = 7;
    static final String[] NAMES = {"IDLE_SIT", "WALK", "SLEEP", "STRETCH", "PLAY_BACK", "DRAGGED", "REACT_ANGRY", "PROP_HIDE"};
    static final int FX_HEART = 0, FX_Z = 1, FX_HISS = 2, FX_MEOW = 3;

    final SpriteRig rig;
    final Host host;
    final Random rnd = new Random();

    // environment
    float dp = 3f, size = 1f;
    float safeL, safeT, safeR, safeB;

    // state
    int state = IDLE_SIT;
    SpriteRig.State cfg;
    SpriteRig.Sprite sprite;
    float t, dur, time;
    SpriteRig.Sprite previous;
    float blend = 1;
    private float phase, fxTimer, popT = 1f;

    // motion (ground anchor = sprite pivot, i.e. between the paws)
    float x, y, vx, vy;
    private float tx, ty;
    boolean moving, running;
    float facing = 1f, flip = 1f;

    // drag
    float fingerX, fingerY;
    private float lastFingerX, dragVx, rotVel;

    // render outputs
    boolean hang;
    float baseX, baseY;   // window anchor point on screen
    float offX, offY;     // extra offset drawn inside the window
    float rot, sx = 1f, sy = 1f, tailAngle;
    float pnx, pny, w, h;

    CatBrain(SpriteRig rig, Host host) {
        this.rig = rig;
        this.host = host;
    }

    void setEnv(float dp, float size, float l, float t, float r, float b) {
        this.dp = dp;
        this.size = size;
        safeL = l; safeT = t; safeR = r; safeB = b;
        measure();
    }

    void spawn() {
        x = (safeL + safeR) * 0.5f;
        y = safeT + (safeB - safeT) * 0.62f;
        go(IDLE_SIT);
        update(0.016f); // compute anchor/pivot outputs before the first layout
        host.sfx(Sfx.MEOW_SHORT);
        host.fx(FX_MEOW);
    }

    private float rr(float a, float b) { return a + (b - a) * rnd.nextFloat(); }

    private float cf(String key, float def) { return cfg == null ? def : cfg.f(key, def); }

    private void measure() {
        if (sprite == null) return;
        h = rig.heightPx(sprite, dp, size);
        w = rig.widthPx(sprite, dp, size);
    }

    void setSprite(String key) {
        SpriteRig.Sprite s = rig.sprite(key);
        if (s == null) s = rig.sprite("sit_front");
        if (s == null && !rig.sprites.isEmpty()) s = rig.sprites.values().iterator().next();
        if (s != sprite) {
            previous = sprite;
            blend = previous == null ? 1 : 0;
            sprite = s;
            if (s.gait != null) s.gait.reset();
            popT = 0f;
            measure();
            host.spriteChanged();
        }
    }

    /** A state is usable unless all of its sprites are optional and missing. */
    private boolean available(int s) {
        if (s == DRAGGED || (s==PROP_HIDE && (!autoBox || time-lastBox<24))) return false;
        SpriteRig.State c = rig.state(NAMES[s]);
        if (c == null) return false;
        String[] list = c.spriteList();
        if (list.length == 0) return true;
        for (String k : list) {
            SpriteRig.Sprite sp = rig.sprite(k);
            if (sp != null && (sp.present() || !sp.optional)) return true;
        }
        return false;
    }

    private String pickSprite(SpriteRig.State c) {
        String[] list = c.spriteList();
        if (list.length == 0) return null;
        int present = 0;
        for (String k : list) if (rig.has(k)) present++;
        if (present == 0) {
            for (String k : list) { SpriteRig.Sprite sp = rig.sprite(k); if (sp != null && !sp.optional) return k; }
            return list[0];
        }
        int pick = rnd.nextInt(present);
        for (String k : list) if (rig.has(k) && pick-- == 0) return k;
        return list[0];
    }

    final Tracks tracks=new Tracks();
    final CatScene scene=new CatScene();
    int dirtySteps;
    boolean allowPrints=true, autoOutside=true, autoBox=true;
    float curiosity=.5f, lastTrip=-30, lastBox=-20, lastPet=-30;
    void go(int s) {
        scene.stop();
        if(s==PROP_HIDE){ scene.box(this); return; }
        if (state == PLAY_BACK && s != PLAY_BACK) host.purr(false);
        state = s;
        t = 0f;
        fxTimer = 0f;
        cfg = rig.state(NAMES[s]);
        dur = cfg == null ? 3f : rr(cfg.min("duration", 3), cfg.max("duration", 3));
        hang = s == DRAGGED;
        rot = (s == DRAGGED) ? rot : 0f;
        if (s != WALK) moving = false;
        if (cfg != null) setSprite(pickSprite(cfg));
        switch (s) {
            case WALK:
                pickTarget();
                break;
            case PLAY_BACK:
                host.purr(true);
                host.sfx(Sfx.MRRP);
                break;
            case REACT_ANGRY:
                host.sfx(Sfx.HISS);
                host.haptic(1);
                host.fx(FX_HISS);
                break;
            case STRETCH:
                if (rnd.nextFloat() < 0.4f) host.sfx(Sfx.MRRP);
                break;
        }
    }

    private void next() {
        if (autoOutside && state==IDLE_SIT && time-lastTrip>35 && rnd.nextFloat()<.12f+.30f*curiosity) {scene.outside(this);return;}
        if(state==WALK && dirtySteps>0 && rnd.nextFloat()<.40f){go(STRETCH);return;}
        if (cfg == null || cfg.nextKeys.length == 0) { go(IDLE_SIT); return; }
        float sum = 0;
        float[] w2 = new float[cfg.nextKeys.length];
        for (int i = 0; i < w2.length; i++) {
            int s = index(cfg.nextKeys[i]);
            w2[i] = (s >= 0 && available(s)) ? cfg.nextW[i] : 0f;
            if(s==PROP_HIDE) w2[i]*=.5f+2*curiosity;
            if(s==SLEEP && time-lastPet<18) w2[i]*=2;
            sum += w2[i];
        }
        if (sum <= 0) { go(IDLE_SIT); return; }
        float r = rnd.nextFloat() * sum;
        for (int i = 0; i < w2.length; i++) {
            if (r < w2[i]) { go(index(cfg.nextKeys[i])); return; }
            r -= w2[i];
        }
        go(IDLE_SIT);
    }

    private static int index(String name) {
        for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return i;
        return -1;
    }

    private void pickTarget() {
        SpriteRig.Sprite ws = rig.sprite(cfg != null ? cfg.s("sprite") : null);
        float hw = ws != null ? rig.widthPx(ws, dp, size) : 100 * dp;
        float hh = ws != null ? rig.heightPx(ws, dp, size) : 100 * dp;
        float l = safeL + hw * 0.6f, r = safeR - hw * 0.6f;
        float tp = safeT + hh * 1.05f, b = safeB - hh * 0.06f;
        tx = r > l ? rr(l, r) : (safeL + safeR) / 2f;
        ty = b > tp ? rr(tp, b) : (safeT + safeB) / 2f;
        moving = true;
    }

    // ------------------------------------------------------------------ input

    void tap() {
        if (state == DRAGGED) return;
        if (state == SLEEP) { go(STRETCH); return; }
        if (state == PLAY_BACK) { dur = t + 2f; host.fx(FX_HEART); return; }
        lastPet=time;
        go(PLAY_BACK);
    }

    void grab(float fx, float fy) {
        fingerX = lastFingerX = fx;
        fingerY = fy;
        dragVx = 0f;
        rotVel = 0f;
        rot = 0f;
        go(DRAGGED);
        host.sfx(Sfx.MEOW_ANGRY);
        host.haptic(1);
    }

    void drag(float fx, float fy) {
        fingerX = fx;
        fingerY = fy;
    }

    void release() {
        if (state != DRAGGED || sprite == null) return;
        // put the cat down so that its paws land where the hanging sprite's pivot was
        float fs = flip >= 0 ? 1f : -1f;
        x = fingerX + (sprite.pivotX - sprite.grabX) * w * fs;
        y = fingerY + (sprite.pivotY - sprite.grabY) * h;
        rot = 0f;
        go(REACT_ANGRY);
    }

    void shake() {
        if (state == DRAGGED || state == REACT_ANGRY) return;
        go(REACT_ANGRY);
    }

    void call() {
        if (state == DRAGGED) return;
        go(WALK);
        tx = (safeL + safeR) * 0.5f;
        ty = safeT + (safeB - safeT) * 0.62f;
        running = true;
    }

    // ------------------------------------------------------------------ update

    void update(float dt) {
        if (dt > 0.05f) dt = 0.05f;
        blend = Math.min(1, blend + dt / (state == WALK ? .24f : .42f));
        time += dt;
        t += dt;
        float popDur = rig.motion("swapPopDuration", 0.16f);
        popT = Math.min(1f, popT + dt / Math.max(0.01f, popDur));
        offX = 0f; offY = 0f; sx = 1f; sy = 1f;
        float twoPi = (float) (Math.PI * 2);

        if(scene.active()) scene.update(this,dt);
        else switch (state) {
            case IDLE_SIT: {
                breathe(cf("breathAmp", 0.018f), cf("breathPeriod", 3.2f));
                if (t > dur) next();
                break;
            }
            case SLEEP: {
                breathe(cf("breathAmp", 0.035f), cf("breathPeriod", 4.5f));
                fxTimer -= dt;
                if (fxTimer < 0 && t > 1f) { fxTimer = 1.8f; host.fx(FX_Z); }
                if (t > dur) next();
                break;
            }
            case STRETCH: {
                float k = (float) Math.sin(Math.PI * Math.min(1f, t / dur));
                sx = 1f + (cf("stretchX", 1.05f) - 1f) * k;
                sy = 1f + (cf("stretchY", 1.1f) - 1f) * k;
                if (t > dur) next();
                break;
            }
            case PLAY_BACK: {
                float hz = cf("wiggleHz", 2.2f);
                rot = cf("wiggleDeg", 6f) * (float) Math.sin(twoPi * hz * t);
                offY = -cf("hopDp", 5f) * dp * size * Math.abs((float) Math.sin(twoPi * hz * t));
                fxTimer -= dt;
                if (fxTimer < 0) { fxTimer = 0.35f; host.fx(FX_HEART); }
                if (t > dur) { rot = 0f; next(); }
                break;
            }
            case REACT_ANGRY: {
                float decay = Math.max(0f, 1f - t / dur);
                offX = cf("shakeAmpDp", 3f) * dp * size * (float) Math.sin(twoPi * cf("shakeHz", 16f) * t) * decay;
                float pop = cf("popScale", 1.07f);
                float pk = Math.max(0f, 1f - t / 0.25f);
                sx = sy = 1f + (pop - 1f) * pk;
                if (t > dur) next();
                break;
            }
            case PROP_HIDE: {
                float period = cf("peekPeriod", 2.6f);
                offY = cf("peekAmpDp", 5f) * dp * size * (0.5f - 0.5f * (float) Math.cos(twoPi * t / period));
                if (t > dur) next();
                break;
            }
            case WALK: {
                walk(dt);
                break;
            }
            case DRAGGED: {
                float inst = (fingerX - lastFingerX) / Math.max(dt, 1e-3f);
                lastFingerX = fingerX;
                dragVx += (inst - dragVx) * (1f - (float) Math.exp(-dt * 12f));
                float maxT = cf("maxTiltDeg", 35f);
                float target = Math.max(-maxT, Math.min(maxT, -dragVx / dp * cf("tiltPerSpeed", 0.035f)));
                float wS = cf("tiltStiffness", 8f), z = cf("tiltDamping", 0.25f);
                int n = Math.max(1, (int) Math.ceil(dt / 0.006f));
                float hstep = dt / n;
                for (int i = 0; i < n; i++) {
                    float a = wS * wS * (target - rot) - 2f * z * wS * rotVel;
                    rotVel += a * hstep;
                    rot += rotVel * hstep;
                }
                break;
            }
        }

        // smooth horizontal mirror (passes through 0 instead of snapping)
        float flipRate = 2f / Math.max(0.02f, rig.motion("flipDuration", 0.16f));
        if (flip < facing) flip = Math.min(facing, flip + flipRate * dt);
        else if (flip > facing) flip = Math.max(facing, flip - flipRate * dt);

        // tail layer sway
        tailAngle = rig.tailSwing * (float) Math.sin(twoPi * time / Math.max(0.2f, rig.tailPeriod));

        if (state != DRAGGED && !scene.crossing()) clampToSafe();

        // render outputs
        if (sprite != null) {
            float pop = rig.motion("swapPop", 0.92f);
            float ps = pop + (1f - pop) * smooth(popT);
            sx *= ps;
            sy *= ps;
            if (hang) { pnx = sprite.grabX; pny = sprite.grabY; baseX = fingerX; baseY = fingerY; }
            else { pnx = sprite.pivotX; pny = sprite.pivotY; baseX = x; baseY = y; }
        }
    }

    private void breathe(float amp, float period) {
        float b = (float) Math.sin(2 * Math.PI * time / Math.max(0.2f, period));
        sy = 1f + amp * b;
        sx = 1f - amp * 0.5f * b;
    }

    void target(float destX,float destY){tx=destX;ty=destY;moving=true;}
    void walk(float dt) {
        float startX=x,startY=y;
        float speed = (running ? rig.motion("runSpeedDp", 220f) : rig.motion("walkSpeedDp", 70f)) * dp * size;
        if(scene.boxVisible()) speed*=.62f;
        if (moving) {
            float dx = tx - x, dy = ty - y;
            float d = (float) Math.hypot(dx, dy);
            if (d < 3f * dp && Math.hypot(vx, vy) < 25f * dp) {
                moving = false;
                running = false;
            } else {
                float desired = speed * Math.min(1f, d / (speed * 0.4f + 1e-3f));
                float a = 1f - (float) Math.exp(-dt * rig.motion("accel", 4f));
                vx += (dx / Math.max(d, 1e-3f) * desired - vx) * a;
                vy += (dy / Math.max(d, 1e-3f) * desired - vy) * a;
            }
        }
        if (!moving) {
            float a = 1f - (float) Math.exp(-dt * 8f);
            vx -= vx * a;
            vy -= vy * a;
        }
        x += vx * dt;
        y += vy * dt;
        float sp = (float) Math.hypot(vx, vy);
        if (Math.abs(vx) > 8f * dp) facing = Math.signum(vx);
        // side or front sprite depending on the direction of travel
        String side = cfg != null ? cfg.s("sprite") : null, front = cfg != null ? cfg.s("frontSprite") : null;
        float ratio = cf("frontWhenVerticalRatio", 1.4f);
        boolean turning = Math.abs(flip) < .75f;
        boolean vertical = Math.abs(vy) > Math.abs(vx) * (sprite!=null && !sprite.key.equals("walk_side") ? ratio*.77f : ratio);
        boolean approaching = vertical && sp > 3f*dp;
        if(approaching && vy<0 && rig.has("walk_back")) front="walk_back";
        boolean useFront = rig.has(front) && (turning || approaching);
        setSprite(useFront ? front : side);
        // step bounce and slight sway, proportional to speed
        float k = Math.min(1f, sp / Math.max(1f, rig.motion("walkSpeedDp", 70f) * dp * size));
        if (!scene.crossing()) clampToSafe();
        float mx=x-startX,my=y-startY;
        phase=(phase+(float)Math.hypot(mx,my)/Math.max(1f,h*Gait.STRIDE))%1f;
        if(sprite!=null && sprite.gait!=null){
            sprite.gait.phase=phase;
            sprite.gait.contacts(this,dt,mx,my);
        }
        offY = -cf("bobAmpDp", 2.5f) * dp * size * Math.abs((float) Math.sin(Math.PI * phase)) * k;
        rot = cf("swayDeg", 1.8f) * (float) Math.sin(Math.PI * phase) * k;
        if (sprite != null && sprite.gait != null) { offY = 0; rot = 0; }
        if (!moving && sp < 6f * dp) { rot = 0f; if(!scene.active()) next(); }
    }

    private void clampToSafe() {
        if (sprite == null) return;
        float fs = flip >= 0 ? 1f : -1f;
        float pxn = fs > 0 ? sprite.pivotX : 1f - sprite.pivotX;
        float left = x - pxn * w, right = left + w, top = y - sprite.pivotY * h, bottom = top + h;
        if (left < safeL) x += safeL - left;
        if (right > safeR) x -= right - safeR;
        if (top < safeT) y += safeT - top;
        if (bottom > safeB) y -= bottom - safeB;
    }

    /** Top-centre of the sprite on screen (for hearts / Zzz / speech bubbles). */
    float headX() {
        float fs = flip >= 0 ? 1f : -1f;
        return baseX + offX + (0.5f - pnx) * w * fs;
    }

    float headY() { return baseY + offY - pny * h * sy; }

    private static float smooth(float v) { v = Math.max(0f, Math.min(1f, v)); return v * v * (3 - 2 * v); }
}
