package com.symmetrylabs.shows.mikey;

import java.util.ArrayList;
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
 * EXPERIMENTAL. A full bed of one colour that turns to the next colour on a trigger:
 * set Hue and Sat, then Fire, and the new colour rolls along the alley from
 * Origin and stays. For clean colour changes on a downbeat.
 */
public class ColorTurn extends SLPattern<StripsModel<Strip>> {

    private final BooleanParameter fire = new BooleanParameter("Fire", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("Rolls the colour in Hue and Sat along the alley");
    private final CompoundParameter hue = new CompoundParameter("Hue", 205, 0, 360)
        .setDescription("The next colour. Nothing changes until Fire");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.8, 0, 1)
        .setDescription("Saturation of the next colour");
    private final CompoundParameter origin = new CompoundParameter("Origin", 0, 0, 1)
        .setDescription("Where the change starts: 0 = south, 0.5 = centre, 1 = north");
    private final CompoundParameter travel = new CompoundParameter("Travel", 1.5, 0.2, 12)
        .setDescription("Seconds the change takes to cross the alley");
    private final CompoundParameter edge = new CompoundParameter("Edge", 0.3, 0.05, 1)
        .setDescription("Softness of the edge between the two colours");
    private final CompoundParameter lip = new CompoundParameter("Lip", 0.35, 0, 1)
        .setDescription("Extra brightness on the leading edge");
    private final CompoundParameter level = new CompoundParameter("Level", 0.6, 0, 1)
        .setDescription("Brightness of the bed");
    private final CompoundParameter ripple = new CompoundParameter("Ripple", 0.3, 0, 1)
        .setDescription("Slow movement in the bed, so it never sits still");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.2, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final class Turn {
        final float hue, sat, origin, travel, edge;
        float age = 0;

        Turn(ColorTurn c) {
            hue = c.hue.getValuef();
            sat = c.sat.getValuef();
            origin = c.origin.getValuef();
            travel = c.travel.getValuef();
            edge = c.edge.getValuef();
        }

        /** 0 before the change reaches s, 1 once it has passed. */
        float passed(float s) {
            float d = Math.abs(s - origin) / Math.max(origin, 1 - origin);
            return (age / travel * (1 + edge) - d) / edge;
        }
    }

    private final FlowKit.Shots<Turn> shots = new FlowKit.Shots<>();
    private final List<Turn> turns = new ArrayList<>();   // the first one is the colour everywhere
    private double time = 0;
    private FlowKit kit;

    public ColorTurn(LX lx) {
        super(lx);
        addParameter(fire);
        addParameter(hue);
        addParameter(sat);
        addParameter(origin);
        addParameter(travel);
        addParameter(edge);
        addParameter(lip);
        addParameter(level);
        addParameter(ripple);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == fire && fire.isOn()) shots.fire(new Turn(this));
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        time += dt;
        if (turns.isEmpty()) {
            Turn first = new Turn(this);
            first.age = 1000;
            turns.add(first);
        }
        shots.drainTo(turns, 8);
        for (Turn t : turns) t.age += dt;
        // Once a change has crossed the whole alley, forget the colours under it.
        for (int i = turns.size() - 1; i > 0; i--) {
            if (turns.get(i).age > turns.get(i).travel + 0.5f) {
                turns.subList(0, i).clear();
                break;
            }
        }

        float lipV = lip.getValuef(), levelV = level.getValuef(), rippleV = ripple.getValuef();
        float floorV = floor.getValuef(), stringsV = strings.getValuef();
        for (FlowKit.Px p : kit.px) {
            float wave = FlowKit.noise(p.s * 5 - time * 0.25, p.side * 0.7 + time * 0.1);
            float level = levelV * (1 - rippleV * (1 - wave));
            // Strings only catch the moving highlights, so they never outline the edges.
            float bright = FlowKit.light(p, p.string ? level * wave * wave : level, floorV, stringsV);
            Turn base = turns.get(0);
            int c = FlowKit.color(base.hue, base.sat, bright);
            for (int i = 1; i < turns.size(); i++) {
                Turn t = turns.get(i);
                float k = t.passed(p.s);
                if (k <= 0) continue;
                float edgeGlow = FlowKit.light(p, FlowKit.bump(k - 0.7f, 0.9f) * lipV, 0, stringsV);
                int next = FlowKit.color(t.hue, t.sat, FlowKit.screen(bright, edgeGlow));
                // Mix the light itself, not the hue, so no stray colours appear between the two.
                c = LXColor.lerp(c, next, FlowKit.smooth(k));
            }
            colors[p.index] = c;
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "ColorTurn  |  " + kit.caption();
    }
}
