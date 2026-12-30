package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import com.symmetrylabs.util.SimplexNoise;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.transform.LXVector;

/**
 * Droplet: a drop falls into still water somewhere along the alley and rings
 * of light ripple out from that spot, fading as they spread.
 *
 * Each drop makes a few rings (Rings), so the light comes in layers. Up to
 * Count drops can be alive at once. New drops land away from the ones already
 * rippling, so the north and south ends both get their turn instead of one end
 * sitting dark.
 *
 * Base sets the water underneath: 0 = darkness outside the ripples (like
 * Awaken), higher = a slow, faintly moving base layer that the ripples ride on.
 */
public class Droplet extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter rate = new CompoundParameter("Rate", 6, 0.5, 40)
        .setDescription("Drops per minute");
    public final DiscreteParameter count = new DiscreteParameter("Count", 2, 1, 7)
        .setDescription("Most drops rippling at the same time");
    public final CompoundParameter speed = new CompoundParameter("Speed", 0.08, 0.01, 0.4)
        .setDescription("How fast the rings spread (fraction of the alley per second)");
    public final DiscreteParameter rings = new DiscreteParameter("Rings", 3, 1, 7)
        .setDescription("Rings of light per drop");
    public final CompoundParameter spacing = new CompoundParameter("Spacing", 0.06, 0.01, 0.25)
        .setDescription("Gap between rings, as a fraction of the alley");
    public final CompoundParameter width = new CompoundParameter("Width", 0.025, 0.005, 0.12)
        .setDescription("Thickness of each ring");
    public final CompoundParameter reach = new CompoundParameter("Reach", 0.35, 0.05, 1)
        .setDescription("How far a drop ripples before it fades out (fraction of the alley)");
    public final CompoundParameter splash = new CompoundParameter("Splash", 0.6, 0, 1)
        .setDescription("Bright flash where the drop lands");
    public final CompoundParameter base = new CompoundParameter("Base", 0, 0, 0.5)
        .setDescription("Water underneath: 0 = dark, higher = a slow moving base layer");
    public final CompoundParameter hue = new CompoundParameter("Hue", 200, 0, 360);
    public final CompoundParameter shift = new CompoundParameter("Shift", 25, -120, 120)
        .setDescription("Hue change from the inner ring to the outer ring");
    public final CompoundParameter baseHue = new CompoundParameter("BaseHue", 230, 0, 360)
        .setDescription("Colour of the base layer");
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.8, 0, 1);
    public final CompoundParameter strings = new CompoundParameter("Strings", 0.6, 0, 1)
        .setDescription("Brightness of long string runs relative to bars and spots");
    public final BooleanParameter auto = new BooleanParameter("Auto", true)
        .setDescription("Drops land on their own at Rate; off = only when Drop is fired");
    public final BooleanParameter drop = new BooleanParameter("Drop", false)
        .setDescription("Lands one drop now (fires when switched on)");
    public final BooleanParameter both = new BooleanParameter("Both", false)
        .setDescription("On: every drop is a pair, one in each half, and the last pair fades away as it lands");
    private boolean dropRequested = false;

    private static final int STRING_MIN_POINTS = 20;
    private static final int MAX_DROPS = 6;
    private static final double RELEASE_S = 0.8;   // Both: how long the last pair takes to fade

    private final double[] dx = new double[MAX_DROPS];
    private final double[] dy = new double[MAX_DROPS];
    private final double[] dz = new double[MAX_DROPS];
    private final double[] age = new double[MAX_DROPS];   // seconds; < 0 = slot free
    private final double[] dHue = new double[MAX_DROPS];
    private final double[] release = new double[MAX_DROPS];   // 1 = full, falling to 0 once a new pair lands
    private final boolean[] leaving = new boolean[MAX_DROPS];
    private double t = 0;
    private double untilNext = 0;
    private final java.util.Random rnd = new java.util.Random();

    public Droplet(LX lx) {
        super(lx);
        addParameter(rate);
        addParameter(count);
        addParameter(speed);
        addParameter(rings);
        addParameter(spacing);
        addParameter(width);
        addParameter(reach);
        addParameter(splash);
        addParameter(base);
        addParameter(hue);
        addParameter(shift);
        addParameter(baseHue);
        addParameter(sat);
        addParameter(strings);
        addParameter(auto);
        addParameter(drop);
        addParameter(both);
        drop.addListener(p -> {
            if (drop.isOn()) dropRequested = true;
        });
        for (int i = 0; i < MAX_DROPS; i++) age[i] = -1;
    }

    /** Lifetime of a drop: until its outer ring passes Reach. */
    private double life(double len) {
        double outer = reach.getValue() + (rings.getValuei() - 1) * spacing.getValue();
        return outer / speed.getValue();
    }

    /** Lands one drop, or a pair (one in each half) when Both is on. */
    private void land(int maxAlive) {
        if (both.isOn() && maxAlive >= 2) {
            for (int i = 0; i < MAX_DROPS; i++) leaving[i] = age[i] >= 0;
            spawn(freeSlot(MAX_DROPS), -1);
            spawn(freeSlot(MAX_DROPS), 1);
        } else {
            spawn(freeSlot(maxAlive), 0);
        }
    }

    /** A free slot, or else the oldest drop makes way for the new one. */
    private int freeSlot(int maxAlive) {
        int slot = 0;
        double oldest = -1;
        for (int i = 0; i < maxAlive; i++) {
            if (age[i] < 0) return i;
            if (age[i] > oldest) {
                oldest = age[i];
                slot = i;
            }
        }
        return slot;
    }

    /** side: 0 = anywhere, -1 = well inside the south half, 1 = well inside the north half. */
    private void spawn(int slot, int side) {
        // Try a few random spots on the model and keep the one farthest from
        // drops already rippling, so drops spread along the whole alley.
        LXVector best = null;
        double bestScore = -1;
        java.util.List<LXVector> pts = getVectorList();
        if (side != 0) {
            double len = model.yMax - model.yMin;
            double centre = model.yMin + len * (side < 0 ? 0.25 : 0.75);
            java.util.List<LXVector> half = new java.util.ArrayList<>();
            for (LXVector p : pts) {
                if (Math.abs(p.y - centre) < 0.15 * len) half.add(p);
            }
            if (!half.isEmpty()) pts = half;
        }
        if (pts.isEmpty()) return;
        for (int c = 0; c < 6; c++) {
            LXVector p = pts.get(rnd.nextInt(pts.size()));
            double score = Double.MAX_VALUE;
            for (int i = 0; i < MAX_DROPS; i++) {
                if (i == slot || age[i] < 0) continue;
                double ey = p.y - dy[i], ex = p.x - dx[i];
                score = Math.min(score, ex * ex + ey * ey);
            }
            if (score > bestScore) {
                bestScore = score;
                best = p;
            }
        }
        dx[slot] = best.x;
        dy[slot] = best.y;
        dz[slot] = best.z;
        age[slot] = 0;
        release[slot] = 1;
        leaving[slot] = false;
        dHue[slot] = (rnd.nextDouble() - 0.5) * 30;
    }

    @Override
    public void run(double deltaMs) {
        double dt = deltaMs / 1000.0;
        t += dt;

        final double len = Math.max(1, model.yMax - model.yMin);
        final double lifeS = life(len);
        final int maxAlive = Math.min(MAX_DROPS, count.getValuei());

        int alive = 0;
        for (int i = 0; i < MAX_DROPS; i++) {
            if (age[i] < 0) continue;
            age[i] += dt;
            if (leaving[i]) release[i] -= dt / RELEASE_S;
            if (age[i] > lifeS || release[i] <= 0 || (i >= maxAlive && !both.isOn())) age[i] = -1;
            else if (!leaving[i]) alive++;
        }

        if (dropRequested) {
            dropRequested = false;
            land(maxAlive);
        }

        untilNext -= dt;
        if (auto.isOn() && untilNext <= 0 && alive < maxAlive) {
            land(maxAlive);
            // Slightly irregular timing so drops don't land like a clock
            double mean = 60.0 / rate.getValue();
            untilNext = mean * (0.5 + rnd.nextDouble());
        }

        final double sp = speed.getValue() * len;
        final double gap = spacing.getValue() * len;
        final double w = width.getValue() * len;
        final double rch = reach.getValue() * len;
        final int nRings = rings.getValuei();
        final double spl = splash.getValue();
        final double bs = base.getValue();
        final double h0 = hue.getValue();
        final double hShift = shift.getValue();
        final double bh = baseHue.getValue();
        final double s = sat.getValue() * 100;
        final double strLvl = strings.getValue();

        for (Strip strip : model.getStrips()) {
            boolean isString = strip.points.length >= STRING_MIN_POINTS;
            for (LXVector v : getVectors(strip.points)) {
                double bright = 0;
                double hueSum = 0, hueW = 0;

                for (int i = 0; i < MAX_DROPS; i++) {
                    if (age[i] < 0) continue;
                    double ex = v.x - dx[i], ey = v.y - dy[i], ez = v.z - dz[i];
                    double d = Math.sqrt(ex * ex + ey * ey + ez * ez);
                    double front = sp * age[i];
                    double rel = release[i] * release[i] * (3 - 2 * release[i]);

                    // Splash: a soft flash at the landing spot that fades quickly
                    if (spl > 0 && age[i] < 1.5) {
                        double fs = d / (w * 2.5);
                        double f = spl * Math.exp(-fs * fs) * Math.exp(-age[i] * 3) * rel;
                        bright += f;
                        hueSum += f * (h0 + dHue[i]);
                        hueW += f;
                    }

                    for (int k = 0; k < nRings; k++) {
                        double r = front - k * gap;
                        if (r <= 0) break;
                        double u = (d - r) / w;
                        if (u > 4 || u < -4) continue;
                        // Rings fade as they spread, and outer layers are softer
                        double fade = Math.max(0, 1 - r / rch);
                        fade *= fade;
                        double layer = 1 - 0.18 * k;
                        double ring = Math.exp(-u * u) * fade * layer * rel;
                        bright += ring;
                        double hk = h0 + dHue[i] + hShift * (nRings > 1 ? k / (double) (nRings - 1) : 0);
                        hueSum += ring * hk;
                        hueW += ring;
                    }
                }

                double rippleB = Math.min(1, bright);
                double b;
                double hh;
                if (isString) {
                    // Strings only catch the ripples, never the base layer
                    b = rippleB * strLvl;
                    hh = hueW > 0 ? hueSum / hueW : h0;
                } else {
                    double water = 0;
                    if (bs > 0) {
                        double yn = (v.y - model.yMin) / len;
                        water = bs * (0.75 + 0.25 * SimplexNoise.noise(yn * 3 - t * 0.04, v.x * 0.01, t * 0.03));
                    }
                    b = water + (1 - water) * rippleB;
                    double rh = hueW > 0 ? hueSum / hueW : h0;
                    double mix = b > 0 ? rippleB / Math.max(1e-6, b) : 0;
                    hh = bh + (((rh - bh + 540) % 360) - 180) * Math.min(1, mix);
                }

                colors[v.index] = LXColor.hsb(((hh % 360) + 360) % 360, s, Math.max(0, Math.min(1, b)) * 100);
            }
        }
    }
}
