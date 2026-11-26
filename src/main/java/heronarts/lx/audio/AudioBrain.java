package heronarts.lx.audio;

import heronarts.lx.LX;
import heronarts.lx.modulator.LXModulator;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.BoundedParameter;
import heronarts.lx.parameter.LXNormalizedParameter;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.parameter.NormalizedParameter;

/**
 * Audio Brain: one stable, shared audio analysis that anything can be mapped to.
 *
 * - Auto-gain per band: each band is scaled against its own recent loudness,
 *   so quiet and loud rooms look similar.
 * - Fast attack / slow release smoothing so motion breathes rather than flickers.
 * - Onset ("kick") detection from spectral flux with an adaptive threshold.
 * - A beat flywheel: an internal clock that locks to the detected tempo and
 *   keeps ticking through missed beats. "Pulse" and "Phase" follow this clock,
 *   not the raw hits, which is what keeps it calm.
 * - Dropout fallback: when the signal disappears, "Confidence" falls and every
 *   output glides to a slow idle motion driven by the flywheel. When audio
 *   returns it glides back. Nothing freezes or snaps.
 *
 * The main value of this modulator is Energy. Every output is also a
 * modulation source in its own right (click its meter in map mode).
 */
public class AudioBrain extends LXModulator implements LXNormalizedParameter {

    // ---- Controls ----

    public final BoundedParameter smooth = (BoundedParameter)
        new BoundedParameter("Smooth", 350, 30, 2000)
        .setDescription("How slowly levels fall back down (ms). Higher = calmer")
        .setExponent(2)
        .setUnits(LXParameter.Units.MILLISECONDS);

    public final BoundedParameter sensitivity =
        new BoundedParameter("Sens", 0.5)
        .setDescription("Onset sensitivity. Higher = more kicks detected");

    public final BoundedParameter decay = (BoundedParameter)
        new BoundedParameter("Decay", 350, 50, 1500)
        .setDescription("How long Pulse and Kick take to fade after a hit (ms)")
        .setUnits(LXParameter.Units.MILLISECONDS);

    public final BoundedParameter idle =
        new BoundedParameter("Idle", 0.45)
        .setDescription("Level of the gentle motion used when audio drops out");

    public final BooleanParameter syncTempo =
        new BooleanParameter("Sync", false)
        .setDescription("Push the detected BPM to the global LX tempo");

    // ---- Outputs (each is a modulation source) ----

    public final NormalizedParameter energy = out("Energy", "Overall smoothed loudness");
    public final NormalizedParameter bass = out("Bass", "Smoothed, auto-gained bass (30-150 Hz)");
    public final NormalizedParameter mid = out("Mid", "Smoothed, auto-gained mids (150-2k Hz)");
    public final NormalizedParameter treble = out("Treble", "Smoothed, auto-gained highs (2k-10k Hz)");
    public final NormalizedParameter pulse = out("Pulse", "Decaying hit on each flywheel beat (steady)");
    public final NormalizedParameter kick = out("Kick", "Decaying hit on each detected onset (raw)");
    public final NormalizedParameter phase = out("Phase", "Ramp 0-1 across each beat");
    public final NormalizedParameter confidence = out("Conf", "How much the audio is trusted right now");

    /** Trigger sources: true for one frame on each beat / onset. */
    public final BooleanParameter beat =
        new BooleanParameter("Beat")
        .setDescription("Fires on each flywheel beat (keeps going through dropouts)")
        .setMode(BooleanParameter.Mode.MOMENTARY);

    public final BooleanParameter onset =
        new BooleanParameter("Kick")
        .setDescription("Fires on each detected onset (only while audio is present)")
        .setMode(BooleanParameter.Mode.MOMENTARY);

    /** Detected tempo in BPM (read-only display). */
    public final BoundedParameter bpm = (BoundedParameter)
        new BoundedParameter("BPM", 120, 60, 200)
        .setDescription("Tempo the flywheel is locked to");

    private static NormalizedParameter out(String label, String desc) {
        return (NormalizedParameter) new NormalizedParameter(label).setDescription(desc);
    }

    public final GraphicMeter meter;

    // ---- State ----

    private static final float[][] BANDS = { {30, 150}, {150, 2000}, {2000, 10000} };
    private final float[] bandPeak = { -40, -40, -40 };
    private final float[] bandFloor = { -80, -80, -80 };
    private final float[] bandSmooth = new float[3];

    private float[] prevLog = null;
    private float fluxMean = 0, fluxVar = 0;
    private double sinceOnsetMs = 1000;
    private float kickEnv = 0, pulseEnv = 0;

    private double flyPhase = 0;           // 0..1
    private double periodMs = 500;         // 120 BPM
    private final double[] onsetTimes = new double[16];
    private int onsetCount = 0;
    private double clockMs = 0;

