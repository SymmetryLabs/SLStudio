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
 * One soft pulse of colour for a single musical hit. Dark until Fire.
 * The pulse has blurred edges, swells instead of snapping on, and opens
 * outward a little while it fades.
 *
 * Each pulse keeps the settings it was fired with.
 */
public class Accent extends SLPattern<StripsModel<Strip>> {

    private static final int MAX_PULSES = 6;

    private final BooleanParameter fire = new BooleanParameter("Fire", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("Starts one pulse");
    private final CompoundParameter hue = new CompoundParameter("Hue", 40, 0, 360)
        .setDescription("Colour of the pulse");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.6, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter peak = new CompoundParameter("Peak", 0.9, 0, 1)
        .setDescription("Brightness at the top of the pulse");
    private final CompoundParameter origin = new CompoundParameter("Origin", 0.5, 0, 1)
        .setDescription("Centre of the pulse: 0 = south, 0.5 = centre, 1 = north");
    private final CompoundParameter spread = new CompoundParameter("Spread", 1, 0, 1)
        .setDescription("Size: 0 = a small patch, 1 = the whole alley");
    private final CompoundParameter bloom = new CompoundParameter("Bloom", 0.4, 0, 1)
        .setDescription("How much the pulse opens outward as it fades");
    private final CompoundParameter attack = new CompoundParameter("Attack", 0.18, 0.1, 2)
        .setDescription("Seconds to swell up. Can't go below 0.1, so it never flashes on");
    private final CompoundParameter decay = new CompoundParameter("Decay", 2.5, 0.5, 12)
        .setDescription("Seconds to fade away");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0, 0, 1)
        .setDescription("Glow between pulses. Keep 0 when it is layered over another look");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final class Pulse {
        final float origin, hue, sat, peak, spread, bloom, attack, decay;
        float age = 0;

        Pulse(Accent a) {
            origin = a.origin.getValuef();
            hue = a.hue.getValuef();
            sat = a.sat.getValuef();
            peak = a.peak.getValuef();
            spread = a.spread.getValuef();
            bloom = a.bloom.getValuef();
            attack = a.attack.getValuef();
            decay = a.decay.getValuef();
        }

        boolean done() {
            return age > attack + decay;
        }

        float level(float s) {
            float v = FlowKit.envelope(age, attack, 0, decay) * peak;
            float open = 1 + bloom * FlowKit.clamp(age / (attack + decay));
            float patch = FlowKit.bump(s - origin, FlowKit.lerp(0.12f, 1.1f, spread) * open);
            // At full Spread the whole alley lifts, only slightly stronger at the centre.
            return v * FlowKit.lerp(patch, 1, 0.75f * FlowKit.smooth((spread - 0.6f) / 0.4f));
        }
    }

    private final FlowKit.Shots<Pulse> shots = new FlowKit.Shots<>();
    private final List<Pulse> pulses = new ArrayList<>();
    private FlowKit kit;

    public Accent(LX lx) {
        super(lx);
        addParameter(fire);
        addParameter(hue);
        addParameter(sat);
        addParameter(peak);
        addParameter(origin);
        addParameter(spread);
        addParameter(bloom);
        addParameter(attack);
        addParameter(decay);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == fire && fire.isOn()) shots.fire(new Pulse(this));
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        shots.drainTo(pulses, MAX_PULSES);
        for (Iterator<Pulse> it = pulses.iterator(); it.hasNext();) {
            Pulse u = it.next();
            u.age += dt;
            if (u.done()) it.remove();
        }

        float hueV = hue.getValuef(), satV = sat.getValuef();
        float floorV = floor.getValuef(), stringsV = strings.getValuef();

        for (FlowKit.Px p : kit.px) {
            if (p.spot) {   // the entrance spots have their own channel
                colors[p.index] = LXColor.BLACK;
                continue;
            }
            float level = 0, best = 0, h = hueV, s = satV;
            for (Pulse u : pulses) {
                float v = u.level(p.s);
                // The strongest pulse wins, so quick repeats stay smooth and don't pile up to white.
                level = Math.max(level, v);
                if (v > best) {
                    best = v;
                    h = u.hue;
                    s = u.sat;
                }
            }
            float bright = FlowKit.light(p, level, floorV, stringsV);
            colors[p.index] = FlowKit.color(h, s, bright);
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Accent  |  " + kit.caption();
    }
}
