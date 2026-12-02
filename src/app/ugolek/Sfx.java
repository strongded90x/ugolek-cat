package app.ugolek;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import java.util.Random;

/** All sounds are synthesised at start-up: formant-additive meows, a modulated-noise purr, hisses and foley. */
final class Sfx {
    static final int MEOW_SHORT = 0, MEOW_LONG = 1, MRRP = 2, MEOW_ANGRY = 3, HISS = 4, PURR = 5,
            PLOP = 6, SWAT = 7, THUD = 8, CRUNCH = 9, COUNT = 10;
    private static final int FS = 44100;

    private final AudioTrack[] tracks = new AudioTrack[COUNT];
    private final int[] lens = new int[COUNT];
    private volatile boolean ready;
    boolean enabled = true;
    private final Random rnd = new Random(7);

    void init() {
        new Thread(() -> {
            try {
                put(MEOW_SHORT, meow(0.46f, 560, 760, 500, 0.35f, false));
                put(MEOW_LONG, meow(0.86f, 500, 830, 430, 0.42f, false));
                put(MRRP, meow(0.30f, 430, 470, 720, 0.6f, true));
                put(MEOW_ANGRY, meow(0.62f, 640, 900, 560, 0.25f, false));
                put(HISS, hiss(0.75f));
                put(PURR, purr(2.4f));
                put(PLOP, plop());
                put(SWAT, swat());
                put(THUD, thud());
                put(CRUNCH, crunch());
                ready = true;
            } catch (Throwable ignored) { }
        }, "cat-sfx").start();
    }

