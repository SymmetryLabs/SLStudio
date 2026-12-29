package com.symmetrylabs.shows.mikey;

import java.util.ArrayList;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.LXParameter;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

/**
 * EXPERIMENTAL. Lantern-lit partners change places: every Step crossfades between two
 * sets of warm lanterns. Fire Step on the beat, or let Auto keep time by itself.
 */
public class Polka extends SLPattern<StripsModel<Strip>> {

    private final BooleanParameter step = new BooleanParameter("Step", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("Partners change places");
    private final CompoundParameter auto = new CompoundParameter("Auto", 30, 0, 90)
        .setDescription("Steps per minute by itself. Set 0 when Vezer fires Step");
    private final CompoundParameter blend = new CompoundParameter("Blend", 0.35, 0.2, 2)
        .setDescription("Seconds each change takes");
    private final CompoundParameter size = new CompoundParameter("Size", 0.45, 0, 1)
        .setDescription("Size of the lanterns");
    private final CompoundParameter hue = new CompoundParameter("Hue", 36, 0, 360)
        .setDescription("Colour of the first partners");
    private final CompoundParameter hueB = new CompoundParameter("HueB", 345, 0, 360)
        .setDescription("Colour of the second partners");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.78, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter rest = new CompoundParameter("Rest", 0.3, 0, 1)
        .setDescription("Brightness of the partners who are waiting");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.15, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private final FlowKit.Shots<Boolean> shots = new FlowKit.Shots<>();
    private final List<Boolean> steps = new ArrayList<>();
    private boolean second = false;
    private float turn = 0;       // 0 = first partners lit, 1 = second partners lit
    private float untilAuto = 0;  // share of an Auto step already waited
    private FlowKit kit;

    public Polka(LX lx) {
        super(lx);
        addParameter(step);
        addParameter(auto);
        addParameter(blend);
        addParameter(size);
        addParameter(hue);
        addParameter(hueB);
        addParameter(sat);
        addParameter(rest);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == step && step.isOn()) shots.fire(true);
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        shots.drainTo(steps, 4);
        untilAuto += dt * auto.getValuef() / 60;
        if (untilAuto >= 1) {
            untilAuto = 0;
            steps.add(true);
        }
        if (steps.size() % 2 == 1) second = !second;
        steps.clear();
        float move = dt / blend.getValuef();
        turn = second ? Math.min(1, turn + move) : Math.max(0, turn - move);
        float k = FlowKit.smooth(turn);

        int pairs = Math.round(FlowKit.lerp(10, 3, size.getValuef()));
        float restV = rest.getValuef(), satV = sat.getValuef(), hueA = hue.getValuef();
        float hueGap = ((hueB.getValuef() - hueA + 540) % 360) - 180;
        float floorV = floor.getValuef(), stringsV = strings.getValuef();
        for (FlowKit.Px p : kit.px) {
            // The two walls are offset by one partner, so the dance crosses the alley.
            double at = p.s * pairs + (p.string ? 0.25 : p.side > 0 ? 0.5 : 0);
            float b = FlowKit.smooth((float) (0.5 + 0.9 * Math.sin(2 * Math.PI * at)));   // 0 = first set, 1 = second
            float lit = FlowKit.lerp(1 - b, b, k);
            float level = FlowKit.lerp(restV, 0.95f, lit);
            colors[p.index] = FlowKit.color(hueA + hueGap * b, satV, FlowKit.light(p, level, floorV, stringsV));
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Polka  |  " + kit.caption();
    }
}
