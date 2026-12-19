package com.symmetrylabs.slstudio.pattern;

import com.symmetrylabs.color.Ops16;
import com.symmetrylabs.color.Spaces;
import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.model.StripsTopology.Dir;
import com.symmetrylabs.slstudio.model.StripsTopology.Sign;
import com.symmetrylabs.slstudio.pattern.base.MidiPolyphonicExpressionPattern;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.PolyBuffer.Space;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.parameter.EnumParameter;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.transform.LXVector;

/**
 * MIDI notes trigger activators, activators trigger strip animations.
 * Activators, their hues, the animations, and the strip directions are selectable.
 */
public class Lattice extends MidiPolyphonicExpressionPattern<StripsModel<? extends Strip>> {
    public enum AnimationId {
        TRAIN
    };

    public enum ShapeId {
        SWEEP,
        TRICKLE
    }

    protected CompoundParameter hueParam = new CompoundParameter("Hue", 0, -1, 1);
    protected DiscreteParameter speedParam = new DiscreteParameter("Speed", 128, 0, 1000).setDescription("Overall speed in BPM (duration is one beat)");
    protected DiscreteParameter subspdParam = new DiscreteParameter("Subspd", 0, -3, 4).setDescription("Strip speed multiplier in powers of 2");

    protected EnumParameter<ShapeId> shapeParam = new EnumParameter<>("Shape", ShapeId.SWEEP);
    protected EnumParameter<AnimationId> animParam = new EnumParameter<>("Anim", AnimationId.TRAIN);

