package com.symmetrylabs.slstudio.effect;

import heronarts.lx.LX;
import heronarts.lx.audio.AudioBrain;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.EnumParameter;

/**
 * Audio Breathe: makes whatever is underneath gently follow the music.
 *
 * Reads the Audio Brain (adds one automatically if the project has none), so it
 * inherits the smoothing, auto-gain and dropout fallback: when audio drops out
 * it settles into the Brain's slow idle motion instead of freezing or going dark.
 *
 * - Depth:  how far brightness dips when the music is quiet
 * - Colour: hue drift that follows the level
 * - Sat:    colour washes out when quiet, saturates when loud
 * - Spread: the level ripples outward from the centre instead of the whole
 *           model moving at once
 * - Rest:   breathing kept when there is no audio. At 0 (default) the effect
 *           fades out with the Brain's confidence, so with no audio the pattern
 *           looks exactly as it would without the effect.
 *
 * Moderately loud music and above counts as full brightness; only quiet
 * passages dip, so Depth means "how much quiet parts dim".
 */
public class AudioBreathe extends SLEffect {

    public enum Source { ENERGY, BASS, MID, TREBLE, PULSE }

    public final EnumParameter<Source> source =
        new EnumParameter<Source>("Source", Source.BASS)
        .setDescription("Which Audio Brain output drives the effect");

    public final CompoundParameter depth = (CompoundParameter)
        new CompoundParameter("Depth", 0.5, 0, 0.9)
        .setDescription("How much brightness dips when the music is quiet");

    public final CompoundParameter colour = (CompoundParameter)
        new CompoundParameter("Colour", 0, 0, 1)
        .setDescription("Hue drift that follows the level (up to 90 degrees)");

    public final CompoundParameter sat = (CompoundParameter)
        new CompoundParameter("Sat", 0, 0, 1)
        .setDescription("Wash colour out when quiet, full colour when loud");

    public final CompoundParameter spread = (CompoundParameter)
        new CompoundParameter("Spread", 0, 0, 1)
        .setDescription("Ripple the level outward from the centre (0 = all at once)");

    public final CompoundParameter rest = (CompoundParameter)
        new CompoundParameter("Rest", 0, 0, 1)
        .setDescription("How much breathing continues when there is no audio (0 = pattern untouched)");

    // Levels at or above this count as full brightness, so normal music doesn't dim
    private static final float FULL_AT = 0.6f;

    private static final int HISTORY = 90; // ~1.5 s at 60 fps
    private final float[] history = new float[HISTORY];
    private int head = 0;

    private AudioBrain brain = null;
    private float[] dist = null;

    public AudioBreathe(LX lx) {
        super(lx);
        addParameter("source", this.source);
        addParameter("depth", this.depth);
        addParameter("colour", this.colour);
        addParameter("sat", this.sat);
        addParameter("spread", this.spread);
        addParameter("rest", this.rest);
    }

    private AudioBrain findBrain() {
        if (this.brain == null || !this.lx.engine.modulation.getModulators().contains(this.brain)) {
            this.brain = AudioBrain.find(this.lx);
        }
        return this.brain;
    }

    private float level(AudioBrain b) {
        switch (this.source.getEnum()) {
        case ENERGY: return b.energy.getValuef();
        case MID: return b.mid.getValuef();
        case TREBLE: return b.treble.getValuef();
        case PULSE: return b.pulse.getValuef();
        case BASS:
        default: return b.bass.getValuef();
        }
    }

    private void computeDistances() {
        LXPoint[] pts = this.lx.model.points;
        this.dist = new float[pts.length];
        float cx = this.lx.model.cx, cy = this.lx.model.cy, cz = this.lx.model.cz;
        float max = 1e-6f;
        for (int i = 0; i < pts.length; ++i) {
            float dx = pts[i].x - cx, dy = pts[i].y - cy, dz = pts[i].z - cz;
            this.dist[i] = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            max = Math.max(max, this.dist[i]);
        }
        for (int i = 0; i < pts.length; ++i) {
            this.dist[i] /= max;
        }
    }

    @Override
    public void run(double deltaMs, double enabledAmount) {
        AudioBrain b = findBrain();
        float lvl = level(b);
        this.head = (this.head + 1) % HISTORY;
        this.history[this.head] = lvl;

        // Fade out with the Brain's confidence: no audio = pattern untouched (unless Rest)
        float restV = this.rest.getValuef();
        float presence = restV + (1 - restV) * b.confidence.getValuef();
        float amt = (float) enabledAmount * presence;
        if (amt <= 0.001f) {
            return;
        }
        float dep = this.depth.getValuef() * amt;
        float col = this.colour.getValuef() * amt;
        float sa = this.sat.getValuef() * amt;
        float spr = this.spread.getValuef();
        boolean hsb = col > 0 || sa > 0;

        if (spr > 0 && (this.dist == null || this.dist.length != this.colors.length)) {
            computeDistances();
        }

        for (int i = 0; i < this.colors.length; ++i) {
            float l = lvl;
            if (spr > 0) {
                int back = (int) (this.dist[i] * spr * (HISTORY - 1));
                l = this.history[(this.head - back + HISTORY) % HISTORY];
            }
            l = Math.min(1, l / FULL_AT);
            int c = this.colors[i];
            float bright = 1 - dep * (1 - l);
            if (!hsb) {
                int a = c & 0xff000000;
                int r = (int) (((c >> 16) & 0xff) * bright);
                int g = (int) (((c >> 8) & 0xff) * bright);
                int bl = (int) ((c & 0xff) * bright);
                this.colors[i] = a | (r << 16) | (g << 8) | bl;
            } else {
                float h = LXColor.h(c);
                float s = LXColor.s(c);
                float v = LXColor.b(c);
                h = (h + col * 90 * l) % 360;
                s = s * (1 - sa * (1 - l));
                this.colors[i] = LXColor.hsba(h, s, v * bright, ((c >>> 24) & 0xff) / 255f);
            }
        }
    }
}
