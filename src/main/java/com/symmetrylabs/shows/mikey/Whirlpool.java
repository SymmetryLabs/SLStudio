package com.symmetrylabs.shows.mikey;

import heronarts.lx.LX;
import heronarts.lx.parameter.CompoundParameter;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

/**
 * EXPERIMENTAL. Light circles from wall to wall and tightens around Origin. Pull draws
 * the whole alley in. At 0 it is a slow wide eddy, at 1 a tight fast spiral.
 */
public class Whirlpool extends SLPattern<StripsModel<Strip>> {

    private final CompoundParameter pull = new CompoundParameter("Pull", 0.35, 0, 1)
        .setDescription("0 = wide slow eddy, 1 = tight fast spiral");
    private final CompoundParameter origin = new CompoundParameter("Origin", 0.5, 0, 1)
        .setDescription("Centre of the whirlpool: 0 = south, 0.5 = centre, 1 = north");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.4, 0, 1)
        .setDescription("How fast it turns");
    private final CompoundParameter hue = new CompoundParameter("Hue", 220, 0, 360)
        .setDescription("Colour at the rim");
    private final CompoundParameter hueB = new CompoundParameter("HueB", 175, 0, 360)
        .setDescription("Colour at the centre");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.85, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.15, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private double angle = 0;
    private float drawn = 0;   // smoothed Pull
    private FlowKit kit;

    public Whirlpool(LX lx) {
        super(lx);
        addParameter(pull);
        addParameter(origin);
        addParameter(speed);
        addParameter(hue);
        addParameter(hueB);
        addParameter(sat);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        drawn = FlowKit.glide(drawn, pull.getValuef(), dt, 0.5f, 0.5f);
        angle += dt * FlowKit.lerp(0.4f, 5f, speed.getValuef()) * (0.6f + 0.7f * drawn);
        float centre = origin.getValuef(), satV = sat.getValuef(), hueV = hue.getValuef();
        float hueGap = ((hueB.getValuef() - hueV + 540) % 360) - 180;
        float floorV = floor.getValuef(), stringsV = strings.getValuef();
        for (FlowKit.Px p : kit.px) {
            float d = Math.abs(p.s - centre) / Math.max(centre, 1 - centre);
            // Arms spiral inward: the wall sets the angle, the distance winds it up.
            double turn = angle + (p.string ? 0 : p.side) * Math.PI / 2 + d * FlowKit.lerp(5, 16, drawn);
            float arm = 0.5f + 0.5f * (float) Math.sin(turn);
            float near = FlowKit.bump(d, FlowKit.lerp(1.6f, 0.75f, drawn));
            float level = arm * arm * FlowKit.lerp(0.25f, 1, near);
            level = FlowKit.screen(level, 0.45f * drawn * FlowKit.bump(d, 0.3f));
            colors[p.index] = FlowKit.color(hueV + hueGap * near, satV, FlowKit.light(p, level, floorV, stringsV));
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Whirlpool  |  " + kit.caption();
    }
}
