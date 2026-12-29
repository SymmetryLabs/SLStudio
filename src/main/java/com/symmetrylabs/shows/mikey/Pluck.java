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
 * EXPERIMENTAL. One small patch of light rings and dies away, like a plucked string.
 * Pos places the note, so a melody can climb and fall along the alley.
 *
 * Each note keeps the settings it was fired with.
 */
public class Pluck extends SLPattern<StripsModel<Strip>> {

    private final BooleanParameter fire = new BooleanParameter("Fire", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("Plays one note");
    private final CompoundParameter pos = new CompoundParameter("Pos", 0.5, 0, 1)
        .setDescription("Where the note lands: 0 = south, 1 = north. Set it just before Fire");
    private final CompoundParameter hue = new CompoundParameter("Hue", 180, 0, 360)
        .setDescription("Colour of the note");
    private final CompoundParameter climb = new CompoundParameter("Climb", 40, -120, 120)
        .setDescription("Degrees the colour turns from the south end to the north end");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.6, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter width = new CompoundParameter("Width", 0.08, 0.02, 0.4)
        .setDescription("Size of the note, as a share of the alley");
    private final CompoundParameter ring = new CompoundParameter("Ring", 1.6, 0.3, 8)
        .setDescription("Seconds the note rings on");
    private final CompoundParameter shimmer = new CompoundParameter("Shimmer", 0.3, 0, 1)
        .setDescription("How much the note trembles while it rings");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0, 0, 1)
        .setDescription("Glow between triggers. Keep 0 when it is layered over another look");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final int MAX_NOTES = 12;
    private static final float ATTACK = 0.1f;

    private static final class Note {
        final float pos, hue, sat, width, ring;
        float age = 0;

        Note(Pluck k) {
            pos = k.pos.getValuef();
            hue = k.hue.getValuef() + k.climb.getValuef() * pos;
            sat = k.sat.getValuef();
            width = k.width.getValuef();
            ring = k.ring.getValuef();
        }
    }

    private final FlowKit.Shots<Note> shots = new FlowKit.Shots<>();
    private final List<Note> notes = new ArrayList<>();
    private FlowKit kit;

    public Pluck(LX lx) {
        super(lx);
        addParameter(fire);
        addParameter(pos);
        addParameter(hue);
        addParameter(climb);
        addParameter(sat);
        addParameter(width);
        addParameter(ring);
        addParameter(shimmer);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == fire && fire.isOn()) shots.fire(new Note(this));
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        shots.drainTo(notes, MAX_NOTES);
        for (Iterator<Note> it = notes.iterator(); it.hasNext();) {
            Note e = it.next();
            e.age += dt;
            if (e.age > ATTACK + e.ring) it.remove();
        }

        float hueV = hue.getValuef(), climbV = climb.getValuef(), satV = sat.getValuef(), shimmerV = shimmer.getValuef();
        float floorV = floor.getValuef(), stringsV = strings.getValuef();
        for (FlowKit.Px p : kit.px) {
            if (p.spot) {   // the entrance spots have their own channel
                colors[p.index] = LXColor.BLACK;
                continue;
            }
            float level = 0, best = 0, h = hueV + climbV * p.s, s = satV;
            for (Note e : notes) {
                float v = FlowKit.envelope(e.age, ATTACK, 0, e.ring);
                // The patch opens a little as it fades.
                v *= FlowKit.bump(p.s - e.pos, e.width * (1 + 0.8f * e.age / e.ring) * 1.6f);
                v *= 1 - 0.5f * shimmerV * FlowKit.noise(e.age * 3 + 30 * p.seed, p.index);
                level = FlowKit.screen(level, v);
                if (v > best) {
                    best = v;
                    h = e.hue;
                    s = e.sat;
                }
            }
            colors[p.index] = FlowKit.color(h, s, FlowKit.light(p, level, floorV, stringsV));
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Pluck  |  " + kit.caption();
    }
}
