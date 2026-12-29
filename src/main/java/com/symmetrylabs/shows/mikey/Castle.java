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
 * EXPERIMENTAL. Gold light builds from both ends toward the centre until the whole
 * alley stands lit, with slow bright columns inside it. Fill sets how far it has
 * built. Bell lifts the columns once, for the big accents.
 */
public class Castle extends SLPattern<StripsModel<Strip>> {

    private final CompoundParameter fill = new CompoundParameter("Fill", 1, 0, 1)
        .setDescription("How far the light has built: 0 = only the floor, 1 = the whole alley");
    private final CompoundParameter hue = new CompoundParameter("Hue", 42, 0, 360)
        .setDescription("Main colour");
    private final CompoundParameter hueB = new CompoundParameter("HueB", 28, 0, 360)
        .setDescription("Colour between the columns");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.72, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter columns = new CompoundParameter("Columns", 7, 2, 16)
        .setDescription("Number of bright columns");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.25, 0, 1)
        .setDescription("How slowly the columns sway");
    private final BooleanParameter bell = new BooleanParameter("Bell", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("One lift: columns brighten and turn paler, then settle over 3 s");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.2, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final class Ring {
        float age = 0;
    }

    private final FlowKit.Shots<Ring> shots = new FlowKit.Shots<>();
    private final List<Ring> rings = new ArrayList<>();
    private double clock = 0;
    private float built = -1;   // smoothed Fill; -1 = first frame
    private FlowKit kit;

    public Castle(LX lx) {
        super(lx);
        addParameter(fill);
        addParameter(hue);
        addParameter(hueB);
        addParameter(sat);
        addParameter(columns);
        addParameter(speed);
        addParameter(bell);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == bell && bell.isOn()) shots.fire(new Ring());
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        shots.drainTo(rings, 4);
        for (Iterator<Ring> it = rings.iterator(); it.hasNext();) {
            Ring e = it.next();
            e.age += dt;
            if (e.age > 3.5f) it.remove();
        }

        clock += dt * FlowKit.lerp(0.05f, 1.2f, speed.getValuef());
        built = built < 0 ? fill.getValuef() : FlowKit.glide(built, fill.getValuef(), dt, 0.25f, 0.4f);
        float lift = 0;
        for (Ring e : rings) lift = FlowKit.screen(lift, FlowKit.envelope(e.age, 0.2f, 0.1f, 3));

        float hueV = hue.getValuef(), satV = sat.getValuef(), count = columns.getValuef();
        float hueGap = ((hueB.getValuef() - hueV + 540) % 360) - 180;
        float floorV = floor.getValuef(), stringsV = strings.getValuef();
        for (FlowKit.Px p : kit.px) {
            float fromEnd = 1 - Math.abs(2 * p.s - 1);   // 0 at both ends, 1 at the centre
            float lit = FlowKit.smooth((built * 1.2f - fromEnd) / 0.2f);
            float sway = 0.35f * (float) Math.sin(clock * 0.9 + p.s * 4);
            float column = 0.5f + 0.5f * (float) Math.sin(2 * Math.PI * (p.s * count + sway));
            float level = lit * FlowKit.lerp(0.35f, 0.85f, column * column);
            level = FlowKit.screen(level, lift * lit * FlowKit.lerp(0.35f, 0.8f, column));
            colors[p.index] = FlowKit.color(hueV + hueGap * (1 - column), satV * (1 - 0.4f * lift * column), FlowKit.light(p, level, floorV, stringsV));
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Castle  |  " + kit.caption();
    }
}
