package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import com.symmetrylabs.util.SimplexNoise;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;

/**
 * Tidal Light: two tides of light wash in from the south and north ends of the
 * alley, swell and recede, and meet at a point that slowly drifts. Where they
 * collide the light brightens and shifts towards a third colour.
 *
 * Built from broad, soft gradients so it reads well on chunky bars and spots
 * washing the chainmail. Long string runs (river strings) only pick up the
 * crest of each tide and the collision glow, never the full body, so they don't
 * outline the edges.
 */
public class TidalLight extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter period = new CompoundParameter("Period", 40, 8, 180)
        .setDescription("Seconds for a tide to come in and go back out");
    public final CompoundParameter reach = new CompoundParameter("Reach", 0.35, 0, 0.8)
        .setDescription("How far the tides pull back when they recede (0 = always full)");
    public final CompoundParameter drift = new CompoundParameter("Drift", 0.25, 0, 0.45)
        .setDescription("How far the meeting point wanders from the middle");
    public final CompoundParameter meetPos = new CompoundParameter("Meet", 0.5, 0.15, 0.85)
        .setDescription("Average meeting point (0 = south end, 1 = north end)");
    public final CompoundParameter soft = new CompoundParameter("Soft", 0.12, 0.02, 0.4)
        .setDescription("Softness of each tide's leading edge");
    public final CompoundParameter ripple = new CompoundParameter("Ripple", 0.3, 0, 1)
        .setDescription("Slow ripples rolling through the body of each tide");
    public final CompoundParameter clash = new CompoundParameter("Clash", 0.7, 0, 1)
        .setDescription("Brightness of the collision where the tides meet");
    public final CompoundParameter hueSouth = new CompoundParameter("SouthHue", 200, 0, 360);
    public final CompoundParameter hueNorth = new CompoundParameter("NorthHue", 280, 0, 360);
    public final CompoundParameter hueMeet = new CompoundParameter("MeetHue", 40, 0, 360)
        .setDescription("Colour of the collision glow");
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.85, 0, 1);
    public final CompoundParameter floor = new CompoundParameter("Floor", 0.05, 0, 0.4)
        .setDescription("Brightness where neither tide reaches (bars and spots only)");
    public final CompoundParameter strings = new CompoundParameter("Strings", 0.6, 0, 1)
        .setDescription("Brightness of long string runs relative to bars and spots");

    private static final int STRING_MIN_POINTS = 20;

    private double t = 0;
    private double tidePhase = 0;

    public TidalLight(LX lx) {
        super(lx);
        addParameter(period);
        addParameter(reach);
        addParameter(drift);
        addParameter(meetPos);
        addParameter(soft);
        addParameter(ripple);
        addParameter(clash);
        addParameter(hueSouth);
        addParameter(hueNorth);
        addParameter(hueMeet);
        addParameter(sat);
        addParameter(floor);
        addParameter(strings);
    }

    private static double smoothstep(double e0, double e1, double x) {
        double u = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
        return u * u * (3 - 2 * u);
    }

    private static double lerpHue(double a, double b, double u) {
        double d = ((b - a + 540) % 360) - 180;
        return (a + d * u + 360) % 360;
    }

    @Override
    public void run(double deltaMs) {
        double dt = deltaMs / 1000.0;
        t += dt;
        tidePhase += dt / period.getValue();

        // Meeting point: slow wander around Meet
        double m = meetPos.getValue()
            + drift.getValue() * (0.6 * Math.sin(t * 0.021) + 0.4 * SimplexNoise.noise(t * 0.013, 3.3, 0));
        m = Math.max(0.1, Math.min(0.9, m));

        // Each tide swells in and out; the north tide runs a little out of step
        // so the collision isn't perfectly symmetric
        double rch = reach.getValue();
        double sIn = 0.5 - 0.5 * Math.cos(2 * Math.PI * tidePhase);
        double nIn = 0.5 - 0.5 * Math.cos(2 * Math.PI * (tidePhase + 0.11));
        double sFront = m * (1 - rch * (1 - sIn));          // south tide covers 0..sFront
        double nFront = 1 - (1 - m) * (1 - rch * (1 - nIn)); // north tide covers nFront..1

        // Collision strength: how close the two fronts are
        double gap = Math.max(0, nFront - sFront);
        double meeting = Math.exp(-gap * gap / 0.004);

        final double yMin = model.yMin;
        final double len = Math.max(1, model.yMax - model.yMin);
        final double sf = soft.getValue();
        final double rp = ripple.getValue();
        final double cl = clash.getValue();
        final double hS = hueSouth.getValue(), hN = hueNorth.getValue(), hM = hueMeet.getValue();
        final double s = sat.getValue() * 100;
        final double fl = floor.getValue();
        final double strLvl = strings.getValue();

        for (Strip strip : model.getStrips()) {
            boolean isString = strip.points.length >= STRING_MIN_POINTS;
            for (LXVector v : getVectors(strip.points)) {
                double y = (v.y - yMin) / len;

                // Body of each tide: full behind the front, fading over Soft
                double south = 1 - smoothstep(sFront - sf, sFront + sf * 0.3, y);
                double north = smoothstep(nFront - sf * 0.3, nFront + sf, y);

                // Crest: a brighter line riding each leading edge
                double cs = (y - (sFront - sf * 0.4)) / (sf * 0.5);
                double cn = (y - (nFront + sf * 0.4)) / (sf * 0.5);
                double crest = Math.max(Math.exp(-cs * cs), Math.exp(-cn * cn));

                // Slow ripples rolling towards each front
                double rS = 0.5 + 0.5 * Math.sin(2 * Math.PI * (y * 4 - t * 0.12));
                double rN = 0.5 + 0.5 * Math.sin(2 * Math.PI * (-y * 4 - t * 0.12) + 1.3);
                double bodyS = south * (1 - rp * 0.5 * rS);
                double bodyN = north * (1 - rp * 0.5 * rN);
                double body = Math.max(bodyS, bodyN);

                // Collision glow around the meeting point
                double dm = (y - (sFront + nFront) / 2) / 0.07;
                double glow = cl * meeting * Math.exp(-dm * dm);

                double b;
                if (isString) {
                    // Strings: crest and collision only
                    b = Math.max(crest * 0.7 * Math.max(south, north), glow) * strLvl;
                } else {
                    b = fl + (1 - fl) * Math.max(body * 0.75 + crest * 0.25 * body, glow);
                }

                double hue = bodyS >= bodyN ? hS : hN;
                hue = lerpHue(hue, hM, Math.min(1, glow * 1.5));
                // A touch of slow shimmer so large areas aren't flat
                hue += 8 * SimplexNoise.noise(v.index * 0.3, t * 0.05);
                double ss = s * (1 - 0.3 * glow);

                colors[v.index] = LXColor.hsb((hue + 360) % 360, ss, Math.max(0, Math.min(1, b)) * 100);
            }
        }
    }
}
