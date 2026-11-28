package com.symmetrylabs.shows.mikey;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;

/**
 * Meteors: bright streaks shoot along the alley with long glittering tails.
 *
 * Each meteor runs down one lane (west wall bars, the centre strings, or the
 * east wall bars), or now and then across the full width. The head is a hot,
 * pale flash; the tail behind it cools into colour and breaks into glitter as
 * it fades. Every so often a shower sends several meteors in quick
 * succession.
 *
 * The fast counterpart to the slow FLOW patterns: use it for peak moments or
 * mix it in at low Rate over a calm base.
 */
public class Meteors extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter rate = new CompoundParameter("Rate", 10, 0.5, 60)
        .setDescription("Meteors per minute");
    public final CompoundParameter speed = new CompoundParameter("Speed", 0.3, 0.05, 1.5)
        .setDescription("How fast meteors travel (alley lengths per second)");
    public final CompoundParameter tail = new CompoundParameter("Tail", 0.2, 0.02, 0.6)
        .setDescription("Tail length, as a fraction of the alley");
    public final CompoundParameter head = new CompoundParameter("Head", 0.03, 0.005, 0.08)
        .setDescription("Size of the bright head");
    public final CompoundParameter glitter = new CompoundParameter("Glitter", 0.5, 0, 1)
        .setDescription("How much the tail breaks into sparkle as it fades");
    public final CompoundParameter wide = new CompoundParameter("Wide", 0.2, 0, 1)
        .setDescription("Chance a meteor fills the full width instead of one lane");
    public final CompoundParameter shower = new CompoundParameter("Shower", 0.15, 0, 1)
        .setDescription("Chance a meteor comes as a shower of several");
    public final CompoundParameter north = new CompoundParameter("Dir", 0.5, 0, 1)
        .setDescription("0 = all head south, 1 = all head north, 0.5 = either way");
    public final CompoundParameter hue = new CompoundParameter("Hue", 210, 0, 360)
        .setDescription("Tail colour");
    public final CompoundParameter hueVar = new CompoundParameter("HueVar", 40, 0, 180)
        .setDescription("How much colour varies between meteors");
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.85, 0, 1);
    public final CompoundParameter floor = new CompoundParameter("Floor", 0.03, 0, 0.4)
        .setDescription("Background glow on bars and spots");
    public final CompoundParameter strings = new CompoundParameter("Strings", 0.8, 0, 1)
        .setDescription("Brightness of long string runs");

    private static final int STRING_MIN_POINTS = 20;
    private static final double LANE_SPLIT = 100;  // cm: |x| above this = wall bars

    private static class Meteor {
        double pos;      // 0..1 along the alley (y)
        double dir;      // +1 north, -1 south
        double speed;    // multiplier
        int lane;        // -1 west, 0 centre, 1 east, 2 full width
        double hue;
        double delay;    // seconds until it starts
        int seed;
    }

    private final List<Meteor> meteors = new ArrayList<>();
    private final Random rnd = new Random();
    private double t = 0;
    private double untilNext = 0;
    private int seedCounter = 0;

    public Meteors(LX lx) {
        super(lx);
        addParameter(rate);
        addParameter(speed);
        addParameter(tail);
        addParameter(head);
        addParameter(glitter);
        addParameter(wide);
        addParameter(shower);
        addParameter(north);
        addParameter(hue);
        addParameter(hueVar);
        addParameter(sat);
        addParameter(floor);
        addParameter(strings);
    }

    private static double hash(int i) {
        long h = i * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 31);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 29);
        return (h & 0xFFFFFF) / (double) 0xFFFFFF;
    }

    private void launch(double delay, int lane, double dir, double hueBase) {
        Meteor m = new Meteor();
        m.dir = dir;
        m.pos = dir > 0 ? -0.05 : 1.05;
        m.speed = 0.75 + 0.5 * rnd.nextDouble();
        m.lane = lane;
        m.hue = hueBase;
        m.delay = delay;
        m.seed = ++seedCounter * 7919;
        meteors.add(m);
    }

    private int randomLane() {
        if (rnd.nextDouble() < wide.getValue()) return 2;
        return rnd.nextInt(3) - 1;
    }

    @Override
    public void run(double deltaMs) {
        double dt = deltaMs / 1000.0;
        t += dt;

        untilNext -= dt;
        if (untilNext <= 0 && meteors.size() < 24) {
            double dir = rnd.nextDouble() < north.getValue() ? 1 : -1;
            double hb = hue.getValue() + (rnd.nextDouble() - 0.5) * hueVar.getValue();
            if (rnd.nextDouble() < shower.getValue()) {
                // A shower: several meteors in quick succession, same direction
                int n = 3 + rnd.nextInt(4);
                for (int k = 0; k < n; k++) {
                    launch(k * (0.15 + 0.3 * rnd.nextDouble()), randomLane(), dir,
                        hb + (rnd.nextDouble() - 0.5) * 20);
                }
            } else {
                launch(0, randomLane(), dir, hb);
            }
            double mean = 60.0 / rate.getValue();
            untilNext = mean * (0.4 + 1.2 * rnd.nextDouble());
        }

        final double sp = speed.getValue();
        final double tl = tail.getValue();
        for (int i = meteors.size() - 1; i >= 0; i--) {
            Meteor m = meteors.get(i);
            if (m.delay > 0) {
                m.delay -= dt;
                continue;
            }
            m.pos += m.dir * sp * m.speed * dt;
            // Gone once the whole tail has left the alley
            if ((m.dir > 0 && m.pos - tl > 1.05) || (m.dir < 0 && m.pos + tl < -0.05)) {
                meteors.remove(i);
            }
        }

        final double yMin = model.yMin;
        final double len = Math.max(1, model.yMax - model.yMin);
        final double hd = head.getValue();
        final double gl = glitter.getValue();
        final double s = sat.getValue() * 100;
        final double fl = floor.getValue();
        final double strLvl = strings.getValue();

        for (Strip strip : model.getStrips()) {
            boolean isString = strip.points.length >= STRING_MIN_POINTS;
            for (LXVector v : getVectors(strip.points)) {
                int lane = v.x < -LANE_SPLIT ? -1 : (v.x > LANE_SPLIT ? 1 : 0);
                double y = (v.y - yMin) / len;

                double best = 0;
                double bestHue = hue.getValue();
                double bestWhite = 0;
                for (Meteor m : meteors) {
                    if (m.delay > 0) continue;
                    if (m.lane != 2 && m.lane != lane) continue;
                    // Distance behind the head (positive = in the tail)
                    double behind = (m.pos - y) * m.dir;
                    double b, white;
                    if (behind < 0) {
                        double u = behind / hd;
                        b = Math.exp(-u * u * 2);       // sharp leading edge
                        white = b;
                    } else {
                        double u = behind / hd;
                        double hot = Math.exp(-u * u * 0.5);
                        double tailF = Math.exp(-behind / (tl * 0.45)) * (behind < tl ? 1 : 0);
                        // Glitter: deeper in the tail, pixels flicker on and off
                        double depth = Math.min(1, behind / tl);
                        if (gl > 0) {
                            double ph = hash(v.index + m.seed);
                            double flick = 0.5 + 0.5 * Math.sin(t * (9 + 14 * ph) + ph * 40);
                            double keep = 1 - gl * depth * (1 - Math.pow(flick, 2));
                            tailF *= keep;
                        }
                        b = Math.max(hot, tailF * 0.85);
                        white = hot;
                    }
                    if (b > best) {
                        best = b;
                        bestHue = m.hue;
                        bestWhite = white;
                    }
                }

                double bright = Math.min(1, best);
                if (isString) {
                    bright *= strLvl;
                } else {
                    bright = fl + (1 - fl) * bright;
                }
                double ss = s * (1 - 0.85 * bestWhite);
                colors[v.index] = LXColor.hsb(((bestHue % 360) + 360) % 360, ss, bright * 100);
            }
        }
    }
}
