package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;

/**
 * The entrance spots, on their own: each one a different colour of the same palette the walls
 * use, drifting slowly from spot to spot with a soft swell. Always well lit, never a hard change.
 */
public class SpotDrift extends SLPattern<StripsModel<Strip>> {

    private final CompoundParameter set = new CompoundParameter("Set", 0, 0, PaletteFlow.SETS.length - 1)
        .setDescription("Palette, same list as PaletteFlow");
    private final CompoundParameter fade = new CompoundParameter("Fade", 3, 0.5, 20)
        .setDescription("Seconds to melt into a new palette");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.35, 0, 1)
        .setDescription("How fast the colours pass from spot to spot");
    private final CompoundParameter spread = new CompoundParameter("Spread", 0.45, 0, 1)
        .setDescription("0 = all spots one colour, 1 = the whole palette across the spots");
    private final CompoundParameter swell = new CompoundParameter("Swell", 0.3, 0, 0.6)
        .setDescription("How far each spot dims and rises as the colours pass");

    private final float[][] from = new float[PaletteFlow.LUT][3], to = new float[PaletteFlow.LUT][3], now = new float[PaletteFlow.LUT][3];
    private FlowKit kit;
    private int spots = 0;
    private int current = -1;
    private float melt = 1;
    private double phase = 0;

    public SpotDrift(LX lx) {
        super(lx);
        addParameter(set);
        addParameter(fade);
        addParameter(speed);
        addParameter(spread);
        addParameter(swell);
    }

    /** The four spots stand at the north end. Unused outputs are single LEDs too, parked at the south end. */
    private static boolean real(FlowKit.Px p) {
        return p.spot && p.s > 0.5f;
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) {
            kit = new FlowKit(model);
            spots = 0;
            for (FlowKit.Px p : kit.px) if (real(p)) spots++;
        }
        float dt = FlowKit.seconds(deltaMs);
        phase += dt * FlowKit.lerp(0.01f, 0.09f, speed.getValuef());

        int want = Math.max(0, Math.min(PaletteFlow.SETS.length - 1, Math.round(set.getValuef())));
        if (want != current) {
            PaletteFlow.fill(PaletteFlow.SETS[want], to);
            melt = current < 0 ? 1 : 0;
            for (int i = 0; i < now.length; i++) System.arraycopy(now[i], 0, from[i], 0, 3);
            current = want;
        }
        melt = Math.min(1, melt + dt / fade.getValuef());
        float m = FlowKit.smooth(melt);
        for (int i = 0; i < now.length; i++) {
            for (int j = 0; j < 3; j++) now[i][j] = FlowKit.lerp(from[i][j], to[i][j], m);
        }

        int at = 0;
        for (FlowKit.Px p : kit.px) {
            colors[p.index] = LXColor.BLACK;
            if (!real(p)) continue;
            float along = spots > 1 ? (float) at++ / spots : 0;
            double x = along * spread.getValuef() - phase;
            float u = (float) (x - Math.floor(x)) * now.length;
            int i = (int) u % now.length, n = (i + 1) % now.length;
            float k = u - (int) u;
            float light = 1 - swell.getValuef() * (0.5f + 0.5f * (float) Math.sin(2 * Math.PI * (along - phase * 2)));
            float r = FlowKit.lerp(now[i][0], now[n][0], k), g = FlowKit.lerp(now[i][1], now[n][1], k), b = FlowKit.lerp(now[i][2], now[n][2], k);
            // Every colour at full strength, dark ones and blends included: the spots must stay bright.
            float full = 255 * light / Math.max(1, Math.max(r, Math.max(g, b)));
            colors[p.index] = LXColor.rgb((int) (r * full), (int) (g * full), (int) (b * full));
        }
    }
}
