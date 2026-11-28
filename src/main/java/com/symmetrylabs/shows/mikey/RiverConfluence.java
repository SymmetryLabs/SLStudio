package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import com.symmetrylabs.util.SimplexNoise;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;

/**
 * Slow surges of water flowing along the alley. The south half has two rivers:
 * the west side (St Joe strings, south-west bars) and the east side (St Mary
 * strings, south-east bars), each its own colour. Past the confluence they
 * blend into one colour (Maumee) that carries on through the north.
 */
public class RiverConfluence extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter speed = new CompoundParameter("Speed", 0.3, 0, 1)
        .setDescription("How fast the surges travel");
    public final CompoundParameter wave = new CompoundParameter("Wave", 0.45, 0.05, 1)
        .setDescription("Length of each surge, as a fraction of the alley");
    public final CompoundParameter floor = new CompoundParameter("Floor", 0.2, 0, 1)
        .setDescription("Brightness between surges");
    public final CompoundParameter hueJoe = new CompoundParameter("JoeHue", 190, 0, 360)
        .setDescription("West river colour (St Joe)");
    public final CompoundParameter hueMary = new CompoundParameter("MaryHue", 330, 0, 360)
        .setDescription("East river colour (St Mary)");
    public final CompoundParameter hueMaumee = new CompoundParameter("MaumHue", 262, 0, 360)
        .setDescription("Joined river colour (Maumee), used in the north");
    public final CompoundParameter merge = new CompoundParameter("Merge", 0.5, 0, 1)
        .setDescription("Where along the alley the rivers join (0 = south end)");
    public final CompoundParameter blend = new CompoundParameter("Blend", 0.3, 0.02, 1)
        .setDescription("Length of the zone where the colours mix");
    public final CompoundParameter grain = new CompoundParameter("Grain", 0.35, 0, 1)
        .setDescription("Per-pixel colour variation");
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.9, 0, 1);
    public final BooleanParameter northward = new BooleanParameter("North", true)
        .setDescription("Flow south to north (off = north to south)");

    private double time = 0;
    private double breathe = 0;

    public RiverConfluence(LX lx) {
        super(lx);
        addParameter(speed);
        addParameter(wave);
        addParameter(floor);
        addParameter(hueJoe);
        addParameter(hueMary);
        addParameter(hueMaumee);
        addParameter(merge);
        addParameter(blend);
        addParameter(grain);
        addParameter(sat);
        addParameter(northward);
    }

    private static double smoothstep(double e0, double e1, double x) {
        double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
        return t * t * (3 - 2 * t);
    }

    /** Hue interpolation along the shorter way round the colour wheel. */
    private static double lerpHue(double a, double b, double t) {
        double d = ((b - a + 540) % 360) - 180;
        return (a + d * t + 360) % 360;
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
        time += deltaMs / 1000.0 * speed.getValue() * 0.6;
        breathe += deltaMs / 1000.0 * 0.05;

        final double yMin = model.yMin;
        final double len = Math.max(1, model.yMax - model.yMin);
        final double w = wave.getValue();
        final double fl = floor.getValue();
        final double gr = grain.getValue();
        final double s = sat.getValue() * 100;
        final double mergeAt = merge.getValue() + 0.04 * Math.sin(breathe * 2 * Math.PI);
        final double half = blend.getValue() / 2;
        final double dir = northward.isOn() ? 1 : -1;
        final double hJ = hueJoe.getValue(), hM = hueMary.getValue(), hX = hueMaumee.getValue();

        for (Strip strip : model.getStrips()) {
            for (LXVector v : getVectors(strip.points)) {
                double t = (v.y - yMin) / len;
                boolean west = v.x < 0;
                double side = west ? hJ : hM;
                double mix = smoothstep(mergeAt - half, mergeAt + half, t);
                double hue = lerpHue(side, hX, mix);

                // Surges: a travelling sine roughened by noise, so it gushes
                // rather than pulses evenly. The two rivers are offset in phase.
                double phase = t / w - dir * time + (west ? 0 : 0.37) * (1 - mix);
                double sine = 0.5 + 0.5 * Math.sin(2 * Math.PI * phase);
                double n = 0.5 + 0.5 * SimplexNoise.noise(t * 2.5 / w - dir * time * 1.3, west ? 0 : 7.3, time * 0.15);
                double surge = Math.pow(0.6 * sine + 0.4 * n, 1.8);

                double hp = hash(v.index);
                hue += gr * 40 * (hp - 0.5)
                    + gr * 15 * SimplexNoise.noise(v.index * 0.37, time * 0.4);
                double b = fl + (1 - fl) * surge;
                b *= 1 - gr * 0.25 * hash(v.index + 9173);

                colors[v.index] = LXColor.hsb((hue + 360) % 360, s, Math.max(0, Math.min(1, b)) * 100);
            }
        }
    }
}
