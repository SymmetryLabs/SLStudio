package com.symmetrylabs.shows.mikey;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.LXParameter;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

/**
 * EXPERIMENTAL. A call that bounces: one soft wave runs down the alley, turns at the
 * end and comes back, dimmer each time. For horns answering across a valley.
 *
 * Each wave keeps the settings it was fired with.
 */
public class Echo extends SLPattern<StripsModel<Strip>> {

    private final BooleanParameter fire = new BooleanParameter("Fire", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("Sends one wave");
    private final CompoundParameter origin = new CompoundParameter("Origin", 0, 0, 1)
        .setDescription("0 = starts at the south end, 1 = starts at the north end");
    private final CompoundParameter travel = new CompoundParameter("Travel", 1.6, 0.4, 8)
        .setDescription("Seconds for one length of the alley");
    private final CompoundParameter bounces = new CompoundParameter("Bounces", 3, 0, 6)
        .setDescription("How many times it comes back");
    private final CompoundParameter keep = new CompoundParameter("Keep", 0.6, 0.1, 0.95)
        .setDescription("How much is left after each bounce");
    private final CompoundParameter width = new CompoundParameter("Width", 0.18, 0.05, 0.5)
        .setDescription("Size of the wave, as a share of the alley");
    private final CompoundParameter hue = new CompoundParameter("Hue", 30, 0, 360)
        .setDescription("Colour of the first pass");
    private final CompoundParameter shift = new CompoundParameter("Shift", -9, -90, 90)
        .setDescription("Degrees the colour turns with each bounce");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.8, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0, 0, 1)
        .setDescription("Glow between triggers. Keep 0 when it is layered over another look");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final class Wave {
        final boolean fromNorth;
        final float travel, keep, width, hue, shift, sat;
        final int passes;
        float age = 0;

        Wave(Echo e) {
            fromNorth = e.origin.getValuef() >= 0.5f;
            travel = e.travel.getValuef();
            keep = e.keep.getValuef();
            width = e.width.getValuef() * 1.6f;
            hue = e.hue.getValuef();
            shift = e.shift.getValuef();
            sat = e.sat.getValuef();
            passes = 1 + Math.round(e.bounces.getValuef());
        }
    }

    private final FlowKit.Shots<Wave> shots = new FlowKit.Shots<>();
    private final List<Wave> waves = new ArrayList<>();
    private FlowKit kit;

    public Echo(LX lx) {
        super(lx);
        addParameter(fire);
        addParameter(origin);
        addParameter(travel);
        addParameter(bounces);
        addParameter(keep);
        addParameter(width);
        addParameter(hue);
        addParameter(shift);
        addParameter(sat);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == fire && fire.isOn()) shots.fire(new Wave(this));
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        shots.drainTo(waves, 5);
        for (Iterator<Wave> it = waves.iterator(); it.hasNext();) {
            Wave e = it.next();
            e.age += dt;
            if (e.age > (e.passes + 1) * e.travel) it.remove();
        }

        float hueV = hue.getValuef(), satV = sat.getValuef();
        float floorV = floor.getValuef(), stringsV = strings.getValuef();
        for (FlowKit.Px p : kit.px) {
            if (p.spot) {   // the entrance spots have their own channel
                colors[p.index] = LXColor.BLACK;
                continue;
            }
            float level = 0, best = 0, h = hueV, s = satV;
            for (Wave e : waves) {
                float far = e.fromNorth ? 1 - p.s : p.s;   // distance from where it started
                // Swells in from the wall it starts at, and fades out as the last pass ends.
                float gain = FlowKit.smooth(e.age / 0.3f) * FlowKit.smooth((e.passes - e.age / e.travel) / 0.35f);
                for (int n = Math.max(0, (int) (e.age / e.travel) - 1); n < e.passes; n++) {
                    float front = e.age / e.travel - n;
                    if (front < -e.width) break;
                    float d = (n % 2 == 0 ? far : 1 - far) - front;
                    float v = FlowKit.bump(d, d > 0 ? e.width : e.width * 1.8f) * gain;
                    // The turn itself is shared by two passes, so ease from one strength to the next.
                    v *= (float) Math.pow(e.keep, Math.max(0, e.age / e.travel - 0.5f));
                    if (v > best) {
                        best = v;
                        h = e.hue + e.shift * Math.min(e.passes - 1, e.age / e.travel);
                        s = e.sat;
                    }
                    level = Math.max(level, v);
                }
            }
            colors[p.index] = FlowKit.color(h, s, FlowKit.light(p, level, floorV, stringsV));
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Echo  |  " + kit.caption();
    }
}
