package com.symmetrylabs.shows.mikey;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;

/**
 * Shared helpers for the regular-season looks: Current, Springs, Moonlight,
 * HornCall, Rapids and Accent. Not a pattern, so it does not show up in SL.
 *
 * Works out, once per model, where every LED sits along the alley
 * (0 = south end, 1 = north end) and what kind of fixture it belongs to.
 */
final class FlowKit {

    /** A strip with this many LEDs is a string. Same test as Sweep, Volley and Droplet. */
    private static final int STRING_MIN_POINTS = 20;
    /** Bars closer to the middle than this (cm) are unused spares. Same test as Sweep and Volley. */
    private static final float SIDE_SPLIT = 100;

    /** One LED as the looks see it. */
    static final class Px {
        final int index;       // index into colors[]
        final float s;         // position along the alley: 0 south .. 1 north
        final float side;      // across the alley: -1 west .. 1 east
        final boolean string;  // string light
        final boolean spot;    // single-LED spotlight
        final boolean unused;  // spare bar in the middle: always dark
        final float seed;      // fixed random number 0..1, different for every LED

        Px(int index, float s, float side, boolean string, boolean spot, boolean unused) {
            this.index = index;
            this.s = s;
            this.side = side;
            this.string = string;
            this.spot = spot;
            this.unused = unused;
            this.seed = hash(index * 7 + 3);
        }
    }

    final StripsModel<Strip> model;
    final Px[] px;
    private final String summary;

    FlowKit(StripsModel<Strip> model) {
        this.model = model;
        float length = Math.max(1, model.yMax - model.yMin);
        float xMid = (model.xMin + model.xMax) / 2, xHalf = Math.max(1, (model.xMax - model.xMin) / 2);

        List<Px> list = new ArrayList<>();
        int strings = 0, bars = 0, spots = 0;
        for (Strip strip : model.getStrips()) {
            int n = strip.points.length;
            if (n == 0) continue;
            boolean string = n >= STRING_MIN_POINTS;
            boolean spot = n == 1;
            boolean unused = !string && !spot && Math.abs(strip.cx) < SIDE_SPLIT;
            if (string) strings++;
            else if (spot) spots++;
            else if (!unused) bars++;
            for (LXPoint p : strip.points) {
                list.add(new Px(p.index, (p.y - model.yMin) / length, (p.x - xMid) / xHalf, string, spot, unused));
            }
        }
        px = list.toArray(new Px[0]);
        summary = strings + " strings, " + bars + " bars, " + spots + " spots";
    }

    /** Shown at the bottom of the SL window while a look is active. */
    String caption() {
        return summary;
    }

    /**
     * Final brightness of one LED. Bars and spots keep the floor. Strings only
     * show the light itself, so they never glow as a solid outline.
     */
    static float light(Px p, float level, float floor, float strings) {
        if (p.unused) return 0;
        return p.string ? level * strings : lerp(floor, 1, level);
    }

    // ---- one-shot triggers ----

    /**
     * Collects trigger presses until the next frame. A press that waited
     * longer than 0.3 s (the channel was off) is thrown away, so it can't go
     * off late when the channel comes back on.
     */
    static final class Shots<T> {
        private static final long MAX_WAIT_NANOS = 300_000_000L;

        private static final class Entry<T> {
            final T shot;
            final long at = System.nanoTime();
            Entry(T shot) { this.shot = shot; }
        }

        private final ConcurrentLinkedQueue<Entry<T>> waiting = new ConcurrentLinkedQueue<>();

        void fire(T shot) {
            waiting.add(new Entry<>(shot));
        }

        /** Moves waiting shots into active, dropping the oldest ones past max. */
        void drainTo(List<T> active, int max) {
            Entry<T> e;
            while ((e = waiting.poll()) != null) {
                if (System.nanoTime() - e.at < MAX_WAIT_NANOS) active.add(e.shot);
            }
            while (active.size() > max) active.remove(0);
        }
    }

    // ---- maths ----

    /** Frame length in seconds, capped so a hiccup can't make a look jump. */
    static float seconds(double deltaMs) {
        return (float) Math.min(100, Math.max(0, deltaMs)) / 1000f;
    }

    static float clamp(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    static float lerp(float a, float b, float k) {
        return a + (b - a) * k;
    }

    static float smooth(float v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }

    /** Soft bump: 1 at d = 0, about 0.01 at d = width. */
    static float bump(float d, float width) {
        float k = d / Math.max(1e-4f, width);
        return (float) Math.exp(-4.5f * k * k);
    }

    /** Adds two light levels without ever passing 1. */
    static float screen(float a, float b) {
        return 1 - (1 - a) * (1 - b);
    }

    /** Rises over rise seconds, holds, then fades over fade seconds. Soft at both ends. */
    static float envelope(float age, float rise, float hold, float fade) {
        if (age <= 0) return 0;
        if (age < rise) return smooth(age / rise);
        age -= rise + hold;
        if (age <= 0) return 1;
        float k = 1 - clamp(age / fade);
        return k * k * (3 - 2 * k);
    }

    /** Moves v toward target; attack and release are time constants in seconds. */
    static float glide(float v, float target, float dt, float attack, float release) {
        float tau = target > v ? attack : release;
        return v + (target - v) * (1 - (float) Math.exp(-dt / Math.max(1e-3f, tau)));
    }

    /** Repeatable random number 0..1. */
    static float hash(int n) {
        n = (n ^ 61) ^ (n >>> 16);
        n *= 9;
        n ^= n >>> 4;
        n *= 0x27d4eb2d;
        n ^= n >>> 15;
        return (n & 0xffffff) / (float) 0x1000000;
    }

    /** Smooth 2D noise, 0..1. */
    static float noise(double x, double y) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
        float fx = smooth((float) (x - xi)), fy = smooth((float) (y - yi));
        return lerp(lerp(cell(xi, yi), cell(xi + 1, yi), fx),
                    lerp(cell(xi, yi + 1), cell(xi + 1, yi + 1), fx), fy);
    }

    private static float cell(int x, int y) {
        return hash(x * 374761393 + y * 668265263);
    }

    /** Colour from hue in degrees (any number, it wraps), saturation 0..1 and level 0..1. */
    static int color(float hue, float sat, float level) {
        hue %= 360;
        if (hue < 0) hue += 360;
        return LXColor.hsb(hue, 100 * clamp(sat), 100 * clamp(level));
    }
}
