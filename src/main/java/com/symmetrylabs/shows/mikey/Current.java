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
 * A river flowing along the alley: long soft waves with a slowly wandering
 * colour. Surge sends one bright crest down the river for a musical swell.
 */
public class Current extends SLPattern<StripsModel<Strip>> {

    private static final int MAX_CRESTS = 6;
    private static final float MAX_SPEED = 0.2f;      // alley lengths per second at Speed 1
    private static final float CREST_WIDTH = 0.16f;   // alley lengths
    private static final float CREST_SECONDS = 4.5f;  // time to travel the whole alley

    private final CompoundParameter hue = new CompoundParameter("Hue", 200, 0, 360)
        .setDescription("Main colour of the river");
    private final CompoundParameter spread = new CompoundParameter("Spread", 35, 0, 120)
        .setDescription("How many degrees the colour wanders either side of Hue");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.85, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.3, 0, 1)
        .setDescription("How fast the river flows");
    private final CompoundParameter dir = new CompoundParameter("Dir", 1, -1, 1)
        .setDescription("Flow direction: 1 = to the north, 0 = still, -1 = to the south");
    private final CompoundParameter size = new CompoundParameter("Size", 0.5, 0, 1)
        .setDescription("Length of the waves");
    private final CompoundParameter turb = new CompoundParameter("Turb", 0.35, 0, 1)
        .setDescription("How uneven and restless the water is");
    private final CompoundParameter contrast = new CompoundParameter("Contrast", 0.7, 0, 1)
        .setDescription("Difference between crests and troughs");
    private final BooleanParameter surge = new BooleanParameter("Surge", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("Sends one bright crest along the river");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.25, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final class Crest {
        final boolean north;
        float age = 0;
        Crest(boolean north) { this.north = north; }
    }

    private final FlowKit.Shots<Crest> shots = new FlowKit.Shots<>();
    private final List<Crest> crests = new ArrayList<>();
    private FlowKit kit;
    private double flow = 0;      // distance travelled, in alley lengths
    private double time = 0;
    private float velocity = 0;

    public Current(LX lx) {
        super(lx);
        addParameter(hue);
        addParameter(spread);
        addParameter(sat);
        addParameter(speed);
        addParameter(dir);
        addParameter(size);
        addParameter(turb);
        addParameter(contrast);
        addParameter(surge);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == surge && surge.isOn()) shots.fire(new Crest(dir.getValuef() >= 0));
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        time += dt;
        velocity = FlowKit.glide(velocity, speed.getValuef() * dir.getValuef() * MAX_SPEED, dt, 0.7f, 0.7f);
        flow += velocity * dt;

        shots.drainTo(crests, MAX_CRESTS);
        for (Iterator<Crest> it = crests.iterator(); it.hasNext();) {
            Crest c = it.next();
            c.age += dt;
            if (c.age > CREST_SECONDS * (1 + 2 * CREST_WIDTH)) it.remove();
        }

        float hueV = hue.getValuef(), spreadV = spread.getValuef(), satV = sat.getValuef();
        float waves = FlowKit.lerp(5f, 1.5f, size.getValuef());   // waves that fit in the alley
        float turbV = turb.getValuef(), contrastV = contrast.getValuef();
        float floorV = floor.getValuef(), stringsV = strings.getValuef();

        for (FlowKit.Px p : kit.px) {
            double at = p.s - flow;
            // The wobble bends the waves, so the two walls and the crests never line up like a chaser.
            float wobble = FlowKit.noise(at * 4, time * 0.12 + p.side * 0.4) - 0.5f;
            float small = FlowKit.noise(at * 13, time * 0.35 + p.side * 1.5 + 40) - 0.5f;
            double phase = at * waves + p.side * 0.06 + turbV * 1.1 * wobble;
            float wave = 0.5f + 0.5f * (float) Math.sin(2 * Math.PI * phase);
            float level = FlowKit.lerp(0.55f, wave, contrastV);
            level = FlowKit.clamp(level + turbV * 0.6f * small);

            float crest = 0;
            for (Crest c : crests) {
                float front = c.age / CREST_SECONDS - CREST_WIDTH;
                float d = (c.north ? p.s : 1 - p.s) - front;
                // Short rise ahead of the crest, longer tail behind it.
                crest = Math.max(crest, FlowKit.bump(d, d > 0 ? CREST_WIDTH : CREST_WIDTH * 1.8f));
            }
            level = FlowKit.screen(level * 0.8f, crest * 0.85f);

            float drift = 2 * FlowKit.noise(at * 2.2 + 9, time * 0.05) - 1;
            float bright = FlowKit.light(p, level, floorV, stringsV);
            colors[p.index] = FlowKit.color(hueV + spreadV * drift, satV * (1 - 0.25f * crest), bright);
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Current  |  " + kit.caption();
    }
}
