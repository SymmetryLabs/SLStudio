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
 * Stardust: a soft glowing band sweeps up and down the length of the alley,
 * leaving a slow twinkling sprinkle behind it that fades away.
 *
 * The sweep eases at each end and sways (its speed and its angle across the
 * alley drift with slow noise) so it never feels mechanical. The sprinkle is
 * sparse and twinkles gently rather than flickering.
 *
 * Strings: long pixel runs (the river strings) are scaled by the Strings knob,
 * and by default only the sweep and the sprinkle touch them, so they never
 * outline the edges with a solid line.
 */
public class Stardust extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter speed = new CompoundParameter("Speed", 0.25, 0.02, 1)
        .setDescription("How fast the band sweeps along the alley");
    public final CompoundParameter width = new CompoundParameter("Width", 0.08, 0.02, 0.4)
        .setDescription("Width of the glowing band, as a fraction of the alley");
    public final CompoundParameter trail = new CompoundParameter("Trail", 6, 0.5, 20)
        .setDescription("Seconds the sprinkle lingers behind the band");
    public final CompoundParameter density = new CompoundParameter("Density", 0.45, 0, 1)
        .setDescription("Fraction of pixels that sparkle in the trail");
    public final CompoundParameter twinkle = new CompoundParameter("Twinkle", 0.35, 0, 1)
        .setDescription("How quickly the sprinkle twinkles");
    public final CompoundParameter sway = new CompoundParameter("Sway", 0.5, 0, 1)
        .setDescription("How much the band wanders and tilts so it is not predictable");
    public final CompoundParameter hue = new CompoundParameter("Hue", 215, 0, 360)
        .setDescription("Colour of the band");
    public final CompoundParameter tint = new CompoundParameter("Tint", 40, -180, 180)
        .setDescription("Hue offset of the sprinkle from the band");
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.7, 0, 1)
        .setDescription("Saturation (sprinkle is a little paler than the band)");
    public final CompoundParameter glow = new CompoundParameter("Glow", 0.06, 0, 0.4)
        .setDescription("Faint background so the space is never fully dark");
    public final CompoundParameter strings = new CompoundParameter("Strings", 0.6, 0, 1)
        .setDescription("Brightness of long string runs relative to bars and spots");

    private static final int STRING_MIN_POINTS = 20;

    private double t = 0;          // seconds (scaled by nothing)
    private double sweepPhase = 0; // advances with speed, 0..1 per full up-and-back
    private float[] charge = null; // 0..1 per pixel, set when the band passes

    public Stardust(LX lx) {
        super(lx);
        addParameter(speed);
        addParameter(width);
        addParameter(trail);
        addParameter(density);
        addParameter(twinkle);
        addParameter(sway);
        addParameter(hue);
        addParameter(tint);
        addParameter(sat);
        addParameter(glow);
        addParameter(strings);
    }

    /** Stable pseudo-random 0..1 per pixel. */
    private static double hash(int i) {
        long h = i * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 31);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 29);
        return (h & 0xFFFFFF) / (double) 0xFFFFFF;
    }

    @Override
    public void run(double deltaMs) {
        double dt = deltaMs / 1000.0;
        t += dt;
        if (charge == null || charge.length != colors.length) {
            charge = new float[colors.length];
        }

        double sw = sway.getValue();
        // Speed drifts +-40% with slow noise so sweeps vary in pace
        double pace = 1 + 0.4 * sw * SimplexNoise.noise(t * 0.07, 1.7, 0);
        // One full up-and-back takes ~ 8 s at Speed 1, ~ 400 s at the minimum
        sweepPhase += dt * speed.getValue() * 0.125 * pace;
        sweepPhase -= Math.floor(sweepPhase);
        // Ease in and out at each end of the alley
        double head = 0.5 - 0.5 * Math.cos(2 * Math.PI * sweepPhase);
        head += 0.04 * sw * SimplexNoise.noise(t * 0.2, 4.1, 0);

        // The band tilts across the alley (x) and bends gently
        double tilt = 0.12 * sw * SimplexNoise.noise(t * 0.05, 9.3, 0);
        double bend = 0.05 * sw * SimplexNoise.noise(t * 0.09, 2.2, 0);

        final double yMin = model.yMin;
        final double len = Math.max(1, model.yMax - model.yMin);
        final double xMid = (model.xMin + model.xMax) / 2;
        final double xHalf = Math.max(1, (model.xMax - model.xMin) / 2);
        final double w = width.getValue();
        final float decay = (float) (dt / trail.getValue());
        final double dens = density.getValue();
        final double tw = 0.3 + 4 * twinkle.getValue();
        final double h0 = hue.getValue();
        final double hs = h0 + tint.getValue();
        final double s = sat.getValue() * 100;
        final double gl = glow.getValue();
        final double strLvl = strings.getValue();
        final double hueDrift = 12 * Math.sin(t * 0.03);

        for (Strip strip : model.getStrips()) {
            boolean isString = strip.points.length >= STRING_MIN_POINTS;
            double lvl = isString ? strLvl : 1;
            for (LXVector v : getVectors(strip.points)) {
                double xn = (v.x - xMid) / xHalf;          // -1..1 across
                double yn = (v.y - yMin) / len;            // 0..1 along
                double center = head + tilt * xn + bend * xn * xn;
                double d = (yn - center) / w;
                double band = Math.exp(-d * d * 2);        // soft gaussian

                int i = v.index;
                if (band > 0.5) {
                    charge[i] = 1;
                } else {
                    charge[i] = Math.max(0, charge[i] - decay);
                }

                // Sprinkle: only a sparse set of pixels, each with its own slow twinkle
                double hp = hash(i);
                double sparkle = 0;
                if (hp < dens && charge[i] > 0) {
                    double ph = hash(i + 7919) * 2 * Math.PI;
                    double rate = tw * (0.6 + 0.8 * hash(i + 104729));
                    double tw01 = 0.5 + 0.5 * Math.sin(t * rate + ph);
                    sparkle = Math.pow(tw01, 3) * Math.pow(charge[i], 1.5);
                }

                double bandB = band;
                double b = Math.max(bandB, sparkle * 0.85);
                // Background glow: bars and spots only, so strings never outline the edge
                if (!isString) {
                    b = gl + (1 - gl) * b;
                }
                b *= lvl;

                // Colour: band hue near the head, sprinkle tint behind, a bit paler
                double mixToSprinkle = bandB > sparkle ? 0 : 1;
                double hh = (mixToSprinkle == 0 ? h0 : hs) + hueDrift + 20 * (hp - 0.5);
                double ss = mixToSprinkle == 0 ? s : s * 0.75;

                colors[i] = LXColor.hsb(((hh % 360) + 360) % 360, ss, Math.min(1, b) * 100);
            }
        }
    }
}
