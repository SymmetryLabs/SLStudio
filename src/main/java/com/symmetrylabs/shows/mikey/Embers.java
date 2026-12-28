package com.symmetrylabs.shows.mikey;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.LXParameter;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

/**
 * EXPERIMENTAL. A bed of glowing coals: deep red that breathes, with patches that
 * flare toward orange and gold. Flare lifts it once, like a gust of wind.
 */
public class Embers extends SLPattern<StripsModel<Strip>> {

    private final CompoundParameter hue = new CompoundParameter("Hue", 8, 0, 360)
        .setDescription("Colour of the coals");
    private final CompoundParameter spread = new CompoundParameter("Spread", 34, 0, 90)
        .setDescription("Degrees the colour climbs in the hottest patches");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.96, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter heat = new CompoundParameter("Heat", 0.5, 0, 1)
        .setDescription("How much of the bed is glowing hot");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.35, 0, 1)
        .setDescription("How quickly patches flare and die");
    private final BooleanParameter flare = new BooleanParameter("Flare", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("One gust: the whole bed glows up, then settles over 4 s");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.18, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final class Gust {
        float age = 0;
    }

    private final FlowKit.Shots<Gust> shots = new FlowKit.Shots<>();
    private final List<Gust> gusts = new ArrayList<>();
    private double clock = 0;
    private FlowKit kit;

    public Embers(LX lx) {
        super(lx);
        addParameter(hue);
        addParameter(spread);
        addParameter(sat);
        addParameter(heat);
        addParameter(speed);
        addParameter(flare);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == flare && flare.isOn()) shots.fire(new Gust());
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        shots.drainTo(gusts, 4);
        for (Iterator<Gust> it = gusts.iterator(); it.hasNext();) {
            Gust e = it.next();
            e.age += dt;
            if (e.age > 4.5f) it.remove();
        }

        clock += dt * FlowKit.lerp(0.1f, 1.2f, speed.getValuef());
        float gust = 0;
        for (Gust e : gusts) gust = FlowKit.screen(gust, FlowKit.envelope(e.age, 0.4f, 0.1f, 4));

        float hueV = hue.getValuef(), spreadV = spread.getValuef(), satV = sat.getValuef();
        float gate = FlowKit.lerp(0.7f, 0.25f, FlowKit.clamp(heat.getValuef() + 0.45f * gust));
        float floorV = floor.getValuef(), stringsV = strings.getValuef();
        for (FlowKit.Px p : kit.px) {
            float wide = FlowKit.noise(p.s * 6 + clock * 0.15, clock * 0.5 + p.side * 0.8);
            float own = FlowKit.noise(clock * 1.1 + p.seed * 50, p.index * 3);
            float hot = FlowKit.smooth((0.65f * wide + 0.35f * own - gate) / 0.4f);
            float level = FlowKit.screen(hot * 0.85f, 0.35f * gust);
            colors[p.index] = FlowKit.color(hueV + spreadV * hot, satV * (1 - 0.12f * hot), FlowKit.light(p, level, floorV, stringsV));
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Embers  |  " + kit.caption();
    }
}
