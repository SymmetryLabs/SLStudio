package com.symmetrylabs.shows.mikey;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;

/**
 * Sweep: Volley's "chorus" on its own, fired on cue.
 *
 * A wave of light ripples out from one point along the alley across both
 * walls of bars, with the river strings sparking as it passes. Nothing is lit
 * between sweeps, so the channel can sit at full and only shows when fired.
 *
 * Fire it from Vezer (/lx/channel/N/pattern/1/Fire, 0 then 100) on a big
 * moment, or set Every to fire it on a timer for ambient loops.
 */
public class Sweep extends SLPattern<StripsModel<Strip>> {

    public final BooleanParameter fire = new BooleanParameter("Fire", false)
        .setDescription("Starts a sweep (fires when switched on)");
    public final CompoundParameter origin = new CompoundParameter("Origin", 0.5, 0, 1)
        .setDescription("Where the sweep starts along the alley: 0 south end, 1 north end");
    public final CompoundParameter speed = new CompoundParameter("Speed", 1500, 300, 5000)
        .setDescription("How fast the wave travels, in cm per second");
    public final CompoundParameter decay = new CompoundParameter("Decay", 0.9, 0.15, 4)
        .setDescription("Seconds each bar glows after the wave passes");
    public final CompoundParameter hue = new CompoundParameter("Hue", 45, 0, 360)
        .setDescription("Colour of the sweep (45 = Volley's yellow)");
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.85, 0, 1);
    public final CompoundParameter strings = new CompoundParameter("Strings", 0.37, 0, 1)
        .setDescription("Brightness of the sparks the wave throws onto the strings");
    public final CompoundParameter every = new CompoundParameter("Every", 0, 0, 120)
        .setDescription("Fire automatically every N seconds (0 = only when fired)");
    public final BooleanParameter ends = new BooleanParameter("Ends", false)
        .setDescription("On: start at both ends at once and meet in the middle (Origin is ignored)");

    private static final int STRING_MIN_POINTS = 20;
    private static final double SIDE_SPLIT = 100;     // cm
    private static final double SPARK_RANGE = 350;    // cm: string sparks around a hit

    private static class Bar {
        int[] points;
        double y;
        double age = 99;
        double hue;
        int travel = 1;
    }

    private static class Hit {
        double time;
        int side;         // 0 west, 1 east, 2 strings
        int bar;
        double y;
        double hue;
        int travel;
    }

    private final List<List<Bar>> sides = new ArrayList<>();
    private int[] stringIdx = new int[0];
    private double[] stringY = new double[0];
    private double[] sparkAge = new double[0];
    private double[] sparkHue = new double[0];
    private int builtFor = -1;

    private final List<Hit> pending = new ArrayList<>();
    private double t = 0;
    private double lastAuto = 0;
    private boolean fireRequested = false;

    public Sweep(LX lx) {
        super(lx);
        addParameter(fire);
        addParameter(origin);
        addParameter(speed);
        addParameter(decay);
        addParameter(hue);
        addParameter(sat);
        addParameter(strings);
        addParameter(every);
        addParameter(ends);
        fire.addListener(p -> {
            if (fire.isOn()) fireRequested = true;
        });
    }

    private static double hash(int i) {
        long h = i * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 31);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 29);
        return (h & 0xFFFFFF) / (double) 0xFFFFFF;
    }

    private void build() {
        sides.clear();
        sides.add(new ArrayList<>());
        sides.add(new ArrayList<>());
        List<Integer> si = new ArrayList<>();
        List<Double> sy = new ArrayList<>();
        for (Strip strip : model.getStrips()) {
            int n = strip.points.length;
            if (n >= STRING_MIN_POINTS) {
                for (LXVector v : getVectors(strip.points)) {
                    si.add(v.index);
                    sy.add((double) v.y);
                }
                continue;
            }
            if (n < 2) continue;   // spots stay dark
            double xs = 0, ys = 0;
            int[] pts = new int[n];
            int k = 0;
            for (LXVector v : getVectors(strip.points)) {
                pts[k++] = v.index;
                xs += v.x;
                ys += v.y;
            }
            double x = xs / n;
            if (Math.abs(x) < SIDE_SPLIT) continue;   // unused dummy bars in the middle
            Bar b = new Bar();
            b.points = pts;
            b.y = ys / n;
            sides.get(x < 0 ? 0 : 1).add(b);
        }
        for (List<Bar> l : sides) l.sort(Comparator.comparingDouble(b -> b.y));
        stringIdx = new int[si.size()];
        stringY = new double[si.size()];
        sparkAge = new double[si.size()];
        sparkHue = new double[si.size()];
        for (int i = 0; i < si.size(); i++) {
            stringIdx[i] = si.get(i);
            stringY[i] = sy.get(i);
            sparkAge[i] = 99;
        }
        builtFor = colors.length;
    }

    private boolean stringsNear(double y) {
        for (double s : stringY) if (Math.abs(s - y) < SPARK_RANGE) return true;
        return false;
    }

    private void addHit(double time, int side, int bar, double y, double h, int travel) {
        Hit hit = new Hit();
        hit.time = time;
        hit.side = side;
        hit.bar = bar;
        hit.y = y;
        hit.hue = h;
        hit.travel = travel;
        pending.add(hit);
    }

    /** Same ripple as Volley's chorus, starting now from the Origin point, or from both ends. */
    private void startSweep() {
        final double middle = (model.yMin + model.yMax) / 2;
        final boolean both = ends.isOn();
        final double from = model.yMin + origin.getValue() * (model.yMax - model.yMin);
        double h = hue.getValue();
        double spd = speed.getValue();
        for (int s = 0; s < 2; s++) {
            List<Bar> l = sides.get(s);
            for (int i = 0; i < l.size(); i++) {
                double startY = both ? (l.get(i).y < middle ? model.yMin : model.yMax) : from;
                double d = Math.abs(l.get(i).y - startY);
                addHit(t + d / spd, s, i, l.get(i).y, h, l.get(i).y > startY ? 1 : -1);
            }
        }
        if (stringY.length > 0) {
            for (double y = model.yMin; y <= model.yMax; y += 200) {
                double startY = both ? (y < middle ? model.yMin : model.yMax) : from;
                if (stringsNear(y)) addHit(t + Math.abs(y - startY) / spd, 2, -1, y, h, 1);
            }
        }
    }

    @Override
    public void run(double deltaMs) {
        double dt = Math.min(0.1, deltaMs / 1000.0);
        t += dt;
        if (builtFor != colors.length) build();

        if (fireRequested) {
            fireRequested = false;
            startSweep();
            lastAuto = t;
        }
        double ev = every.getValue();
        if (ev > 0.5 && t - lastAuto >= ev) {
            startSweep();
            lastAuto = t;
        }

        for (List<Bar> l : sides) for (Bar b : l) b.age += dt;
        for (int i = 0; i < sparkAge.length; i++) sparkAge[i] += dt;

        for (int i = pending.size() - 1; i >= 0; i--) {
            Hit hit = pending.get(i);
            if (hit.time > t) continue;
            pending.remove(i);
            if (hit.side < 2) {
                List<Bar> l = sides.get(hit.side);
                if (hit.bar >= 0 && hit.bar < l.size()) {
                    Bar b = l.get(hit.bar);
                    b.age = 0;
                    b.hue = hit.hue;
                    b.travel = hit.travel;
                }
            }
            for (int k = 0; k < stringY.length; k++) {
                double d = Math.abs(stringY[k] - hit.y);
                double chance = hit.side == 2 ? 0.55 : 0.25;
                if (d < SPARK_RANGE * (hit.side == 2 ? 0.6 : 1)
                    && hash(stringIdx[k] * 13 + (int) (hit.time * 10)) < chance * (1 - d / SPARK_RANGE)) {
                    sparkAge[k] = -0.12 * hash(stringIdx[k] + 77) * (d / SPARK_RANGE);
                    sparkHue[k] = hit.hue;
                }
            }
        }

        final double dc = decay.getValue();
        final double s = sat.getValue() * 100;
        final double strLvl = strings.getValue();

        for (int i = 0; i < colors.length; i++) colors[i] = LXColor.BLACK;

        for (List<Bar> l : sides) {
            for (Bar b : l) {
                if (b.age > dc * 8) continue;   // long faded: leave black
                int n = b.points.length;
                for (int k = 0; k < n; k++) {
                    int pos = b.travel > 0 ? k : n - 1 - k;
                    double age = b.age - pos * 0.035;
                    double v = 0;
                    if (age >= 0) {
                        v = Math.min(1, age / 0.04) * Math.exp(-age / dc);
                    }
                    colors[b.points[k]] = LXColor.hsb(((b.hue % 360) + 360) % 360,
                        s * (1 - 0.35 * v * v), Math.min(1, v) * 100);
                }
            }
        }

        for (int k = 0; k < stringIdx.length; k++) {
            double age = sparkAge[k];
            double v = 0;
            if (age >= 0) v = Math.min(1, age / 0.03) * Math.exp(-age / (dc * 0.6));
            colors[stringIdx[k]] = LXColor.hsb(((sparkHue[k] % 360) + 360) % 360,
                s * 0.8, Math.min(1, v * strLvl) * 100);
        }
    }
}
