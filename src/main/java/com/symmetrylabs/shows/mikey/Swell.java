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
 * Swell: slow breathing light, like an ocean swell rolling along the alley.
 *
 * Long humps of light travel along the alley. Each breath they compress
 * (gather tighter and brighter) and then release (spread wide and soft). The
 * breath is slightly irregular, and a faint shimmer moves through the light,
 * so the river mesh looks alive rather than pulsing on a timer.
 */
public class Swell extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter breath = new CompoundParameter("Breath", 12, 4, 60)
        .setDescription("Seconds per breath (compress and release)");
    public final CompoundParameter travel = new CompoundParameter("Travel", 0.15, -1, 1)
        .setDescription("How fast the swell rolls along the alley (negative = other way)");
    public final CompoundParameter length = new CompoundParameter("Length", 0.7, 0.2, 2)
        .setDescription("Distance between swells, as a fraction of the alley");
    public final CompoundParameter compress = new CompoundParameter("Compress", 0.6, 0, 1)
        .setDescription("How tightly the light gathers at the top of each breath");
    public final CompoundParameter depth = new CompoundParameter("Depth", 0.6, 0, 1)
        .setDescription("How much the light dims when it releases");
    public final CompoundParameter shimmer = new CompoundParameter("Shimmer", 0.3, 0, 1)
        .setDescription("Faint living movement inside the light");
    public final CompoundParameter hue = new CompoundParameter("Hue", 195, 0, 360);
    public final CompoundParameter warm = new CompoundParameter("Warm", 25, -90, 90)
        .setDescription("Hue shift when the swell compresses");
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.8, 0, 1);
    public final CompoundParameter floor = new CompoundParameter("Floor", 0.04, 0, 0.4)
        .setDescription("Minimum brightness so the space never goes fully dark");

    private double t = 0;
    private double breathPhase = 0;
    private double travelPhase = 0;

    public Swell(LX lx) {
        super(lx);
        addParameter(breath);
        addParameter(travel);
        addParameter(length);
        addParameter(compress);
        addParameter(depth);
        addParameter(shimmer);
        addParameter(hue);
        addParameter(warm);
        addParameter(sat);
        addParameter(floor);
    }

    @Override
    public void run(double deltaMs) {
        double dt = deltaMs / 1000.0;
        t += dt;

        // Irregular breathing: the pace drifts +-25% so it never feels metronomic
        double pace = 1 + 0.25 * SimplexNoise.noise(t * 0.03, 5.1, 0);
        breathPhase += dt / breath.getValue() * pace;
        breathPhase -= Math.floor(breathPhase);
        // Asymmetric breath: slower gather, quicker release, like a wave cresting
        double p = breathPhase;
        double b = p < 0.6
            ? 0.5 - 0.5 * Math.cos(Math.PI * p / 0.6)
            : 0.5 + 0.5 * Math.cos(Math.PI * (p - 0.6) / 0.4);

        // The swell rolls faster while compressed and lingers on release
        travelPhase += dt * travel.getValue() * 0.08 * (0.6 + 0.8 * b);

        final double yMin = model.yMin;
        final double len = Math.max(1, model.yMax - model.yMin);
        final double xMid = (model.xMin + model.xMax) / 2;
        final double xHalf = Math.max(1, (model.xMax - model.xMin) / 2);
        final double L = length.getValue();
        final double sharp = 1 + 7 * compress.getValue() * b;   // narrower when compressed
        final double amp = 1 - depth.getValue() * (1 - b);      // dimmer when released
        final double sh = shimmer.getValue();
        final double h0 = hue.getValue() + warm.getValue() * b;
        final double s = sat.getValue() * 100;
        final double fl = floor.getValue();
        // The crest bends slightly across the alley, drifting over time
        final double bend = 0.06 * SimplexNoise.noise(t * 0.02, 8.8, 0);

        for (Strip strip : model.getStrips()) {
            for (LXVector v : getVectors(strip.points)) {
                double y = (v.y - yMin) / len;
                double xn = (v.x - xMid) / xHalf;

                double ph = (y + bend * xn * xn) / L - travelPhase;
                double hump = 0.5 + 0.5 * Math.cos(2 * Math.PI * ph);
                double profile = Math.pow(hump, sharp);
                // Compressing gathers energy: peaks get brighter as they narrow
                profile *= 1 + 0.3 * compress.getValue() * b;

                double life = 1;
                if (sh > 0) {
                    double n = SimplexNoise.noise(y * 6 - t * 0.15, xn * 0.8, t * 0.1);
                    life = 1 - sh * 0.35 * (0.5 + 0.5 * n);
                }

                double bright = fl + (1 - fl) * Math.min(1, profile * amp * life);
                double hh = h0 + 10 * SimplexNoise.noise(v.index * 0.21, t * 0.04);
                double ss = s * (1 - 0.25 * profile * b);

                colors[v.index] = LXColor.hsb(((hh % 360) + 360) % 360, ss, Math.max(0, Math.min(1, bright)) * 100);
            }
        }
    }
}