    private float conf = 0;
    private double silentMs = 10000;
    private float lastRawSum = -1;
    private double idleT = 0;

    public AudioBrain(LX lx) {
        this("Brain", lx);
    }

    public AudioBrain(String label, LX lx) {
        super(label);
        this.meter = lx.engine.audio.meter;
        addParameter("smooth", this.smooth);
        addParameter("sensitivity", this.sensitivity);
        addParameter("decay", this.decay);
        addParameter("idle", this.idle);
        addParameter("syncTempo", this.syncTempo);
        addParameter("energy", this.energy);
        addParameter("bass", this.bass);
        addParameter("mid", this.mid);
        addParameter("treble", this.treble);
        addParameter("pulse", this.pulse);
        addParameter("kick", this.kick);
        addParameter("phase", this.phase);
        addParameter("confidence", this.confidence);
        addParameter("bpm", this.bpm);
        addParameter("beat", this.beat);
        addParameter("onset", this.onset);
    }

    @Override
    protected double computeValue(double deltaMs) {
        if (deltaMs <= 0) {
            return this.energy.getValue();
        }
        this.clockMs += deltaMs;
        this.idleT += deltaMs / 1000.;
        FourierTransform fft = this.meter.fft;
        int size = fft.getSize();
        int bins = size / 2;

        // ---- Signal present? (dead input or frozen FFT both count as silence) ----
        float rawSum = 0;
        for (int i = 1; i < bins; ++i) {
            rawSum += fft.get(i);
        }
        float overallDb = db(rawSum / size);
        boolean frozen = (rawSum == this.lastRawSum);
        this.lastRawSum = rawSum;
        boolean present = !frozen && overallDb > -75;
        this.silentMs = present ? 0 : this.silentMs + deltaMs;

        // Confidence: rises over ~0.5s once sound returns, falls over ~1.5s after 1s of silence
        if (this.silentMs < 1000) {
            this.conf = Math.min(1, this.conf + (float) (deltaMs / 500.));
        } else {
            this.conf = Math.max(0, this.conf - (float) (deltaMs / 1500.));
        }

        // ---- Bands: auto-gain + smoothing ----
        float attack = (float) Math.exp(-deltaMs / 25.);
        float release = (float) Math.exp(-deltaMs / this.smooth.getValue());
        float dtSec = (float) (deltaMs / 1000.);
        float energySum = 0;
        for (int b = 0; b < 3; ++b) {
            float d = db(fft.getAverage(BANDS[b][0], BANDS[b][1]) / size);
            if (present) {
                // Peak drops 3 dB/s, floor rises 1.5 dB/s, so the window follows the music
                this.bandPeak[b] = Math.max(d, this.bandPeak[b] - 3f * dtSec);
                this.bandFloor[b] = Math.min(d, this.bandFloor[b] + 1.5f * dtSec);
            }
            float span = Math.max(12f, this.bandPeak[b] - this.bandFloor[b]);
            float norm = present ? clamp((d - this.bandFloor[b]) / span) : 0;
            norm = norm * norm * (3 - 2 * norm); // soft S-curve
            float g = (norm > this.bandSmooth[b]) ? attack : release;
            this.bandSmooth[b] = norm + g * (this.bandSmooth[b] - norm);
            energySum += this.bandSmooth[b] * (b == 0 ? 0.45f : (b == 1 ? 0.35f : 0.2f));
        }

        // ---- Onset detection: spectral flux with adaptive threshold ----
        if (this.prevLog == null || this.prevLog.length != bins) {
            this.prevLog = new float[bins];
        }
        float flux = 0;
        for (int i = 1; i < bins; ++i) {
            float l = (float) Math.log1p(1000 * fft.get(i) / size);
            float diff = l - this.prevLog[i];
            if (diff > 0) {
                // Weight low end more: kicks matter most for lighting
                flux += diff * (i < bins / 8 ? 2f : 1f);
            }
            this.prevLog[i] = l;
        }
        float a = (float) Math.min(1, deltaMs / 600.);
        float dev = flux - this.fluxMean;
        this.fluxMean += a * dev;
        this.fluxVar += a * (dev * dev - this.fluxVar);
        float k = 2.8f - 2f * this.sensitivity.getValuef();
        this.sinceOnsetMs += deltaMs;
        boolean onset = present
            && this.sinceOnsetMs > 180
            && flux > this.fluxMean + k * (float) Math.sqrt(this.fluxVar)
            && flux > 0.01f;
        if (onset) {
            this.sinceOnsetMs = 0;
            registerOnset();
        }

        // ---- Flywheel ----
        double prev = this.flyPhase;
        this.flyPhase += deltaMs / this.periodMs;
        if (onset && this.conf > 0.5) {
            // Phase-locked loop: gently pull the clock toward the hit
            double err = this.flyPhase - Math.round(this.flyPhase);
            if (Math.abs(err) < 0.3) {
                this.flyPhase -= err * 0.25;
            }
        }
        boolean beat = Math.floor(this.flyPhase) > Math.floor(prev);
        this.flyPhase -= Math.floor(this.flyPhase);

        float decayStep = (float) (deltaMs / this.decay.getValue());
        this.kickEnv = onset ? 1 : Math.max(0, this.kickEnv - decayStep);
        this.pulseEnv = beat ? 1 : Math.max(0, this.pulseEnv - decayStep);
        float pulseShaped = this.pulseEnv * this.pulseEnv;

        // ---- Idle motion for dropouts: slow, organic, on the flywheel ----
        float idleLvl = this.idle.getValuef();
        double t = this.idleT;
        float iBass = idleLvl * (0.6f + 0.4f * (float) Math.sin(t * 0.37));
        float iMid = idleLvl * (0.6f + 0.4f * (float) Math.sin(t * 0.23 + 2.1));
        float iTreb = idleLvl * (0.6f + 0.4f * (float) Math.sin(t * 0.51 + 4.2));
        float iPulse = idleLvl * 0.5f * pulseShaped;

        float c = this.conf;
        this.bass.setValue(mix(iBass, this.bandSmooth[0], c));
        this.mid.setValue(mix(iMid, this.bandSmooth[1], c));
        this.treble.setValue(mix(iTreb, this.bandSmooth[2], c));
        this.energy.setValue(mix((iBass + iMid + iTreb) / 3, clamp(energySum), c));
        this.pulse.setValue(mix(iPulse, pulseShaped, c));
        this.kick.setValue(this.kickEnv * c * c);
        this.phase.setValue(this.flyPhase);
        this.confidence.setValue(c);
        this.beat.setValue(beat);
        this.onset.setValue(onset);

        return this.energy.getValue();
    }

