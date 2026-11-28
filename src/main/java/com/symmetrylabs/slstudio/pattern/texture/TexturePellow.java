package com.symmetrylabs.slstudio.pattern.texture;

import com.symmetrylabs.slstudio.model.SLModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import com.symmetrylabs.util.SimplexNoise;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;

/**
 * Stand-in for the yellow/pink texture pattern used in old Volume projects
 * (its images are lost). Drifting noise mapped through a yellow-to-pink
 * gradient. Keeps the old slideshow parameter names so old projects load.
 */
public class TexturePellow extends SLPattern<SLModel> {
    private static final int[] GRADIENT = {0xFFD21F, 0xFF9A3C, 0xFF4FA3, 0xFFB3D9};

    public final CompoundParameter rate = new CompoundParameter("Rate", 3000, 10000, 250);
    public final CompoundParameter offsetX = new CompoundParameter("xOffset", 0, -1, 1);
    public final CompoundParameter offsetY = new CompoundParameter("yOffset", 0, -1, 1);
    public final CompoundParameter zoomX = new CompoundParameter("xZoom", 0, 0, 5);
    public final CompoundParameter zoomY = new CompoundParameter("yZoom", 0, 0, 5);
    public final BooleanParameter enableInterp = new BooleanParameter("Interp", true);

    private double time = 0;

    public TexturePellow(LX lx) {
        super(lx);
        addParameter(rate);
        addParameter(offsetX);
        addParameter(offsetY);
        addParameter(zoomX);
        addParameter(zoomY);
        addParameter(enableInterp);
    }

    private static int gradient(double t) {
        t = Math.max(0, Math.min(0.9999, t)) * (GRADIENT.length - 1);
        int i = (int) t;
        return LXColor.lerp(GRADIENT[i], GRADIENT[i + 1], t - i);
    }

    @Override
    public void run(double deltaMs) {
        time += deltaMs / rate.getValue();
        double span = Math.max(1, Math.max(model.xRange, model.yRange));
        double sx = (1 + zoomX.getValue()) * 2.5 / span;
        double sy = (1 + zoomY.getValue()) * 2.5 / span;
        for (LXVector v : getVectors()) {
            double n = SimplexNoise.noise(
                (v.x - model.cx) * sx + offsetX.getValue() * 3,
                (v.y - model.cy) * sy + offsetY.getValue() * 3,
                time * 0.4);
            colors[v.index] = gradient(0.5 + 0.5 * n);
        }
    }
}
