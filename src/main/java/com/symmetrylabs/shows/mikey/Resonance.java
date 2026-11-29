package com.symmetrylabs.shows.mikey;

import java.util.Random;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.transform.LXVector;

/**
 * Resonance: the alley is a giant plucked string.
 *
 * Every so often the alley is plucked at a random spot. Two waves run away
 * from the pluck in opposite directions, bounce off the ends of the alley
 * (flipping colour as they reflect, like a real string) and pass through each
 * other, adding up where they meet and cancelling where they don't. It is a
 * real wave simulation, so every interference pattern is genuine.
 *
 * Hum drives the alley at one of its natural notes, building a standing wave:
 * still dark nodes with pulsing bright bands between them. The note changes
 * every so often, and the pattern reorganises itself into the new mode.
 *
 * Crests (one side of the string) and troughs (the other) get different
 * colours.
 */
public class Resonance extends SLPattern<StripsModel<Strip>> {

    public final CompoundParameter rate = new CompoundParameter("Rate", 8, 0, 60)
        .setDescription("Plucks per minute");
    public final CompoundParameter speed = new CompoundParameter("Speed", 0.2, 0.03, 1)
        .setDescription("Wave speed (alley lengths per second)");
    public final CompoundParameter damping = new CompoundParameter("Damping", 0.5, 0.05, 3)
        .setDescription("How quickly the string settles (low = long ringing)");
    public final CompoundParameter pluckW = new CompoundParameter("Width", 0.04, 0.01, 0.2)
        .setDescription("Width of each pluck (fraction of the alley)");
    public final CompoundParameter hum = new CompoundParameter("Hum", 0, 0, 1)
        .setDescription("Strength of the standing wave");
    public final DiscreteParameter mode = new DiscreteParameter("Note", 0, 0, 9)
        .setDescription("Standing wave mode (0 = changes by itself every Change seconds)");
    public final CompoundParameter change = new CompoundParameter("Change", 40, 5, 300)
        .setDescription("Seconds between note changes when Note is 0");
    public final CompoundParameter gain = new CompoundParameter("Gain", 1.5, 0.3, 5)
        .setDescription("Brightness of the waves");
    public final CompoundParameter crestHue = new CompoundParameter("CrestHue", 190, 0, 360);
    public final CompoundParameter troughHue = new CompoundParameter("TrghHue", 25, 0, 360);
    public final CompoundParameter sat = new CompoundParameter("Sat", 0.85, 0, 1);
    public final CompoundParameter floor = new CompoundParameter("Floor", 0.04, 0, 0.4)
        .setDescription("Still-string glow on bars and spots");
    public final CompoundParameter strings = new CompoundParameter("Strings", 0.75, 0, 1)
        .setDescription("Brightness of long string runs");

    private static final int STRING_MIN_POINTS = 20;
    private static final int N = 160;
    /** Fixed simulation step: stable up to Speed 1 (0.66 cells per step). */
    private static final double STEP = 1.0 / 240;
    private static final int MAX_STEPS = 30;

    private double simTime = 0;
    private double simClock = 0;

    private double[] u = new double[N];
    private double[] uOld = new double[N];
    private double[] uNew = new double[N];
    private final Random rnd = new Random();
    private double t = 0;
    private double untilPluck = 1;
    private double untilChange = 0;
    private int autoMode = 3;

    public Resonance(LX lx) {
        super(lx);
        addParameter(rate);
        addParameter(speed);
        addParameter(damping);
        addParameter(pluckW);
        addParameter(hum);
        addParameter(mode);
        addParameter(change);
        addParameter(gain);
        addParameter(crestHue);
        addParameter(troughHue);
        addParameter(sat);
        addParameter(floor);
        addParameter(strings);
    }

    private void pluck() {
        double p = 0.05 + 0.9 * rnd.nextDouble();
        double w = pluckW.getValue();
        double sign = rnd.nextBoolean() ? 1 : -1;
        double amp = sign * (0.7 + 0.5 * rnd.nextDouble());
        for (int i = 1; i < N - 1; i++) {
            double x = i / (double) (N - 1);
            double g = amp * Math.exp(-Math.pow((x - p) / w, 2));
            // Displaced at rest: splits into two waves running opposite ways
            u[i] += g;
            uOld[i] += g;
        }
    }

