package com.symmetrylabs.shows.mikey;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.transform.LXVector;

/**
 * Volley: the two walls of the alley talk to each other.
 *
 * One wall plays a short motif, a few bars lighting one after another, and
 * the opposite wall answers with the same rhythm in its own colour. The
 * conversation wanders up and down the alley, motif by motif. Where there is no
 * opposite wall (the north section only has west bars) the river strings
 * answer instead, and failing that the same wall echoes itself further along.
 * Every so often both walls join in a chorus: a ripple of hits spreading from
 * where the conversation is to the whole alley.
 *
 * Built around the DMX bars as individual instruments, with the strings
 * catching sparks from each hit.
 */
public class Volley extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter beat = new CompoundParameter("Beat", 0.35, 0.1, 1.5)
        .setDescription("Seconds between hits in a motif");
    public final CompoundParameter gap = new CompoundParameter("Gap", 0.5, 0.1, 3)
        .setDescription("Pause before the other wall answers");
    public final CompoundParameter rest = new CompoundParameter("Rest", 2.5, 0.3, 15)
        .setDescription("Pause between exchanges");
    public final DiscreteParameter motif = new DiscreteParameter("Motif", 3, 1, 6)
        .setDescription("Longest motif, in hits");
    public final CompoundParameter decay = new CompoundParameter("Decay", 0.9, 0.15, 4)
        .setDescription("Seconds a hit glows for");
    public final CompoundParameter chorus = new CompoundParameter("Chorus", 0.12, 0, 1)
        .setDescription("Chance an exchange ends with both walls rippling together");
    public final CompoundParameter callHue = new CompoundParameter("CallHue", 195, 0, 360);
    public final CompoundParameter answerHue = new CompoundParameter("AnsHue", 320, 0, 360);
    public final CompoundParameter chorusHue = new CompoundParameter("ChoHue", 45, 0, 360);
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.85, 0, 1);
    public final CompoundParameter floor = new CompoundParameter("Floor", 0.06, 0, 0.4)
        .setDescription("Glow of bars between hits");
    public final CompoundParameter strings = new CompoundParameter("Strings", 0.7, 0, 1)
        .setDescription("Brightness of the sparks hits throw onto the strings");

    private static final int STRING_MIN_POINTS = 20;
    private static final double SIDE_SPLIT = 100;     // cm
    private static final double ANSWER_RANGE = 600;   // cm: furthest an answer can be
    private static final double SPARK_RANGE = 350;    // cm: string sparks around a hit

    private static class Bar {
        int[] points;
        double y;
        double age = 99;
        double hue;
        int travel = 1;   // direction the light runs across the bar's pixels
    }

    private static class Hit {
        double time;
        int side;         // 0 west, 1 east, 2 strings
        int bar;          // bar index on that side, or -1 for strings
        double y;         // cm, for string sparks
        double hue;
        int travel;
    }

    private final List<List<Bar>> sides = new ArrayList<>();
    private int[] stringIdx;
    private double[] stringY;
    private double[] sparkAge;
    private double[] sparkHue;
    private int builtFor = -1;

    private final List<Hit> pending = new ArrayList<>();
    private final Random rnd = new Random();
    private double t = 0;
    private double nextPhrase = 1;
    private int caller = 0;
    private double convY = -1;    // cm
    private int dir = 1;

    public Volley(LX lx) {
        super(lx);
        addParameter(beat);
        addParameter(gap);
        addParameter(rest);
        addParameter(motif);
        addParameter(decay);
        addParameter(chorus);
        addParameter(callHue);
        addParameter(answerHue);
        addParameter(chorusHue);
        addParameter(sat);
        addParameter(floor);
        addParameter(strings);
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
            if (n < 2) continue;   // spots: handled as floor glow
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
        if (sides.get(0).isEmpty() && !sides.get(1).isEmpty()) caller = 1;
        builtFor = colors.length;
    }

    private int nearest(List<Bar> bars, double y) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < bars.size(); i++) {
            double d = Math.abs(bars.get(i).y - y);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return best;
    }

    private boolean stringsNear(double y) {
        for (double sy : stringY) if (Math.abs(sy - y) < SPARK_RANGE) return true;
        return false;
    }

    private void addHit(double time, int side, int bar, double y, double hue, int travel) {
        Hit h = new Hit();
        h.time = time;
        h.side = side;
        h.bar = bar;
        h.y = y;
        h.hue = hue;
        h.travel = travel;
        pending.add(h);
    }

    private void schedulePhrase() {
        List<Bar> callBars = sides.get(caller);
        if (callBars.isEmpty()) {
            caller = 1 - caller;
            callBars = sides.get(caller);
            if (callBars.isEmpty()) return;
        }
        if (convY < 0) convY = callBars.get(rnd.nextInt(callBars.size())).y;

        final double bt = beat.getValue();
        int n = 1 + rnd.nextInt(motif.getValuei());
        // Slight swing: some motifs have an uneven rhythm
        double[] offs = new double[n];
        boolean swing = n > 2 && rnd.nextDouble() < 0.4;
        for (int k = 0; k < n; k++) {
            offs[k] = k * bt + (swing && k % 2 == 1 ? bt * 0.35 : 0);
        }

        int a = nearest(callBars, convY);
        if (a + dir * (n - 1) < 0 || a + dir * (n - 1) >= callBars.size()) dir = -dir;
        double hc = callHue.getValue();
        int last = a;
        for (int k = 0; k < n; k++) {
            int bi = a + dir * k;
            if (bi < 0 || bi >= callBars.size()) break;
            last = bi;
            addHit(t + offs[k], caller, bi, callBars.get(bi).y, hc, dir);
        }
        double lastY = callBars.get(last).y;
        double answerStart = t + offs[n - 1] + gap.getValue();

        // The answer: opposite wall, else the strings, else an echo on this wall
        int other = 1 - caller;
        List<Bar> ansBars = sides.get(other);
        int b = ansBars.isEmpty() ? -1 : nearest(ansBars, lastY);
        double ha = answerHue.getValue();
        double endY = lastY;
        double endTime = answerStart + offs[n - 1];
        boolean wallAnswered = false;
        if (b >= 0 && Math.abs(ansBars.get(b).y - lastY) < ANSWER_RANGE) {
            int d2 = dir;
            if (b + d2 * (n - 1) < 0 || b + d2 * (n - 1) >= ansBars.size()) d2 = -d2;
            for (int k = 0; k < n; k++) {
                int bi = b + d2 * k;
                if (bi < 0 || bi >= ansBars.size()) break;
                addHit(answerStart + offs[k], other, bi, ansBars.get(bi).y, ha, d2);
                endY = ansBars.get(bi).y;
            }
            wallAnswered = true;
        } else if (stringsNear(lastY)) {
            for (int k = 0; k < n; k++) {
                double y = lastY + dir * k * 150;
                addHit(answerStart + offs[k], 2, -1, y, ha, dir);
                endY = y;
            }
        } else {
            // Echo: the same wall carries on, a little later and in the answer colour
            int start = last + dir;
            if (start < 0 || start >= callBars.size()) {
                dir = -dir;
                start = last + dir;
            }
            for (int k = 0; k < n; k++) {
                int bi = start + dir * k;
                if (bi < 0 || bi >= callBars.size()) break;
                addHit(answerStart + offs[k], caller, bi, callBars.get(bi).y, ha, dir);
                endY = callBars.get(bi).y;
            }
        }

        // Chorus: both walls ripple out from here across the whole alley
        if (rnd.nextDouble() < chorus.getValue()) {
            double c0 = endTime + gap.getValue();
            double hch = chorusHue.getValue();
            double spd = 1500;   // cm per second
            for (int s = 0; s < 2; s++) {
                List<Bar> l = sides.get(s);
                for (int i = 0; i < l.size(); i++) {
                    double d = Math.abs(l.get(i).y - endY);
                    addHit(c0 + d / spd, s, i, l.get(i).y, hch, l.get(i).y > endY ? 1 : -1);
                }
            }
            if (stringY.length > 0) {
                for (double y = 0; y <= model.yMax; y += 200) {
                    if (stringsNear(y)) addHit(c0 + Math.abs(y - endY) / spd, 2, -1, y, hch, 1);
                }
            }
            endTime = c0 + (model.yMax - model.yMin) / spd;
        }

        // Whoever answered usually starts the next exchange
        if (wallAnswered && rnd.nextDouble() < 0.6) caller = other;
        convY = endY + dir * 100;
        nextPhrase = endTime + rest.getValue() * (0.6 + 0.8 * rnd.nextDouble());
    }

    @Override
    public void run(double deltaMs) {
        double dt = Math.min(0.1, deltaMs / 1000.0);
        t += dt;
        if (builtFor != colors.length) build();

        if (t >= nextPhrase && pending.isEmpty()) schedulePhrase();
        if (t >= nextPhrase + 30) nextPhrase = t;   // safety

        for (List<Bar> l : sides) for (Bar b : l) b.age += dt;
        for (int i = 0; i < sparkAge.length; i++) sparkAge[i] += dt;

        for (int i = pending.size() - 1; i >= 0; i--) {
            Hit h = pending.get(i);
            if (h.time > t) continue;
            pending.remove(i);
            if (h.side < 2) {
                List<Bar> l = sides.get(h.side);
                if (h.bar >= 0 && h.bar < l.size()) {
                    Bar b = l.get(h.bar);
                    b.age = 0;
                    b.hue = h.hue;
                    b.travel = h.travel;
                }
            }
            // Sparks fly onto nearby string pixels
            for (int k = 0; k < stringY.length; k++) {
                double d = Math.abs(stringY[k] - h.y);
                double chance = h.side == 2 ? 0.55 : 0.25;
                if (d < SPARK_RANGE * (h.side == 2 ? 0.6 : 1)
                    && hash(stringIdx[k] * 13 + (int) (h.time * 10)) < chance * (1 - d / SPARK_RANGE)) {
                    sparkAge[k] = -0.12 * hash(stringIdx[k] + 77) * (d / SPARK_RANGE);
                    sparkHue[k] = h.hue;
                }
            }
        }

        final double dc = decay.getValue();
        final double s = sat.getValue() * 100;
        final double fl = floor.getValue();
        final double strLvl = strings.getValue();
        final double baseHue = callHue.getValue();

        // Everything not drawn below (spots, dummy bars) sits at the floor glow
        int floorColor = LXColor.hsb(baseHue, s, fl * 100);
        for (int i = 0; i < colors.length; i++) colors[i] = floorColor;

        for (List<Bar> l : sides) {
            for (Bar b : l) {
                int n = b.points.length;
                for (int k = 0; k < n; k++) {
                    // Light runs across the bar's pixels in the motif's direction
                    int pos = b.travel > 0 ? k : n - 1 - k;
                    double age = b.age - pos * 0.035;
                    double v = 0;
                    if (age >= 0) {
                        v = Math.min(1, age / 0.04) * Math.exp(-age / dc);
                    }
                    double bright = fl + (1 - fl) * v;
                    double hh = v > 0.02 ? b.hue : baseHue;
                    colors[b.points[k]] = LXColor.hsb(((hh % 360) + 360) % 360,
                        s * (1 - 0.35 * v * v), Math.min(1, bright) * 100);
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
