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
 * Pale moonlight on still water: a few silvery glints that swell and fade on
 * their own, and a wide patch of light that drifts slowly along the alley.
 * Breath lifts everything gently once, for the soft low entries.
 */
public class Moonlight extends SLPattern<StripsModel<Strip>> {

    private static final int MAX_BREATHS = 4;
    private static final float BREATH_RISE = 1.8f, BREATH_HOLD = 0.4f, BREATH_FADE = 5f;

    private final CompoundParameter hue = new CompoundParameter("Hue", 218, 0, 360)
        .setDescription("Tint of the moonlight");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.28, 0, 1)
        .setDescription("Saturation. Low is silver");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.3, 0, 1)
        .setDescription("How quickly glints come and go, and how fast the moon drifts");
    private final CompoundParameter glints = new CompoundParameter("Glints", 0.35, 0, 1)
        .setDescription("How many LEDs glint");
    private final CompoundParameter peak = new CompoundParameter("Peak", 0.8, 0, 1)
        .setDescription("Brightness of a glint");
    private final CompoundParameter moon = new CompoundParameter("Moon", 0.25, 0, 1)
        .setDescription("Brightness of the wide drifting patch");
    private final BooleanParameter breath = new BooleanParameter("Breath", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("One slow lift of the whole look (about 2 s up, 5 s down)");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.1, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final class Breath {
        float age = 0;
    }

    private final FlowKit.Shots<Breath> shots = new FlowKit.Shots<>();
    private final List<Breath> breaths = new ArrayList<>();
    private FlowKit kit;
    private double clock = 0;

    public Moonlight(LX lx) {
        super(lx);
        addParameter(hue);
        addParameter(sat);
        addParameter(speed);
        addParameter(glints);
        addParameter(peak);
        addParameter(moon);
        addParameter(breath);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == breath && breath.isOn()) shots.fire(new Breath());
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        clock += dt * FlowKit.lerp(0.3f, 2.6f, speed.getValuef());

        shots.drainTo(breaths, MAX_BREATHS);
        float lift = 0;
        for (Iterator<Breath> it = breaths.iterator(); it.hasNext();) {
            Breath b = it.next();
            b.age += dt;
            if (b.age > BREATH_RISE + BREATH_HOLD + BREATH_FADE) it.remove();
            else lift = FlowKit.screen(lift, FlowKit.envelope(b.age, BREATH_RISE, BREATH_HOLD, BREATH_FADE));
        }

        float hueV = hue.getValuef(), satV = sat.getValuef(), peakV = peak.getValuef();
        float moonV = moon.getValuef(), floorV = floor.getValuef(), stringsV = strings.getValuef();
        float share = FlowKit.clamp(glints.getValuef() + 0.25f * lift);
        // Two slow sines that never line up, so the patch wanders instead of bouncing.
        float moonAt = 0.5f + 0.32f * (float) Math.sin(clock * 0.11) + 0.16f * (float) Math.sin(clock * 0.067 + 2);

        for (FlowKit.Px p : kit.px) {
            // Each LED has its own cycle of 5 to 9 clock seconds, and sits some cycles out.
            double cycles = clock / (5 + 4 * p.seed) + p.seed * 17;
            int cycle = (int) Math.floor(cycles);
            float at = (float) (cycles - cycle);
            float pick = FlowKit.hash(cycle * 9176 + p.index * 131);
            float on = FlowKit.smooth((share - pick) / 0.12f + 0.5f);
            float swell = (float) Math.sin(Math.PI * at);
            float glint = on * swell * swell * swell * peakV;

            float patch = FlowKit.bump(p.s - moonAt, 0.4f) * moonV;
            float level = FlowKit.screen(glint, patch);
            level = FlowKit.screen(level, lift * 0.4f);

            float bright = FlowKit.light(p, level, floorV, stringsV);
            // Glints are whiter than the water around them.
            colors[p.index] = FlowKit.color(hueV + 14 * (p.seed - 0.5f), satV * (1.25f - 0.75f * glint), bright);
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Moonlight  |  " + kit.caption();
    }
}