    protected BooleanParameter negXParam = new BooleanParameter("-X", false).setDescription("Hold for -X direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter posXParam = new BooleanParameter("+X", false).setDescription("Hold for +X direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter negYParam = new BooleanParameter("-Y", false).setDescription("Hold for -Y direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter posYParam = new BooleanParameter("+Y", false).setDescription("Hold for +Y direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter negZParam = new BooleanParameter("-Z", false).setDescription("Hold for -Z direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter allPosXParam = new BooleanParameter("All+X", false).setDescription("Hold to trigger all strips with animation running in +X direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter allNegXParam = new BooleanParameter("All-X", false).setDescription("Hold to trigger all strips with animation running in -X direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter allPosYParam = new BooleanParameter("All+Y", false).setDescription("Hold to trigger all strips with animation running in +Y direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter allNegYParam = new BooleanParameter("All-Y", false).setDescription("Hold to trigger all strips with animation running in -Y direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter allPosZParam = new BooleanParameter("All+Z", false).setDescription("Hold to trigger all strips with animation running in +Z direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter allNegZParam = new BooleanParameter("All-Z", false).setDescription("Hold to trigger all strips with animation running in -Z direction").setMode(BooleanParameter.Mode.MOMENTARY);
    protected BooleanParameter triggerParam = new BooleanParameter("Trigger", false).setDescription("Trigger a shape").setMode(BooleanParameter.Mode.MOMENTARY);

    private DiscreteParameter noteLoParam = new DiscreteParameter("NoteLo", 36, 0, 127).setDescription("Lowest MIDI note of keyboard range");
    private DiscreteParameter noteHiParam = new DiscreteParameter("NoteHi", 72, 0, 127).setDescription("Highest MIDI note of keyboard range");

    List<ScheduledActivation> activations = new ArrayList<>();
    List<AnimationRun> activeRuns = new ArrayList<>();
    double timeSec = 0;

    public Lattice(LX lx) {
        super(lx);

        addParameter(hueParam);
        addParameter(speedParam);
        addParameter(subspdParam);

        addParameter(shapeParam);
        addParameter(animParam);

        addParameter(negXParam);
        addParameter(posXParam);
        addParameter(negYParam);
        addParameter(posYParam);
        addParameter(negZParam);
        addParameter(allPosXParam);
        addParameter(allNegXParam);
        addParameter(allPosYParam);
        addParameter(allNegYParam);
        addParameter(allPosZParam);
        addParameter(allNegZParam);
        addParameter(triggerParam);

        addParameter(noteLoParam);
        addParameter(noteHiParam);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        super.onModelGeometryChanged(model);
        // Both pending and running animations refer to strips from the previous model.
        activations.clear();
        activeRuns.clear();
        if (triggerParam.isOn()) trigger(createShape(new LXVector(model.cx, model.cy, model.cz)));
        retriggerHeldNotes();
    }

    private static double fraction(float delta, float span) {
        return span < 1e-3f ? 0 : delta / span;
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        if (p instanceof BooleanParameter) {
            BooleanParameter param = (BooleanParameter) p;
            if (param == triggerParam) {
                if (param.getValueb()) {
                    trigger(createShape(new LXVector(model.cx, model.cy, model.cz)));
                }
            }
        }
    }

    @Override
    public void noteOn(int pitch, double velocity) {
        int lo = noteLoParam.getValuei();
        int hi = noteHiParam.getValuei();
        if (pitch >= lo && pitch < hi) {
            float x = model.xMin + model.xRange * (pitch - lo) / (hi - lo);
            float y = model.yMin + model.yRange * 0.8f;
            LXVector origin = new LXVector(x, y, model.cz);
            trigger(createShape(origin));
        }
    }

    @Override
    protected void run(double deltaMs, Space preferredSpace) {
        double deltaSec = deltaMs / 1000;
        timeSec += deltaSec;

        List<ScheduledActivation> remainingActivations = new ArrayList<>();
        for (ScheduledActivation act : activations) {
            if (act.startSec <= timeSec) {
                activeRuns.add(act.startAnimation());
            } else {
                remainingActivations.add(act);
            }
        }
        activations = remainingActivations;

        List<AnimationRun> continuingRuns = new ArrayList<>();
        long[] colors = (long[]) getArray(Space.RGB16);
        Arrays.fill(colors, 0);
        for (AnimationRun run : activeRuns) {
            run.advance(deltaSec);
            run.blendOnto(colors);
            if (!run.isExpired()) continuingRuns.add(run);
        }
        activeRuns = continuingRuns;

        markModified(Space.RGB16);
    }

    protected void trigger(Shape shape) {
        double hue = hueParam.getValue();
        Animation animation = createAnimation();
        Dir dir = Dir.Y;
        Sign sign = Sign.POS;

        if (negXParam.isOn()) { dir = Dir.X; sign = Sign.NEG; }
        if (posXParam.isOn()) { dir = Dir.X; sign = Sign.POS; }
        if (negYParam.isOn()) { dir = Dir.Y; sign = Sign.NEG; }
        if (posYParam.isOn()) { dir = Dir.Y; sign = Sign.POS; }
        if (negZParam.isOn()) { dir = Dir.Z; sign = Sign.NEG; }

        Dir allDir = null;
        Sign allSign = Sign.POS;
        if (allPosXParam.isOn()) { allDir = Dir.X; allSign = Sign.POS; }
        if (allNegXParam.isOn()) { allDir = Dir.X; allSign = Sign.NEG; }
        if (allPosYParam.isOn()) { allDir = Dir.Y; allSign = Sign.POS; }
        if (allNegYParam.isOn()) { allDir = Dir.Y; allSign = Sign.NEG; }
        if (allPosZParam.isOn()) { allDir = Dir.Z; allSign = Sign.POS; }
        if (allNegZParam.isOn()) { allDir = Dir.Z; allSign = Sign.NEG; }

        List<ScheduledActivation> newActivations = new ArrayList<>();
        for (Strip strip : model.getStrips()) {
            if (allDir != null || getStripAxis(strip) == dir) {
                double delay = shape.getDelay(strip);
                if (delay >= 0) {
                    Dir animDir = allDir != null ? allDir : dir;
                    Sign animSign = allDir != null ? allSign : sign;
                    newActivations.add(new ScheduledActivation(timeSec + delay, strip, animSign, animDir, animation, hue));
                }
            }
        }
        Collections.sort(newActivations);
        activations.addAll(newActivations);
    }

    public Shape createShape(LXVector origin) {
        double duration = (60.0 / speedParam.getValue());

        switch (shapeParam.getEnum()) {
            case SWEEP:
                return new SweepShape(origin, duration);
            case TRICKLE:
                return new TrickleShape(origin, duration);
        }
        return null;
    }

    public Animation createAnimation() {
        double duration = (60.0 / speedParam.getValue()) * 2 * Math.pow(0.5, subspdParam.getValuei());
        switch (animParam.getEnum()) {
            case TRAIN:
                return new TrainAnimation(duration);
        }
        return null;
    }

    protected class ScheduledActivation implements Comparable<ScheduledActivation> {
        public final double startSec;
        public final Strip strip;
        public final Sign sign;
        public final Dir animDir;
        public final Animation animation;
        public final double hue;

        public ScheduledActivation(double startSec, Strip strip, Sign sign, Dir animDir, Animation animation, double hue) {
            this.startSec = startSec;
            this.strip = strip;
            this.sign = sign;
            this.animDir = animDir;
            this.animation = animation;
            this.hue = hue;
        }

        @Override
        public int compareTo(ScheduledActivation other) {
            if (startSec < other.startSec) return -1;
            if (startSec > other.startSec) return 1;
            return 0;
        }

        public AnimationRun startAnimation() {
            return new AnimationRun(strip, sign, animDir, animation, hue);
        }
    }

    protected class AnimationRun {
        Strip strip;
        Sign sign;
        Dir dir;
        Animation animation;
        double hue;
        double elapsedSec;

        public AnimationRun(Strip strip, Sign sign, Dir animDir, Animation animation, double hue) {
            this.strip = strip;
            this.sign = sign;
            this.dir = animDir;
            this.animation = animation;
            this.hue = hue;
            elapsedSec = 0;
        }

        public void advance(double deltaSec) {
            elapsedSec += deltaSec;
        }

        public boolean isExpired() {
            return animation.isExpired(elapsedSec);
        }

        public void blendOnto(long[] colors) {
            for (LXPoint point : strip.points) {
                double pos;
                if (dir != getStripAxis(strip)) {
                    // Animation axis differs from strip's physical axis;
                    // use model-level coordinates for position.
                    pos = getModelPos(point, dir, sign);
                } else {
                    pos = getPos(point, strip, dir, sign);
                }
                long c = animation.getColor(elapsedSec, pos, hue);
                colors[point.index] = Ops16.add(colors[point.index], c);
            }
        }
    }

    /**
     * A Shape computes the activation sequence of the strips; it decides
     * when the animation starts on each strip, and in which direction.
     */
    interface Shape {
        double getDelay(Strip strip);  // start delay, in seconds; negative means "don't use"
    }

    class SweepShape implements Shape {
        LXVector origin;
        double duration;

        public SweepShape(LXVector origin, double duration) {
            this.origin = origin;
            this.duration = duration;
        }

        public double getDelay(Strip strip) {
            return duration * (
                  4 * fraction(Math.abs(strip.cx - origin.x), model.xRange) +
                    fraction(Math.abs(strip.cy - origin.y), model.yRange)
            ) / 5;
        }
    }

    class TrickleShape implements Shape {
        LXVector origin;
        double duration;

        public TrickleShape(LXVector origin, double duration) {
            this.origin = origin;
            this.duration = duration;
        }

        public double getDelay(Strip strip) {
            if (Math.abs(strip.cx - origin.x) > model.xRange / 48f) return -1;
            return duration * fraction(Math.abs(strip.cy - model.yMax), model.yRange);
        }
    }

    /**
     * An Animation is a strip animation; it decides what colours to paint
     * at each position (0 to 1) along the strip at a given time (in seconds).
     */
    interface Animation {
        long getColor(double t, double pos, double hue);
        boolean isExpired(double t);
    }

    class TrainAnimation implements Animation {
        double duration;

        public TrainAnimation(double duration) {
            this.duration = duration;
        }

        public long getColor(double t, double pos, double hue) {
            long c = Spaces.rgb8ToRgb16(LXColor.hsb(hue * 360, 100, 100));
            double tf = t / duration;
            if (tf < 0.5) {
                return pos < tf * 2 ? c : 0;
            } else {
                return pos > (tf - 0.5) * 2 ? c : 0;
            }
        }

        public boolean isExpired(double t) {
            return t > duration;
        }
    }

    public static Dir getStripAxis(Strip strip) {
        if (strip.xRange > strip.yRange && strip.xRange > strip.zRange) return Dir.X;
        if (strip.yRange > strip.zRange) return Dir.Y;
        return Dir.Z;
    }

    protected double getModelPos(LXPoint point, Dir dir, Sign sign) {
        double pos;
        if (dir == Dir.X) {
            pos = fraction(point.x - model.xMin, model.xRange);
        } else if (dir == Dir.Y) {
            pos = fraction(point.y - model.yMin, model.yRange);
        } else {
            pos = fraction(point.z - model.zMin, model.zRange);
        }
        return (sign == Sign.NEG) ? 1 - pos : pos;
    }

    public static double getPos(LXPoint point, Strip strip, Dir dir, Sign sign) {
        double pos;
        if (dir == Dir.X) {
            pos = fraction(point.x - strip.xMin, strip.xRange);
        } else if (dir == Dir.Y) {
            pos = fraction(point.y - strip.yMin, strip.yRange);
        } else {
            pos = fraction(point.z - strip.zMin, strip.zRange);
        }
        return (sign == sign.NEG) ? 1 - pos : pos;
    }
}
