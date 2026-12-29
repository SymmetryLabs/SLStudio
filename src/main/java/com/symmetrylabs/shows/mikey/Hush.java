package com.symmetrylabs.shows.mikey;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.CompoundParameter;

import com.symmetrylabs.slstudio.effect.SLEffect;

/**
 * EXPERIMENTAL effect, not a pattern. Quietens whatever is already playing: as Amount rises,
 * the light draws in from both ends to Origin and dims to Keep. One control
 * for a pause, a breath or a break. Put it on a channel, or on the master
 * for everything at once.
 */
public class Hush extends SLEffect {

    private final CompoundParameter amount = new CompoundParameter("Amount", 0, 0, 1)
        .setDescription("0 = no change, 1 = everything is hushed");
    private final CompoundParameter keep = new CompoundParameter("Keep", 0.25, 0.05, 1)
        .setDescription("How much brightness is left when hushed. Never fully dark");
    private final CompoundParameter origin = new CompoundParameter("Origin", 0.5, 0, 1)
        .setDescription("The last place to go quiet: 0 = south, 0.5 = centre, 1 = north");
    private final CompoundParameter draw = new CompoundParameter("Draw", 0.6, 0, 1)
        .setDescription("0 = everything dims together, 1 = it draws in from the ends");

    public Hush(LX lx) {
        super(lx);
        addParameter(amount);
        addParameter(keep);
        addParameter(origin);
        addParameter(draw);
    }

    @Override
    public void run(double deltaMs, double enabledAmount) {
        float a = amount.getValuef() * (float) enabledAmount;
        if (a <= 0) return;
        float keepV = keep.getValuef(), centre = origin.getValuef(), drawV = draw.getValuef();
        float lo = lx.model.yMin, length = Math.max(1e-3f, lx.model.yMax - lo);
        for (LXPoint p : lx.model.points) {
            float d = Math.abs((p.y - lo) / length - centre) / Math.max(centre, 1 - centre);
            // With Draw up, the far ends go first and the origin last.
            float wait = (1 - d) * drawV * 0.7f;
            float k = FlowKit.smooth((a - wait) / (1 - 0.7f * drawV));
            colors[p.index] = LXColor.scaleBrightness(colors[p.index], FlowKit.lerp(1, keepV, k));
        }
    }
}
