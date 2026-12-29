package com.symmetrylabs.shows.mikey;

import heronarts.lx.LX;
import heronarts.lx.parameter.CompoundParameter;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

/**
 * Two thin trickles that start at the ends of the alley and run to a meeting
 * point, where they pool. South and North set how far each trickle has got,
 * so Vezer decides when each spring appears and when they meet.
 */
public class Springs extends SLPattern<StripsModel<Strip>> {

    private final CompoundParameter hue = new CompoundParameter("Hue", 190, 0, 360)
        .setDescription("Colour of the south trickle");
    private final CompoundParameter hueB = new CompoundParameter("HueB", 165, 0, 360)
        .setDescription("Colour of the north trickle. The pool takes the colour halfway between the two");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.65, 0, 1)
        .setDescription("Saturation");
    private final CompoundParameter south = new CompoundParameter("South", 1, 0, 1)
        .setDescription("How far the south trickle has run: 0 = not started, 1 = at the meeting point");
    private final CompoundParameter north = new CompoundParameter("North", 1, 0, 1)
        .setDescription("How far the north trickle has run: 0 = not started, 1 = at the meeting point");
    private final CompoundParameter meet = new CompoundParameter("Meet", 0.5, 0.1, 0.9)
        .setDescription("Where they meet: 0 = south end, 1 = north end");
    private final CompoundParameter pool = new CompoundParameter("Pool", 0.6, 0, 1)
        .setDescription("Brightness of the pool once both trickles have arrived");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.35, 0, 1)
        .setDescription("How fast the water runs");
    private final CompoundParameter density = new CompoundParameter("Density", 0.4, 0, 1)
        .setDescription("How much water: a few glints up to a busy stream");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.08, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private FlowKit kit;
    private double flow = 0;
    private double time = 0;
    private float southAt = -1, northAt = -1;   // smoothed South and North; -1 = first frame

    public Springs(LX lx) {
        super(lx);
        addParameter(hue);
        addParameter(hueB);
        addParameter(sat);
        addParameter(south);
        addParameter(north);
        addParameter(meet);
        addParameter(pool);
        addParameter(speed);
        addParameter(density);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        time += dt;
        flow += dt * FlowKit.lerp(0.02f, 0.18f, speed.getValuef());

        float hueS = hue.getValuef(), satV = sat.getValuef();
        float hueGap = ((hueB.getValuef() - hueS + 540) % 360) - 180;   // the short way round
        float meetV = meet.getValuef(), floorV = floor.getValuef(), stringsV = strings.getValuef();
        // Follow the knobs smoothly, so a sudden change runs along the alley instead of jumping.
        southAt = southAt < 0 ? south.getValuef() : FlowKit.glide(southAt, south.getValuef(), dt, 0.4f, 0.4f);
        northAt = northAt < 0 ? north.getValuef() : FlowKit.glide(northAt, north.getValuef(), dt, 0.4f, 0.4f);
        float southV = southAt, northV = northAt;
        float gate = FlowKit.lerp(0.72f, 0.38f, density.getValuef());
        float arrived = FlowKit.smooth((Math.min(southV, northV) - 0.85f) / 0.15f);
        float poolV = pool.getValuef() * arrived * (0.85f + 0.15f * (float) Math.sin(time * 0.9));

        for (FlowKit.Px p : kit.px) {
            boolean fromSouth = p.s <= meetV;
            // How far down its own trickle this LED sits: 0 at the end wall, 1 at the meeting point.
            float along = fromSouth ? p.s / meetV : (1 - p.s) / (1 - meetV);
            float run = fromSouth ? southV : northV;
            float length = fromSouth ? meetV : 1 - meetV;

            // Wet behind the head of the trickle, dry ahead of it.
            float wet = FlowKit.smooth((run * 1.15f - along) / 0.15f);
            float glint = FlowKit.noise((along * length - flow) * 22 + (fromSouth ? 0 : 500), p.side * 1.3 + time * 0.25);
            float water = 0.18f + 0.82f * FlowKit.smooth((glint - gate) / 0.3f);
            // The head itself is a little brighter while it is still on its way.
            float head = FlowKit.bump(along - run, 0.14f) * FlowKit.smooth(run / 0.08f) * (1 - arrived);
            float level = wet * water * 0.8f;
            level = FlowKit.screen(level, head * 0.5f);

            float inPool = FlowKit.bump(p.s - meetV, 0.24f) * poolV;
            level = FlowKit.screen(level, inPool);

            float mix = fromSouth ? 0.5f * FlowKit.smooth(along) : 1 - 0.5f * FlowKit.smooth(along);
            float bright = FlowKit.light(p, level, floorV, stringsV);
            colors[p.index] = FlowKit.color(hueS + hueGap * mix, satV, bright);
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Springs  |  " + kit.caption();
    }
}
