package com.symmetrylabs.shows.mikey;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

/**
 * EXPERIMENTAL. Two colours travel in opposite directions and pass through each other.
 * Each colour leans to its own wall. Good for two voices, or two rivers.
 */
public class Weave extends SLPattern<StripsModel<Strip>> {

    private final CompoundParameter hue = new CompoundParameter("Hue", 195, 0, 360)
        .setDescription("Colour of the northbound strand");
    private final CompoundParameter hueB = new CompoundParameter("HueB", 285, 0, 360)
        .setDescription("Colour of the southbound strand");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.82, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.35, 0, 1)
        .setDescription("How fast the strands travel");
    private final CompoundParameter size = new CompoundParameter("Size", 0.5, 0, 1)
        .setDescription("Length of the strands");
    private final CompoundParameter sides = new CompoundParameter("Sides", 0.6, 0, 1)
        .setDescription("How strongly each strand keeps to its own wall");
    private final CompoundParameter balance = new CompoundParameter("Balance", 0.5, 0, 1)
        .setDescription("0 = only the northbound strand, 0.5 = both, 1 = only the southbound one");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.18, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private double flow = 0;
    private double time = 0;
    private FlowKit kit;

    public Weave(LX lx) {
        super(lx);
        addParameter(hue);
        addParameter(hueB);
        addParameter(sat);
        addParameter(speed);
        addParameter(size);
        addParameter(sides);
        addParameter(balance);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        time += dt;
        flow += dt * FlowKit.lerp(0.01f, 0.16f, speed.getValuef());
        float waves = FlowKit.lerp(6, 1.5f, size.getValuef()), sidesV = sides.getValuef();
        float bal = 2 * balance.getValuef();
        float gainA = Math.min(1, 2 - bal), gainB = Math.min(1, bal);
        float satV = sat.getValuef(), floorV = floor.getValuef(), stringsV = strings.getValuef();
        float hueA = hue.getValuef(), hueBV = hueB.getValuef();
        for (FlowKit.Px p : kit.px) {
            float bend = 0.5f * FlowKit.noise(p.s * 3, time * 0.1);
            float a = 0.5f + 0.5f * (float) Math.sin(2 * Math.PI * ((p.s - flow) * waves + bend));
            float b = 0.5f + 0.5f * (float) Math.sin(2 * Math.PI * ((p.s + flow) * waves - bend + 0.25));
            a = a * a * gainA * (1 - sidesV * FlowKit.smooth(0.5f + 0.5f * p.side));
            b = b * b * gainB * (1 - sidesV * FlowKit.smooth(0.5f - 0.5f * p.side));
            // Share the floor between the two colours so dark stretches keep both.
            float share = (a + 0.05f) / (a + b + 0.1f);
            int ca = FlowKit.color(hueA, satV, FlowKit.light(p, a * 0.9f, floorV * share, stringsV));
            int cb = FlowKit.color(hueBV, satV, FlowKit.light(p, b * 0.9f, floorV * (1 - share), stringsV));
            int c = LXColor.blend(ca, cb, LXColor.Blend.SCREEN);
            colors[p.index] = c;
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Weave  |  " + kit.caption();
    }
}
