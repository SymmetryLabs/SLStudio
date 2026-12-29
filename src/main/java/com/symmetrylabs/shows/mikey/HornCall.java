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
 * A warm swell that blooms from one end of the alley and fades, like a horn
 * calling through the trees. Dark until Fire. Calls can overlap, so firing
 * from alternate ends gives call and answer.
 *
 * Each call keeps the settings it was fired with.
 */
public class HornCall extends SLPattern<StripsModel<Strip>> {

    private static final int MAX_CALLS = 6;

    private final BooleanParameter fire = new BooleanParameter("Fire", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("Starts one call");
    private final CompoundParameter origin = new CompoundParameter("Origin", 0, 0, 1)
        .setDescription("Where the call starts: 0 = south, 0.5 = centre, 1 = north");
    private final CompoundParameter hue = new CompoundParameter("Hue", 28, 0, 360)
        .setDescription("Colour at the start of the call");
    private final CompoundParameter shift = new CompoundParameter("Shift", -12, -60, 60)
        .setDescription("How many degrees the colour has turned by the far end");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.88, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.6, 0, 1)
        .setDescription("How fast the call crosses the alley: 0 = 5 s, 1 = 0.4 s");
    private final CompoundParameter rise = new CompoundParameter("Rise", 0.4, 0.15, 3)
        .setDescription("Seconds each light takes to swell up");
    private final CompoundParameter hold = new CompoundParameter("Hold", 0.6, 0, 6)
        .setDescription("Seconds at full before it fades");
    private final CompoundParameter fade = new CompoundParameter("Fade", 3.5, 0.5, 12)
        .setDescription("Seconds to fade away");
    private final CompoundParameter reach = new CompoundParameter("Reach", 0.7, 0, 1)
        .setDescription("How much of the call is left at the far end");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0, 0, 1)
        .setDescription("Glow between calls. Keep 0 when it is layered over another look");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final class Call {
        final float origin, hue, shift, sat, travel, rise, hold, fade, reach;
        float age = 0;

        Call(HornCall h) {
            origin = h.origin.getValuef();
            hue = h.hue.getValuef();
            shift = h.shift.getValuef();
            sat = h.sat.getValuef();
            travel = FlowKit.lerp(5f, 0.4f, (float) Math.sqrt(h.speed.getValuef()));
            rise = h.rise.getValuef();
            hold = h.hold.getValuef();
            fade = h.fade.getValuef();
            reach = h.reach.getValuef();
        }

        boolean done() {
            return age > travel + rise + hold + fade;
        }
    }

    private final FlowKit.Shots<Call> shots = new FlowKit.Shots<>();
    private final List<Call> calls = new ArrayList<>();
    private FlowKit kit;

    public HornCall(LX lx) {
        super(lx);
        addParameter(fire);
        addParameter(origin);
        addParameter(hue);
        addParameter(shift);
        addParameter(sat);
        addParameter(speed);
        addParameter(rise);
        addParameter(hold);
        addParameter(fade);
        addParameter(reach);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == fire && fire.isOn()) shots.fire(new Call(this));
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        shots.drainTo(calls, MAX_CALLS);
        for (Iterator<Call> it = calls.iterator(); it.hasNext();) {
            Call c = it.next();
            c.age += dt;
            if (c.done()) it.remove();
        }

        float hueV = hue.getValuef(), satV = sat.getValuef();
        float floorV = floor.getValuef(), stringsV = strings.getValuef();

        for (FlowKit.Px p : kit.px) {
            if (p.spot) {   // the entrance spots have their own channel
                colors[p.index] = LXColor.BLACK;
                continue;
            }
            float level = 0, best = 0, h = hueV, s = satV;
            for (Call c : calls) {
                // 0 at the origin, 1 at whichever end is farther away.
                float d = Math.abs(p.s - c.origin) / Math.max(c.origin, 1 - c.origin);
                float v = FlowKit.envelope(c.age - d * c.travel, c.rise, c.hold, c.fade);
                v *= FlowKit.lerp(1, c.reach, FlowKit.smooth(d));
                level = FlowKit.screen(level, v);
                if (v > best) {
                    best = v;
                    h = c.hue + c.shift * d;
                    s = c.sat;
                }
            }
            float bright = FlowKit.light(p, level, floorV, stringsV);
            colors[p.index] = FlowKit.color(h, s, bright);
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "HornCall  |  " + kit.caption();
    }
}
