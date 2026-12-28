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
 * Whitewater: broken, fast-moving foam over a deep river, strongest on the
 * strings. Intensity takes it from ripples to full rapids. Splash throws
 * foam outward from one spot.
 *
 * Every LED glides between levels, so it churns without flashing.
 */
public class Rapids extends SLPattern<StripsModel<Strip>> {

    private static final int MAX_SPLASHES = 5;
    private static final float ATTACK = 0.10f, RELEASE = 0.28f;   // seconds, per LED
    private static final float SPLASH_SECONDS = 2.2f;

    private final CompoundParameter intensity = new CompoundParameter("Intensity", 0.7, 0, 1)
        .setDescription("How wild the water is: 0 = ripples, 1 = full rapids");
    private final CompoundParameter speed = new CompoundParameter("Speed", 0.5, 0, 1)
        .setDescription("How fast the water runs");
    private final CompoundParameter dir = new CompoundParameter("Dir", 1, -1, 1)
        .setDescription("Flow direction: 1 = to the north, -1 = to the south");
    private final CompoundParameter hue = new CompoundParameter("Hue", 205, 0, 360)
        .setDescription("Colour of the deep water");
    private final CompoundParameter spread = new CompoundParameter("Spread", 25, 0, 120)
        .setDescription("How many degrees the colour wanders either side of Hue");
    private final CompoundParameter sat = new CompoundParameter("Sat", 0.9, 0, 1)
        .setDescription("Saturation of the deep water");
    private final CompoundParameter foam = new CompoundParameter("Foam", 0.6, 0, 1)
        .setDescription("How white the crests turn");
    private final BooleanParameter splash = new BooleanParameter("Splash", false)
        .setMode(BooleanParameter.Mode.MOMENTARY)
        .setDescription("Throws foam outward from Origin");
    private final CompoundParameter origin = new CompoundParameter("Origin", 0.5, 0, 1)
        .setDescription("Where a splash starts: 0 = south, 0.5 = centre, 1 = north");
    private final CompoundParameter bars = new CompoundParameter("Bars", 0.65, 0, 1)
        .setDescription("How strongly the bars and spots join in. They still keep the floor");
    private final CompoundParameter floor = new CompoundParameter("Floor", 0.2, 0, 1)
        .setDescription("Bars and spots never drop below this brightness");
    private final CompoundParameter strings = new CompoundParameter("Strings", 1, 0, 1)
        .setDescription("Level of the string lights");

    private static final class Splash {
        final float origin;
        float age = 0;
        Splash(float origin) { this.origin = origin; }
    }

    private final FlowKit.Shots<Splash> shots = new FlowKit.Shots<>();
    private final List<Splash> splashes = new ArrayList<>();
    private FlowKit kit;
    private float[] glide = new float[0];
    private double flow = 0;
    private double time = 0;
    private float velocity = 0;

    public Rapids(LX lx) {
        super(lx);
        addParameter(intensity);
        addParameter(speed);
        addParameter(dir);
        addParameter(hue);
        addParameter(spread);
        addParameter(sat);
        addParameter(foam);
        addParameter(splash);
        addParameter(origin);
        addParameter(bars);
        addParameter(floor);
        addParameter(strings);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        super.onParameterChanged(p);
        if (p == splash && splash.isOn()) shots.fire(new Splash(origin.getValuef()));
    }

    @Override
    public void run(double deltaMs) {
        if (kit == null || kit.model != model) {
            kit = new FlowKit(model);
            glide = new float[kit.px.length];
        }
        float dt = FlowKit.seconds(deltaMs);
        time += dt;
        velocity = FlowKit.glide(velocity, FlowKit.lerp(0.05f, 0.28f, speed.getValuef()) * dir.getValuef(), dt, 0.5f, 0.5f);
        flow += velocity * dt;

        shots.drainTo(splashes, MAX_SPLASHES);
        for (Iterator<Splash> it = splashes.iterator(); it.hasNext();) {
            Splash s = it.next();
            s.age += dt;
            if (s.age > SPLASH_SECONDS) it.remove();
        }

        float wild = intensity.getValuef();
        float hueV = hue.getValuef(), spreadV = spread.getValuef(), satV = sat.getValuef(), foamV = foam.getValuef();
        float barsV = bars.getValuef(), floorV = floor.getValuef(), stringsV = strings.getValuef();
        float gate = FlowKit.lerp(0.66f, 0.42f, wild);

        for (int i = 0; i < kit.px.length; i++) {
            FlowKit.Px p = kit.px[i];
            double at = p.s - flow;
            float big = FlowKit.noise(at * 7, time * 0.5 + p.side * 0.9);
            float small = FlowKit.noise(p.s * 26 - flow * 15, time * 0.9 + p.side * 2.5 + 70);
            float chop = FlowKit.lerp(big, small, 0.25f + 0.25f * wild);
            float crest = FlowKit.smooth((chop - gate) / 0.26f) * FlowKit.lerp(0.45f, 1, wild);
            float level = FlowKit.screen(crest, 0.3f * wild * big);

            for (Splash s : splashes) {
                float k = s.age / SPLASH_SECONDS;
                float d = Math.abs(p.s - s.origin) - 0.55f * (float) Math.sqrt(k);   // quick at first, then slows
                float v = FlowKit.bump(d, 0.12f + 0.12f * k) * FlowKit.smooth(s.age / 0.15f) * (1 - k) * (1 - k * 0.5f);
                level = FlowKit.screen(level, v);
            }

            glide[i] = FlowKit.glide(glide[i], level, dt, ATTACK, RELEASE);
            float g = glide[i];
            float drift = 2 * FlowKit.noise(at * 3 + 20, time * 0.1) - 1;
            float bright = FlowKit.light(p, p.string ? g : g * barsV, floorV, stringsV);
            colors[p.index] = FlowKit.color(hueV + spreadV * drift, satV * (1 - foamV * g * g), bright);
        }
    }

    @Override
    public String getCaption() {
        return kit == null ? null : "Rapids  |  " + kit.caption();
    }
}
