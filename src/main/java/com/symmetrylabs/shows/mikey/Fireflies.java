package com.symmetrylabs.shows.mikey;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;

/**
 * Fireflies: the alley fills with fireflies that blink at their own pace and
 * slowly fall into step with each other, the way real fireflies synchronise.
 *
 * Each firefly listens to the ones near it: when a neighbour flashes it is
 * nudged closer to flashing itself. Over a Cycle the pull strengthens, and the
 * scattered blinking turns into waves of flashes rolling along the alley and
 * finally the whole alley blinking as one. Then they scatter and it begins
 * again. Nothing is scripted: the waves emerge from the fireflies themselves.
 *
 * Each DMX bar is one firefly (all its pixels together); on the strings and
 * spots every pixel is its own firefly.
 */
public class Fireflies extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter period = new CompoundParameter("Period", 2.2, 0.6, 8)
        .setDescription("Average seconds between a firefly's flashes");
    public final CompoundParameter spread = new CompoundParameter("Spread", 0.5, 0, 1)
        .setDescription("How different each firefly's own pace is");
    public final CompoundParameter sync = new CompoundParameter("Sync", 0.5, 0, 1)
        .setDescription("How strongly fireflies pull each other into step");
    public final CompoundParameter cycle = new CompoundParameter("Loop", 90, 0, 600)
        .setDescription("Seconds from scattered to synchronised before they scatter again (0 = constant pull)");
    public final CompoundParameter radius = new CompoundParameter("Radius", 0.15, 0.03, 0.6)
        .setDescription("How far a firefly can see its neighbours (fraction of the alley)");
    public final CompoundParameter density = new CompoundParameter("Density", 0.35, 0.05, 1)
        .setDescription("Fraction of string and spot pixels that are fireflies");
    public final CompoundParameter flash = new CompoundParameter("Flash", 0.45, 0.1, 2)
        .setDescription("Seconds a flash takes to fade");
    public final CompoundParameter hue = new CompoundParameter("Hue", 62, 0, 360)
        .setDescription("Flash colour (fireflies are yellow-green)");
    public final CompoundParameter cool = new CompoundParameter("Cool", 60, -180, 180)
        .setDescription("Hue the glow drifts towards as a flash fades");
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.75, 0, 1);
    public final CompoundParameter floor = new CompoundParameter("Floor", 0.04, 0, 0.4)
        .setDescription("Night-sky glow on bars and spots");
    public final CompoundParameter floorHue = new CompoundParameter("NightHue", 235, 0, 360)
        .setDescription("Colour of the night-sky glow");
    public final CompoundParameter strings = new CompoundParameter("Strings", 0.8, 0, 1)
        .setDescription("Brightness of long string runs");

    private static final int STRING_MIN_POINTS = 20;
    private static final double REFRACTORY = 0.15;

    private static class Unit {
        int[] points;
        boolean isString;
        double y;
        double phase;
        double freqJitter;   // -1..1
        double age = 99;     // seconds since last flash
        int[] nb;
        double[] nbW;
    }

    private List<Unit> units = null;
    private List<int[]> idlePoints = null;   // non-firefly pixels: {index, isString}
    private int builtFor = -1;
    private double builtRadius = -1;
    private double builtDensity = -1;
    private final Random rnd = new Random();
    private double t = 0;
    private double cycleT = 0;

    public Fireflies(LX lx) {
        super(lx);
        addParameter(period);
        addParameter(spread);
        addParameter(sync);
        addParameter(cycle);
        addParameter(radius);
        addParameter(density);
        addParameter(flash);
        addParameter(hue);
        addParameter(cool);
        addParameter(sat);
        addParameter(floor);
        addParameter(floorHue);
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
        units = new ArrayList<>();
        idlePoints = new ArrayList<>();
        final double dens = density.getValue();
        final double yMin = model.yMin;
        final double len = Math.max(1, model.yMax - model.yMin);
        for (Strip strip : model.getStrips()) {
            boolean isString = strip.points.length >= STRING_MIN_POINTS;
            if (!isString && strip.points.length > 1) {
                // A bar: one firefly
                Unit u = new Unit();
                u.points = new int[strip.points.length];
                double ys = 0;
                int k = 0;
                for (LXVector v : getVectors(strip.points)) {
                    u.points[k++] = v.index;
                    ys += v.y;
                }
                u.y = (ys / k - yMin) / len;
                units.add(u);
            } else {
                for (LXVector v : getVectors(strip.points)) {
                    if (hash(v.index * 31 + 5) < dens) {
                        Unit u = new Unit();
                        u.points = new int[] {v.index};
                        u.isString = isString;
                        u.y = (v.y - yMin) / len;
                        units.add(u);
                    } else {
                        idlePoints.add(new int[] {v.index, isString ? 1 : 0});
                    }
                }
            }
        }
        for (Unit u : units) {
            u.phase = rnd.nextDouble();
            u.freqJitter = rnd.nextDouble() * 2 - 1;
        }
        // Neighbour lists, weighted by closeness along the alley
        final double R = radius.getValue();
        for (Unit a : units) {
            List<Integer> ids = new ArrayList<>();
            List<Double> ws = new ArrayList<>();
            for (int j = 0; j < units.size(); j++) {
                Unit b = units.get(j);
                if (b == a) continue;
                double d = Math.abs(a.y - b.y);
                if (d < R) {
                    ids.add(j);
                    ws.add(1 - d / R);
                }
            }
            a.nb = new int[ids.size()];
            a.nbW = new double[ids.size()];
            for (int k = 0; k < ids.size(); k++) {
                a.nb[k] = ids.get(k);
                a.nbW[k] = ws.get(k);
            }
        }
        builtFor = colors.length;
        builtRadius = R;
        builtDensity = dens;
    }

    @Override
    public void run(double deltaMs) {
        double dt = Math.min(0.1, deltaMs / 1000.0);
        t += dt;
        if (units == null || builtFor != colors.length
            || Math.abs(builtRadius - radius.getValue()) > 0.005
            || Math.abs(builtDensity - density.getValue()) > 0.01) {
            build();
        }

        // Coupling envelope over the cycle: scattered -> waves -> unison -> scatter
        double env = 1;
        double cyc = cycle.getValue();
        if (cyc > 1) {
            cycleT += dt;
            if (cycleT >= cyc) {
                cycleT = 0;
                for (Unit u : units) u.phase = rnd.nextDouble();
            }
            double c = cycleT / cyc;
            env = c < 0.15 ? 0 : Math.min(1, (c - 0.15) / 0.55);
            env = env * env;
        }
        final double K = sync.getValue() * env * 0.12;

        final double baseF = 1.0 / period.getValue();
        final double spr = spread.getValue() * 0.2;
        int n = units.size();
        boolean[] fired = new boolean[n];
        int[] queue = new int[n];
        int qn = 0;
        for (int i = 0; i < n; i++) {
            Unit u = units.get(i);
            u.age += dt;
            u.phase += baseF * (1 + spr * u.freqJitter) * dt;
            if (u.phase >= 1) {
                u.phase = 0;
                u.age = 0;
                fired[i] = true;
                queue[qn++] = i;
            }
        }
        // Each flash nudges neighbours; those pushed over the edge flash too
        if (K > 0) {
            int qi = 0;
            while (qi < qn) {
                Unit f = units.get(queue[qi++]);
                for (int k = 0; k < f.nb.length; k++) {
                    int i = f.nb[k];
                    if (fired[i]) continue;
                    Unit u = units.get(i);
                    if (u.phase < REFRACTORY) continue;
                    u.phase += K * f.nbW[k];
                    if (u.phase >= 1) {
                        u.phase = 0;
                        u.age = 0;
                        fired[i] = true;
                        queue[qn++] = i;
                    }
                }
            }
        }

        final double fd = flash.getValue();
        final double h0 = hue.getValue();
        final double hc = cool.getValue();
        final double s = sat.getValue() * 100;
        final double fl = floor.getValue();
        final double fh = floorHue.getValue();
        final double strLvl = strings.getValue();

        for (Unit u : units) {
            // Quick rise, slow fade
            double rise = Math.min(1, u.age / 0.06);
            double fade = Math.exp(-Math.max(0, u.age - 0.06) / fd);
            double b = rise * fade;
            double hh = h0 + hc * (1 - fade);
            for (int idx : u.points) {
                double bb;
                double hue2 = hh;
                if (u.isString) {
                    bb = b * strLvl;
                } else {
                    bb = fl + (1 - fl) * b;
                    if (b < 0.05) hue2 = fh;
                }
                colors[idx] = LXColor.hsb(((hue2 % 360) + 360) % 360, s * (1 - 0.3 * b), Math.min(1, bb) * 100);
            }
        }
        for (int[] p : idlePoints) {
            colors[p[0]] = p[1] == 1 ? LXColor.BLACK : LXColor.hsb(fh, s, fl * 100);
        }
    }
}
