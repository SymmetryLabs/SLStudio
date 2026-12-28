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
 * EXPERIMENTAL. Drops of light leap outward from Origin, slow down and settle, like a
 * fountain. It plays gently by itself; Jet throws a handful at once.
 */
public class Fountain extends SLPattern<StripsModel<Strip>> {

    private final BooleanParameter jet = new BooleanParameter("Jet", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("Throws a handful of drops");
    private final CompoundParameter rate = new CompoundParameter("Rate", 0.35, 0, 1)
        .setDescription("How many drops leap by themselves. 0 = only on Jet");
    private final CompoundParameter origin = new CompoundParameter("Origin", 0.5, 0, 1)
        .setDescription("Where the fountain stands: 0 = south, 0.5 = centre, 1 = north");
    private final CompoundParameter throwing = new CompoundParameter("Throw", 0.6, 0.1, 1)
        .setDescription("How far the drops fly");
    private final CompoundParameter life = new CompoundParameter("Life", 3, 1, 8)
        .setDescription("Seconds a drop lasts");
    private final CompoundParameter hue = new CompoundParameter("Hue", 48, 0, 360)
        .setDescription("Colour as a drop leaves");
    private final CompoundParameter hueB = new CompoundParameter("HueB", 340, 0, 360)
        .setDescription("Colour as it settles");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.7, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.12, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final int MAX_DROPS = 60, JET_DROPS = 14;

    private static final class Drop {
        final float from, reach, life, wall;
        float age = 0;

        Drop(float from, float reach, float life, float wall) {
            this.from = from;
            this.reach = reach;
            this.life = life;
            this.wall = wall;
        }
    }

    private final FlowKit.Shots<Float> shots = new FlowKit.Shots<>();
    private final List<Float> jets = new ArrayList<>();
    private final List<Drop> drops = new ArrayList<>();
    private int thrown = 0;
    private float due = 0;

    private void launch(float from) {
        if (drops.size() >= MAX_DROPS) return;
        thrown++;
        float dir = thrown % 2 == 0 ? 1 : -1;
        float reach = throwing.getValuef() * FlowKit.lerp(0.25f, 0.95f, FlowKit.hash(thrown * 31));
        drops.add(new Drop(from, dir * reach, life.getValuef() * FlowKit.lerp(0.7f, 1.2f, FlowKit.hash(thrown * 57 + 5)),
            2 * FlowKit.hash(thrown * 91 + 9) - 1));
    }
    private FlowKit kit;

    public Fountain(LX lx) {
        super(lx);
        addParameter(jet);
        addParameter(rate);
        addParameter(origin);
        addParameter(throwing);
        addParameter(life);
        addParameter(hue);
        addParameter(hueB);
        addParameter(sat);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == jet && jet.isOn()) shots.fire(origin.getValuef());
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        shots.drainTo(jets, 4);
        for (float from : jets) {
            for (int i = 0; i < JET_DROPS; i++) launch(from);
        }
        jets.clear();
        due += dt * 7 * rate.getValuef();
        while (due >= 1) {
            due--;
            launch(origin.getValuef());
        }
        for (Iterator<Drop> it = drops.iterator(); it.hasNext();) {
            Drop e = it.next();
            e.age += dt;
            if (e.age > e.life) it.remove();
        }

        float hueV = hue.getValuef(), satV = sat.getValuef();
        float hueGap = ((hueB.getValuef() - hueV + 540) % 360) - 180;
        float floorV = floor.getValuef(), stringsV = strings.getValuef();
        for (FlowKit.Px p : kit.px) {
            float level = 0, best = 0, old = 1;
            for (Drop e : drops) {
                float k = e.age / e.life;
                float at = e.from + e.reach * (1 - (1 - k) * (1 - k));   // fast at first, then slows to a stop
                float d = Math.abs(p.s - at);
                if (d > 0.1f) continue;
                float v = FlowKit.bump(d, 0.035f + 0.05f * k) * FlowKit.smooth(e.age / 0.15f) * FlowKit.smooth((1 - k) / 0.7f);
                v *= p.string ? 1 : 1 - 0.35f * Math.abs(p.side - e.wall);
                if (v > best) {
                    best = v;
                    old = k;
                }
                level = Math.max(level, v);
            }
            colors[p.index] = FlowKit.color(hueV + hueGap * old, satV * (0.6f + 0.4f * old), FlowKit.light(p, level, floorV, stringsV));
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Fountain  |  " + kit.caption();
    }
}
