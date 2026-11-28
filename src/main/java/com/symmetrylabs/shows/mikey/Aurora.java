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
 * Aurora: slow curtains of colour drifting along the alley, like the northern
 * lights.
 *
 * Three colours blend into each other in broad bands that wander and fold.
 * Brighter folds of light slide through the colour at their own pace, so the
 * colour and the light move independently. On the strings the curtain
 * shimmers with fine rays.
 *
 * The west and east walls drift slightly out of step, so the alley has depth
 * instead of mirrored sides.
 */
public class Aurora extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter speed = new CompoundParameter("Speed", 0.3, 0, 1)
        .setDescription("How fast the curtains drift");
    public final CompoundParameter scale = new CompoundParameter("Scale", 0.5, 0.1, 1)
        .setDescription("Size of the colour bands (higher = broader)");
    public final CompoundParameter folds = new CompoundParameter("Folds", 0.55, 0, 1)
        .setDescription("How strongly bright folds of light move through the colour");
    public final CompoundParameter shimmer = new CompoundParameter("Shimmer", 0.5, 0, 1)
        .setDescription("Fine rays on the strings");
    public final CompoundParameter hueA = new CompoundParameter("HueA", 150, 0, 360)
        .setDescription("First colour (aurora green)");
    public final CompoundParameter hueB = new CompoundParameter("HueB", 190, 0, 360)
        .setDescription("Second colour (teal)");
    public final CompoundParameter hueC = new CompoundParameter("HueC", 290, 0, 360)
        .setDescription("Third colour (violet)");
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.85, 0, 1);
    public final CompoundParameter floor = new CompoundParameter("Floor", 0.12, 0, 0.6)
        .setDescription("Darkest the curtains go");
    public final CompoundParameter strings = new CompoundParameter("Strings", 0.6, 0, 1)
        .setDescription("Brightness of long string runs");

    private static final int STRING_MIN_POINTS = 20;

    private double t = 0;
    private double colorT = 0;
    private double foldT = 0;

    public Aurora(LX lx) {
        super(lx);
        addParameter(speed);
        addParameter(scale);
        addParameter(folds);
        addParameter(shimmer);
        addParameter(hueA);
        addParameter(hueB);
        addParameter(hueC);
        addParameter(sat);
        addParameter(floor);
        addParameter(strings);
    }

    private static double lerpHue(double a, double b, double u) {
        double d = ((b - a + 540) % 360) - 180;
        return a + d * u;
    }

    private static double smooth(double u) {
        u = Math.max(0, Math.min(1, u));
        return u * u * (3 - 2 * u);
    }

    @Override
    public void run(double deltaMs) {
        double dt = deltaMs / 1000.0;
        t += dt;
        double sp = speed.getValue();
        colorT += dt * (0.01 + 0.08 * sp);
        foldT += dt * (0.02 + 0.2 * sp);

        final double yMin = model.yMin;
        final double len = Math.max(1, model.yMax - model.yMin);
        final double freq = 0.6 + 3.0 * (1 - scale.getValue());
        final double fo = folds.getValue();
        final double sh = shimmer.getValue();
        final double hA = hueA.getValue(), hB = hueB.getValue(), hC = hueC.getValue();
        final double s = sat.getValue() * 100;
        final double fl = floor.getValue();
        final double strLvl = strings.getValue();

        for (Strip strip : model.getStrips()) {
            boolean isString = strip.points.length >= STRING_MIN_POINTS;
            for (LXVector v : getVectors(strip.points)) {
                double y = (v.y - yMin) / len;
                // West and east walls drift slightly out of step
                double side = v.x < 0 ? 0 : 1.7;

                // Colour field: two layers of noise blended, mapped to A -> B -> C
                double c = 0.5 + 0.5 * (0.7 * SimplexNoise.noise(y * freq - colorT, side * 0.3, colorT * 0.5)
                    + 0.3 * SimplexNoise.noise(y * freq * 2.3 + colorT * 0.6, side, 4.0));
                c = smooth((c - 0.2) / 0.6);
                double hue = c < 0.5
                    ? lerpHue(hA, hB, smooth(c * 2))
                    : lerpHue(hB, hC, smooth((c - 0.5) * 2));

                // Folds: brighter bands sliding along at their own pace
                double f1 = 0.5 + 0.5 * Math.sin(2 * Math.PI * (y * 2.2 - foldT) + side
                    + 1.5 * SimplexNoise.noise(y * 1.5, foldT * 0.3, side));
                double f2 = 0.5 + 0.5 * Math.sin(2 * Math.PI * (y * 3.7 + foldT * 0.6) + side * 2);
                double fold = Math.pow(0.6 * f1 + 0.4 * f2, 1.8);
                double light = (1 - fo) * 0.75 + fo * fold;

                double b;
                if (isString) {
                    // Rays: fine fast flicker along the string, riding the folds
                    double ray = 0.5 + 0.5 * SimplexNoise.noise(v.index * 0.45, t * (0.6 + 1.5 * sp), 7.7);
                    double rays = 1 - sh + sh * Math.pow(ray, 2);
                    b = light * rays * strLvl;
                } else {
                    b = fl + (1 - fl) * light;
                }
                // Brighter light is a touch paler, like real aurora
                double ss = s * (1 - 0.2 * light);
                colors[v.index] = LXColor.hsb(((hue % 360) + 360) % 360, ss, Math.max(0, Math.min(1, b)) * 100);
            }
        }
    }
}