    @Override
    public void run(double deltaMs) {
        double dt = Math.min(0.1, deltaMs / 1000.0);
        t += dt;

        if (rate.getValue() > 0) {
            untilPluck -= dt;
            if (untilPluck <= 0) {
                pluck();
                untilPluck = 60.0 / rate.getValue() * (0.4 + 1.2 * rnd.nextDouble());
            }
        }

        int note = mode.getValuei();
        if (note == 0) {
            untilChange -= dt;
            if (untilChange <= 0) {
                int next;
                do { next = 1 + rnd.nextInt(6); } while (next == autoMode);
                autoMode = next;
                untilChange = change.getValue();
            }
            note = autoMode;
        }

        final double c = speed.getValue() * (N - 1);     // cells per second
        final double damp = damping.getValue();
        // The simulation always advances in equal fixed steps, whatever the
        // frame rate. (Stepping by the jittery frame time makes the wave gain
        // energy every frame until it blows up and flashes.)
        final double h = STEP;
        final double c2 = (c * h) * (c * h);
        final double gam = damp * h / 2;
        // Resonant drive: steady amplitude ~ Hum
        final double omega = note * Math.PI * c / (N - 1);
        final double force = hum.getValue() * damp * omega;

        simTime += dt;
        int steps = 0;
        while (simClock + h <= simTime && steps < MAX_STEPS) {
            simClock += h;
            steps++;
            double drive = force * Math.sin(omega * simClock);
            for (int i = 1; i < N - 1; i++) {
                double lap = u[i + 1] - 2 * u[i] + u[i - 1];
                double f = drive == 0 ? 0 : drive * Math.sin(note * Math.PI * i / (N - 1));
                uNew[i] = (2 * u[i] - (1 - gam) * uOld[i] + c2 * lap + h * h * f) / (1 + gam);
            }
            // Fixed ends: waves reflect inverted
            uNew[0] = 0;
            uNew[N - 1] = 0;
            double[] tmp = uOld;
            uOld = u;
            u = uNew;
            uNew = tmp;
        }
        // Don't try to catch up after a long stall; just carry on from here
        if (simTime - simClock > h) simClock = simTime - h;

        // Safety net: if anything ever goes wrong numerically, start calm again
        double peak = 0;
        for (int i = 0; i < N; i++) peak = Math.max(peak, Math.abs(u[i]));
        if (!(peak < 20)) {
            java.util.Arrays.fill(u, 0);
            java.util.Arrays.fill(uOld, 0);
        }

        final double yMin = model.yMin;
        final double len = Math.max(1, model.yMax - model.yMin);
        final double gn = gain.getValue();
        final double hc = crestHue.getValue();
        final double ht = troughHue.getValue();
        final double s = sat.getValue() * 100;
        final double fl = floor.getValue();
        final double strLvl = strings.getValue();

        for (Strip strip : model.getStrips()) {
            boolean isString = strip.points.length >= STRING_MIN_POINTS;
            for (LXVector v : getVectors(strip.points)) {
                double y = Math.max(0, Math.min(1, (v.y - yMin) / len));
                double fi = y * (N - 1);
                int i0 = Math.min(N - 2, (int) fi);
                double fr = fi - i0;
                double val = u[i0] * (1 - fr) + u[i0 + 1] * fr;

                double mag = Math.tanh(gn * Math.abs(val));
                // The strongest peaks go a little paler, like a hot spot
                double ss = s * (1 - 0.3 * mag * mag);
                // Crest and trough light add together in RGB, so tiny ripples
                // around zero fade between the colours instead of flipping
                double wave = isString ? mag * strLvl : (1 - fl) * mag;
                int col = LXColor.hsb(((val >= 0 ? hc : ht) % 360 + 360) % 360, ss, Math.min(1, wave) * 100);
                if (!isString && fl > 0) {
                    col = LXColor.add(LXColor.hsb((hc % 360 + 360) % 360, s, fl * 100), col);
                }
                colors[v.index] = col;
            }
        }
    }
}
