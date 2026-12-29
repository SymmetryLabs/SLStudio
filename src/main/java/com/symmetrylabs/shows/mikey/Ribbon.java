package com.symmetrylabs.shows.mikey;

import heronarts.lx.LX;
import heronarts.lx.parameter.CompoundParameter;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

/**
 * EXPERIMENTAL. One soft ribbon of light that goes where Pos tells it and leaves a
 * glowing trail. Draw a melody as a curve in Vezer: pitch to Pos, loudness to Level.
 * Wander moves it on its own when nothing is driving it.
 */
public class Ribbon extends SLPattern<StripsModel<Strip>> {

    private final CompoundParameter pos = new CompoundParameter("Pos", 0.5, 0, 1)
        .setDescription("Where the ribbon is: 0 = south, 1 = north");
    private final CompoundParameter level = new CompoundParameter("Level", 1, 0, 1)
        .setDescription("Brightness of the ribbon");
    private final CompoundParameter width = new CompoundParameter("Width", 0.12, 0.03, 0.5)
        .setDescription("Size of the ribbon, as a share of the alley");
    private final CompoundParameter trail = new CompoundParameter("Trail", 2.5, 0.2, 10)
        .setDescription("Seconds the trail takes to fade");
    private final CompoundParameter glideTime = new CompoundParameter("Glide", 0.4, 0.05, 3)
        .setDescription("How lazily the ribbon follows Pos, in seconds");
    private final CompoundParameter wander = new CompoundParameter("Wander", 0.35, 0, 1)
        .setDescription("How far it drifts by itself. Set 0 when Vezer drives Pos");
    private final CompoundParameter hue = new CompoundParameter("Hue", 45, 0, 360)
        .setDescription("Colour of the ribbon");
    private final CompoundParameter trailHue = new CompoundParameter("TrailHue", -50, -180, 180)
        .setDescription("Degrees the colour turns as the trail fades");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.6, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.05, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private double time = 0;
    private float at = 0.5f;
    private float[] glow = new float[0];   // what is left of the ribbon at each LED
    private FlowKit kit;

    public Ribbon(LX lx) {
        super(lx);
        addParameter(pos);
        addParameter(level);
        addParameter(width);
        addParameter(trail);
        addParameter(glideTime);
        addParameter(wander);
        addParameter(hue);
        addParameter(trailHue);
        addParameter(sat);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) {
            kit = new FlowKit(model);
            glow = new float[kit.px.length];
        }
        float dt = FlowKit.seconds(deltaMs);
        time += dt;
        double drift = 0.6 * Math.sin(time * 0.37) + 0.4 * Math.sin(time * 0.23 + 1);
        float target = FlowKit.clamp(pos.getValuef() + 0.5f * wander.getValuef() * (float) drift);
        float before = at;
        at = FlowKit.glide(at, target, dt, glideTime.getValuef(), glideTime.getValuef());

        float hueV = hue.getValuef(), turn = trailHue.getValuef(), satV = sat.getValuef();
        float widthV = width.getValuef() * 1.6f, levelV = level.getValuef();
        float fade = (float) Math.exp(-dt * 3 / trail.getValuef());
        float floorV = floor.getValuef(), stringsV = strings.getValuef();
        float lo = Math.min(before, at), hi = Math.max(before, at);
        for (int i = 0; i < kit.px.length; i++) {
            FlowKit.Px p = kit.px[i];
            // Distance to the stretch covered this frame, so a fast move leaves no holes.
            float d = p.s < lo ? lo - p.s : p.s > hi ? p.s - hi : 0;
            float ribbon = FlowKit.bump(d, widthV) * levelV;
            float left = glow[i] * fade;
            glow[i] = ribbon > left ? FlowKit.glide(left, ribbon, dt, 0.08f, 0.08f) : left;
            float old = FlowKit.clamp(1 - ribbon / Math.max(0.02f, glow[i]));
            colors[p.index] = FlowKit.color(hueV + turn * old, satV, FlowKit.light(p, glow[i], floorV, stringsV));
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Ribbon  |  " + kit.caption();
    }
}
