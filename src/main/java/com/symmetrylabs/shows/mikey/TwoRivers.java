package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;

/**
 * Flowing water where every river has its own level: St Joe on the west side,
 * St Mary on the east side, and the north end with the Maumee. Bars and strings
 * are separate too, so one river can run on its bars while the other runs on
 * its strings, until they join.
 *
 * The west side flows north and the east side flows south, so the water
 * swirls around the alley.
 */
public class TwoRivers extends SLPattern<StripsModel<Strip>> {

    private final CompoundParameter joeBars = level("JoeBars", "South-west bars (St Joe)");
    private final CompoundParameter joeStrings = level("JoeStrings", "St Joe strings");
    private final CompoundParameter maryBars = level("MaryBars", "South-east bars (St Mary)");
    private final CompoundParameter maryStrings = level("MaryStrings", "St Mary strings");
    private final CompoundParameter northBars = level("NorthBars", "North-west bars");
    private final CompoundParameter maumee = level("Maumee", "Maumee strings");
    private final CompoundParameter joeHue = new CompoundParameter("JoeHue", 180, 0, 360)
        .setDescription("Colour of the west side");
    private final CompoundParameter maryHue = new CompoundParameter("MaryHue", 320, 0, 360)
        .setDescription("Colour of the east side");
    private final CompoundParameter spread = new CompoundParameter("Spread", 25, 0, 90)
        .setDescription("How many degrees the colour changes along the water");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.7, 0, 1)
        .setDescription("Saturation. Crests are always a little paler");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.4, 0, 1)
        .setDescription("How fast the water runs");
    private final CompoundParameter roll = new CompoundParameter("Roll", 0, 0, 1)
        .setDescription("0 = small trickling glints, 1 = long rolling waves");
    private final CompoundParameter depth = new CompoundParameter("Depth", 0.7, 0, 1)
        .setDescription("Difference between crests and troughs");

    private static final float NORTH_FROM = 0.52f;   // the gap between the two halves

    private FlowKit kit;
    private double phase = 0;
    private double time = 0, twinkle = 0;
    private final float[] now = new float[6];
    private boolean started = false;

    /**
     * The Maumee strings look best as loose points of light: fully lit they draw a hard edge around
     * the north end. About a third of the points glow at any time, each fading in and out on its own.
     */
    static float scatter(int index, double twinkle) {
        return FlowKit.smooth((FlowKit.noise(index, twinkle) - 0.5f) / 0.3f);
    }

    private static CompoundParameter level(String name, String what) {
        CompoundParameter p = new CompoundParameter(name, 1, 0, 1);
        p.setDescription("Brightness: " + what);
        return p;
    }

    public TwoRivers(LX lx) {
        super(lx);
        addParameter(joeBars);
        addParameter(joeStrings);
        addParameter(maryBars);
        addParameter(maryStrings);
        addParameter(northBars);
        addParameter(maumee);
        addParameter(joeHue);
        addParameter(maryHue);
        addParameter(spread);
        addParameter(sat);
        addParameter(speed);
        addParameter(roll);
        addParameter(depth);
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) kit = new FlowKit(model);
        float dt = FlowKit.seconds(deltaMs);
        time += dt;
        twinkle += dt * FlowKit.lerp(0.35f, 2.5f, speed.getValuef());
        phase += dt * FlowKit.lerp(0.02f, 0.30f, speed.getValuef());

        CompoundParameter[] want = {joeBars, joeStrings, maryBars, maryStrings, northBars, maumee};
        for (int i = 0; i < now.length; i++) {
            now[i] = started ? FlowKit.glide(now[i], want[i].getValuef(), dt, 0.06f, 0.12f) : want[i].getValuef();
        }
        started = true;

        float rollV = roll.getValuef(), depthV = depth.getValuef(), satV = sat.getValuef();
        float spreadV = spread.getValuef(), hueJ = joeHue.getValuef(), hueM = maryHue.getValuef();
        float turn = (float) (2 * Math.PI);

        for (FlowKit.Px p : kit.px) {
            if (p.spot || p.unused) {   // the entrance spots have their own channel
                colors[p.index] = LXColor.BLACK;
                continue;
            }
            boolean north = p.s > NORTH_FROM, west = north ? !p.string : p.side < 0;
            float level = north ? now[p.string ? 5 : 4] : now[(west ? 0 : 2) + (p.string ? 1 : 0)];

            float u = west ? p.s : 1 - p.s;   // distance downstream on this side
            float wander = 0.22f * (FlowKit.noise(p.s * 5, time * 0.25 + (west ? 0 : 40)) - 0.5f);
            float wave = 0.5f + 0.5f * (float) Math.sin(turn * (u * 2.6f - phase * 1.6 + wander));
            float glint = FlowKit.noise(u * 30 - phase * 34, (west ? 3 : 90) + time * 0.6);
            glint = FlowKit.smooth((glint - 0.38f) / 0.3f);
            // Even the trickle rides on a faint swell, so it reads as running water.
            float trickle = glint * (0.55f + 0.45f * wave);
            float water = FlowKit.lerp(trickle, wave * (0.85f + 0.15f * glint), rollV);

            float light = level * (1 - depthV * (1 - water));
            if (north && p.string) light *= scatter(p.index, twinkle);
            float hue = (west ? hueJ : hueM) + spreadV * (float) Math.sin(turn * (u * 1.3f - phase * 0.9));
            colors[p.index] = FlowKit.color(hue, satV * (1 - 0.22f * water), light);
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "TwoRivers  |  " + kit.caption();
    }
}
