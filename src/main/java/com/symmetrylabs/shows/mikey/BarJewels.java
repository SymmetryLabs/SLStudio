package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import com.symmetrylabs.util.SimplexNoise;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.transform.LXVector;

/**
 * Hard-edged colour instead of gradients: every addressable pixel gets its own
 * vibrant colour from a set (on the bars that's 3 colour blocks per bar), and
 * the long strings get small chunks of colour. Every Step seconds the colours
 * hop one place along, crossfading over Fade.
 */
public class BarJewels extends SLPattern<StripsModel<Strip>> {

    private static final String[] SET_NAMES = {"Neon", "Pellow", "Ice", "Fire", "Rivers", "Xmas"};
    private static final int[][] SETS = {
        {0xFF0080, 0x00E5FF, 0xFFD000, 0x7CFF00, 0x8A00FF, 0xFF5A00},
        {0xFFD21F, 0xFF4FA3, 0xFF9A3C, 0xFFB3D9},
        {0x00E5FF, 0x0057FF, 0x8A00FF, 0x9FFFF5},
        {0xFF2000, 0xFF7A00, 0xFFD000, 0xFF0060},
        {0x00C8FF, 0xFF3DAA, 0x9B5CFF, 0x00FFB0},
        {0xFF1020, 0x00C040, 0xFFC860, 0xFF1020, 0x00C040, 0xFFFFFF},
    };

    public final DiscreteParameter set = new DiscreteParameter("Set", SET_NAMES)
        .setDescription("Colour set: Neon, Pellow, Ice, Fire, Rivers, Xmas");
    public final CompoundParameter step = new CompoundParameter("Step", 4, 0.25, 30)
        .setDescription("Seconds between colour hops");
    public final CompoundParameter fade = new CompoundParameter("Fade", 0.6, 0, 1)
        .setDescription("Fraction of each step spent crossfading (0 = hard cut)");
    public final CompoundParameter spread = new CompoundParameter("Spread", 1, 0, 6)
        .setDescription("How far the colour order shifts from one strip to the next");
    public final CompoundParameter chunk = new CompoundParameter("Chunk", 3, 1, 12)
        .setDescription("Pixels per colour on the long strings");
    public final CompoundParameter twinkle = new CompoundParameter("Twinkle", 0.15, 0, 1)
        .setDescription("Slow per-pixel shimmer");

    private double clock = 0;
    private double shimmer = 0;

    public BarJewels(LX lx) {
        super(lx);
        addParameter(set);
        addParameter(step);
        addParameter(fade);
        addParameter(spread);
        addParameter(chunk);
        addParameter(twinkle);
    }

    @Override
    public void run(double deltaMs) {
        clock += deltaMs / 1000.0 / step.getValue();
        shimmer += deltaMs / 1000.0 * 0.5;
        final int[] pal = SETS[set.getValuei()];
        final int n = pal.length;
        final long hop = (long) Math.floor(clock);
        final double frac = clock - hop;
        final double f = fade.getValue();
        final double x = f <= 0 ? 0 : Math.max(0, (frac - (1 - f)) / f);
        final double ease = x * x * (3 - 2 * x);
        final double sp = spread.getValue();
        final int ch = Math.max(1, (int) Math.round(chunk.getValue()));
        final double tw = twinkle.getValue();

        int s = 0;
        for (Strip strip : model.getStrips()) {
            int k = 0;
            int numPoints = strip.points.length;
            for (LXVector v : getVectors(strip.points)) {
                int slot = numPoints <= 3 ? k : k / ch;
                int idx = (int) Math.floorMod((long) (slot + Math.round(s * sp) + hop), (long) n);
                int c = LXColor.lerp(pal[idx], pal[(idx + 1) % n], ease);
                double b = 1 - tw * (0.5 + 0.5 * SimplexNoise.noise(v.index * 0.71, shimmer));
                colors[v.index] = LXColor.scaleBrightness(c, (float) b);
                k++;
            }
            s++;
        }
    }
}