    private void registerOnset() {
        this.onsetTimes[this.onsetCount % this.onsetTimes.length] = this.clockMs;
        this.onsetCount++;
        int n = Math.min(this.onsetCount, this.onsetTimes.length);
        if (n < 6) {
            return;
        }
        // Median inter-onset interval, folded into 75-170 BPM
        double[] iois = new double[n - 1];
        int m = 0;
        for (int i = 1; i < n; ++i) {
            int cur = (this.onsetCount - i) % this.onsetTimes.length;
            int pre = (this.onsetCount - i - 1) % this.onsetTimes.length;
            double ioi = this.onsetTimes[cur] - this.onsetTimes[pre];
            if (ioi <= 0 || ioi > 2000) {
                continue;
            }
            while (ioi < 353) ioi *= 2;   // > 170 BPM
            while (ioi > 800) ioi /= 2;   // < 75 BPM
            iois[m++] = ioi;
        }
        if (m < 4) {
            return;
        }
        java.util.Arrays.sort(iois, 0, m);
        double median = iois[m / 2];
        // Only trust it if most intervals agree within 8%
        int agree = 0;
        for (int i = 0; i < m; ++i) {
            if (Math.abs(iois[i] - median) / median < 0.08) agree++;
        }
        if (agree * 2 >= m) {
            // Glide, never jump
            this.periodMs += (median - this.periodMs) * 0.2;
            double newBpm = 60000. / this.periodMs;
            this.bpm.setValue(newBpm);
            if (this.syncTempo.isOn()) {
                getLX().tempo.bpm.setValue(newBpm);
            }
        }
    }

    /**
     * Returns the project's first Audio Brain, adding one (and enabling audio
     * input) if there is none. Call from the engine thread.
     */
    public static AudioBrain find(LX lx) {
        for (LXModulator m : lx.engine.modulation.getModulators()) {
            if (m instanceof AudioBrain) {
                return (AudioBrain) m;
            }
        }
        if (!lx.engine.audio.enabled.isOn()) {
            lx.engine.audio.enabled.setValue(true);
        }
        AudioBrain b = new AudioBrain("Brain", lx);
        lx.engine.modulation.addModulator(b);
        b.start();
        return b;
    }

    private static float db(float x) {
        return (float) (20 * Math.log10(x + 1e-9));
    }

    private static float clamp(float x) {
        return x < 0 ? 0 : (x > 1 ? 1 : x);
    }

    private static float mix(float idle, float live, float c) {
        return idle + (live - idle) * c;
    }

    // ---- LXNormalizedParameter ----

    @Override
    public LXNormalizedParameter setNormalized(double value) {
        throw new UnsupportedOperationException("AudioBrain does not support setNormalized()");
    }

    @Override
    public double getNormalized() {
        return this.energy.getValue();
    }

    @Override
    public float getNormalizedf() {
        return (float) getNormalized();
    }

    @Override
    public double getExponent() {
        return 1;
    }
}