    private void put(int id, float[] data) {
        short[] pcm = new short[data.length];
        for (int i = 0; i < data.length; i++) pcm[i] = (short) Math.max(-32767, Math.min(32767, data[i] * 32767f));
        AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(FS)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.length * 2)
                .build();
        t.write(pcm, 0, pcm.length);
        tracks[id] = t;
        lens[id] = pcm.length;
    }

    void play(int id) {
        if (!ready || !enabled || id == PURR) return;
        AudioTrack t = tracks[id];
        if (t == null) return;
        try {
            t.pause();
            t.setPlaybackHeadPosition(0);
            float rate = 1f + (rnd.nextFloat() - 0.5f) * 0.12f;
            t.setPlaybackRate((int) (FS * rate));
            t.play();
        } catch (Throwable ignored) { }
    }

    void purr(boolean on) {
        AudioTrack t = tracks[PURR];
        if (!ready || t == null) return;
        try {
            if (on && enabled) {
                t.pause();
                t.setPlaybackHeadPosition(0);
                t.setLoopPoints(0, lens[PURR], -1);
                t.play();
            } else {
                t.pause();
            }
        } catch (Throwable ignored) { }
    }

    void release() {
        for (AudioTrack t : tracks) if (t != null) t.release();
    }

    // ------------------------------------------------------------------ synthesis

    private static float g(float f, float c, float bw) {
        float d = (f - c) / bw;
        return (float) Math.exp(-0.5f * d * d);
    }

    private static float interp(float t, float[] ts, float[] vs) {
        if (t <= ts[0]) return vs[0];
        for (int i = 1; i < ts.length; i++) {
            if (t <= ts[i]) {
                float u = (t - ts[i - 1]) / (ts[i] - ts[i - 1]);
                u = u * u * (3 - 2 * u);
                return vs[i - 1] + (vs[i] - vs[i - 1]) * u;
            }
        }
        return vs[vs.length - 1];
    }

    private float[] meow(float dur, float f0a, float f0b, float f0c, float peak, boolean trill) {
        int n = (int) (dur * FS);
        float[] out = new float[n];
        int H = 26;
        double[] ph = new double[H + 1];
        float[] tF = {0f, 0.15f, 0.5f, 0.85f, 1f};
        float[] F1 = trill ? new float[]{280, 380, 600, 700, 500} : new float[]{300, 520, 880, 520, 360};
        float[] F2 = trill ? new float[]{1600, 1700, 1900, 2100, 1800} : new float[]{1900, 2250, 1550, 950, 820};
        float noise = 0;
        float max = 1e-6f;
        for (int i = 0; i < n; i++) {
            float t = i / (float) n;
            float f0;
            if (t < peak) {
                float u = t / peak;
                u = u * u * (3 - 2 * u);
                f0 = f0a + (f0b - f0a) * u;
            } else {
                float u = (t - peak) / (1 - peak);
                u = u * u * (3 - 2 * u);
                f0 = f0b + (f0c - f0b) * u;
            }
            f0 *= 1f + 0.014f * (float) Math.sin(2 * Math.PI * 5.6 * i / FS);
            float f1 = interp(t, tF, F1), f2 = interp(t, tF, F2);
            float env = Math.min(1f, t / 0.07f) * Math.min(1f, (1 - t) / 0.22f);
            env = env * env * (3 - 2 * env);
            if (trill && t < 0.45f) env *= 0.55f + 0.45f * (float) Math.abs(Math.sin(2 * Math.PI * 28 * i / FS));
            float nasal = t < 0.1f ? 0.5f + 5f * t : 1f;
            float s = 0;
            for (int h = 1; h <= H; h++) {
                float fh = h * f0;
                if (fh > FS / 2f - 800) break;
                float amp = (float) (1.0 / Math.pow(h, 0.75)) *
                        (g(fh, f1, 130) + 0.7f * g(fh, f2, 190) + 0.3f * g(fh, 3000, 300) + 0.025f);
                ph[h] += 2 * Math.PI * fh / FS;
                s += amp * (float) Math.sin(ph[h]);
            }
            noise = noise * 0.6f + (rnd.nextFloat() - 0.5f) * 0.4f;
            s = s * nasal + noise * 0.06f;
            out[i] = s * env;
            max = Math.max(max, Math.abs(out[i]));
        }
        for (int i = 0; i < n; i++) out[i] = out[i] / max * 0.8f;
        return out;
    }

    private float[] hiss(float dur) {
        int n = (int) (dur * FS);
        float[] out = new float[n];
        float prev = 0, lp = 0;
        for (int i = 0; i < n; i++) {
            float t = i / (float) n;
            float w = rnd.nextFloat() * 2 - 1;
            float hp = w - prev;
            prev = w;
            lp = lp * 0.55f + hp * 0.45f;
            float env = Math.min(1f, t / 0.04f) * (float) Math.pow(1 - t, 1.4);
            out[i] = lp * env * 0.75f;
        }
        return out;
    }

    private float[] purr(float dur) {
        int n = (int) (dur * FS);
        float[] out = new float[n];
        float a = 0, b = 0;
        double ph = 0;
        float max = 1e-6f;
        for (int i = 0; i < n; i++) {
            float t = i / (float) FS;
            float w = rnd.nextFloat() * 2 - 1;
            a = a * 0.965f + w * 0.035f;
            b = b * 0.92f + a * 0.08f;
            float rate = 25f + 2f * (float) Math.sin(t * 1.3f);
            ph += 2 * Math.PI * rate / FS;
            float pulse = (float) Math.pow(Math.abs(Math.sin(ph)), 5);
            float breath = 0.55f + 0.45f * (float) Math.sin(2 * Math.PI * t / dur * 2);
            float s = (b * 6f + 0.25f * (float) Math.sin(ph * 2)) * pulse * breath;
            out[i] = s;
            max = Math.max(max, Math.abs(s));
        }
        int fade = 600;
        for (int i = 0; i < n; i++) {
            float e = 1f;
            if (i < fade) e = i / (float) fade;
            if (i > n - fade) e = (n - i) / (float) fade;
            out[i] = out[i] / max * 0.55f * e;
        }
        return out;
    }

    private float[] plop() {
        int n = (int) (0.12f * FS);
        float[] out = new float[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            float t = i / (float) n;
            float f = 700 - 520 * t;
            ph += 2 * Math.PI * f / FS;
            out[i] = (float) Math.sin(ph) * (1 - t) * (1 - t) * 0.6f;
        }
        return out;
    }

    private float[] swat() {
        int n = (int) (0.09f * FS);
        float[] out = new float[n];
        float lp = 0;
        for (int i = 0; i < n; i++) {
            float t = i / (float) n;
            lp = lp * 0.7f + (rnd.nextFloat() * 2 - 1) * 0.3f;
            out[i] = lp * (float) Math.pow(1 - t, 2) * 0.9f;
        }
        return out;
    }

    private float[] thud() {
        int n = (int) (0.16f * FS);
        float[] out = new float[n];
        double ph = 0;
        float lp = 0;
        for (int i = 0; i < n; i++) {
            float t = i / (float) n;
            ph += 2 * Math.PI * (120 - 60 * t) / FS;
            lp = lp * 0.9f + (rnd.nextFloat() * 2 - 1) * 0.1f;
            out[i] = ((float) Math.sin(ph) * 0.8f + lp * 1.5f) * (float) Math.pow(1 - t, 3) * 0.8f;
        }
        return out;
    }

    private float[] crunch() {
        int n = (int) (0.22f * FS);
        float[] out = new float[n];
        for (int c = 0; c < 4; c++) {
            int start = (int) (rnd.nextFloat() * n * 0.7f);
            int len = (int) (0.025f * FS);
            float lp = 0;
            for (int i = 0; i < len && start + i < n; i++) {
                float t = i / (float) len;
                float w = rnd.nextFloat() * 2 - 1;
                lp = lp * 0.3f + w * 0.7f;
                out[start + i] += lp * (1 - t) * 0.45f;
            }
        }
        return out;
    }
}
