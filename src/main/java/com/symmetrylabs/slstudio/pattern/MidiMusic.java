package com.symmetrylabs.slstudio.pattern;

import java.util.Arrays;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import java.lang.Math;

import java.util.Stack;

import com.symmetrylabs.slstudio.model.SLModel;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.parameter.EnumParameter;
import heronarts.lx.parameter.LXParameterListener;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.modulator.Accelerator;
import heronarts.lx.modulator.LinearEnvelope;
import heronarts.lx.LXLayer;
import heronarts.lx.LXUtils;
import heronarts.lx.color.LXColor;
import heronarts.lx.midi.MidiNote;
import heronarts.lx.midi.MidiNoteOn;

import com.symmetrylabs.slstudio.model.Strip;
import heronarts.lx.transform.LXVector;

public class MidiMusic extends SLPattern<SLModel> {

    public enum Axis { X, Y, Z }

    private final Stack<LXLayer> newLayers = new Stack<LXLayer>();

    private final Map<Integer, LightUp> lightMap = new HashMap<Integer, LightUp>();
    private final List<LightUp> lights = new ArrayList<LightUp>();
    private final CompoundParameter sizeX = new CompoundParameter("SizeX", 0.85)
        .setDescription("Note size along the model X axis");
    private final CompoundParameter sizeY = new CompoundParameter("SizeY", 0.81)
        .setDescription("Note size along the model Y axis");
    private final CompoundParameter sizeZ = new CompoundParameter("SizeZ", 0.81)
        .setDescription("Note size along the model Z axis");

    private final List<Sweep> sweeps = new ArrayList<Sweep>();

    private final LinearEnvelope sparkle = new LinearEnvelope(0, 1, 500);
    private boolean sparkleDirection = true;
    private float sparkleBright = 100;

    private final CompoundParameter wave = new CompoundParameter("Wave", 0);
    private final BooleanParameter triggerSweep = new BooleanParameter("Sweep", false);
    private final CompoundParameter top = new CompoundParameter("Top", 0.5);

    private final EnumParameter<Axis> pitchAxis =
        new EnumParameter<Axis>("PitchAxis", Axis.Y)
            .setDescription("Model axis that note pitch is mapped to (low=min, high=max)");

    private final EnumParameter<Axis> velAxis =
        new EnumParameter<Axis>("VelAxis", Axis.X)
            .setDescription("Model axis that note velocity is mapped to (soft=min, loud=max)");

    private final DiscreteParameter noteMin =
        new DiscreteParameter("NoteMin", 39, 29, 102)
            .setDescription("Lowest MIDI note that triggers a light (F1=29)");

    private final DiscreteParameter noteMax =
        new DiscreteParameter("NoteMax", 101, 29, 102)
            .setDescription("Top of the repeating pitch window (C3=48, F7=101 max); pattern tiles every (NoteMax-NoteMin) semitones");

    private final DiscreteParameter pitchShift =
        new DiscreteParameter("PitchShift", 0, -10, 11)
            .setDescription("Shift the starting octave by N octaves (each step = 12 semitones)");

    private final BooleanParameter pitchFlip =
        new BooleanParameter("PitchFlip", false)
            .setDescription("Flip pitch axis direction (high note = axis min instead of max)");

    private final BooleanParameter velFlip =
        new BooleanParameter("VelFlip", false)
            .setDescription("Flip velocity axis direction (loud = axis min instead of max)");

    public MidiMusic(LX lx) {
        super(lx);
        addModulator(sparkle).setValue(1);
        addParameter(sizeX);
        addParameter(sizeY);
        addParameter(sizeZ);
        addParameter(top);
        addParameter(wave);
        addParameter(triggerSweep);
        addParameter("pitchAxis", pitchAxis);
        addParameter("velAxis", velAxis);
        addParameter("noteMin", noteMin);
        addParameter("noteMax", noteMax);
        addParameter("pitchShift", pitchShift);
        addParameter("pitchFlip", pitchFlip);
        addParameter("velFlip", velFlip);

        triggerSweep.setMode(BooleanParameter.Mode.MOMENTARY);
        triggerSweep.addListener(new LXParameterListener() {
            public void onParameterChanged(LXParameter parameter) {
                if (((BooleanParameter)parameter).isOn()) {
                    float velocity = 135.f;
                    Sweep s = getSweep();
                    s.bright = 50 + velocity / 127.f * 50;
                    s.falloff = 20 - velocity / 127.f * 17;
                    s.position.trigger();
                }
            }
        });
    }

    void onReset() {
        for (LightUp light : lights) {
            light.noteOff(null);
        }
    }

    private class Sweep extends LXLayer {

        final LinearEnvelope position = new LinearEnvelope(0, 1, 1000);
        float bright = 100;
        float falloff = 10;

        Sweep() {
            super(MidiMusic.this.lx, MidiMusic.this);
            addModulator(position);
        }

        public void run(double deltaMs) {
            if (!position.isRunning()) {
                return;
            }
            float posf = position.getValuef();
            for (LXVector p : getVectors()) {
                blendColor(p.index, lx.hsb(
                    palette.getHuef() + 0.2f*Math.abs(p.x - model.cx) + 0.2f*Math.abs(p.y - model.cy),
                    100,
                    Math.max(0, bright - posf*100 - falloff*Math.abs(p.y - (model.yMin + posf * model.yRange)))
                ), LXColor.Blend.ADD);
            }
        }
    }

    private class LightUp extends LXLayer {

        private final LinearEnvelope brt = new LinearEnvelope(0, 0, 0);
        private final Accelerator yPos = new Accelerator(0, 0, 0);
        private float pitchFraction, velocityFraction;

        LightUp() {
            super(MidiMusic.this.lx, MidiMusic.this);
            addModulator(brt);
            addModulator(yPos);
        }

        boolean isAvailable() {
            return brt.getValuef() <= 0;
        }

        void noteOn(MidiNote note) {
            int span = noteMax.getValuei() - noteMin.getValuei();
            float pitchT;
            if (span > 0) {
                int offset = (note.getPitch() - noteMin.getValuei() - pitchShift.getValuei() * 12) % span;
                if (offset < 0) offset += span;
                pitchT = (float) offset / span;
            } else {
                pitchT = 0.5f;
            }
            if (pitchFlip.isOn()) pitchT = 1f - pitchT;
            float velT = note.getVelocity() / 127.f;
            if (velFlip.isOn()) velT = 1f - velT;

            pitchFraction = pitchT;
            velocityFraction = velT * top.getValuef();
            yPos.setValue(0).stop();
            brt.setRangeFromHereTo(LXUtils.lerpf(60, 100, velT), 20).start();
        }

        void noteOff(MidiNote note) {
            yPos.setVelocity(0).setAcceleration(-380).start();
            brt.setRangeFromHereTo(0, 1000).start();
        }

        public void run(double deltaMs) {
            float bVal = brt.getValuef();
            if (bVal <= 0) {
                return;
            }
            Axis pAxis = pitchAxis.getEnum();
            Axis vAxis = velAxis.getEnum();
            float xPos = axisMin(pAxis) + pitchFraction * axisRange(pAxis);
            float yVal = axisMin(vAxis) + velocityFraction * axisRange(vAxis) + yPos.getValuef();
            float fx = 6 - 7*sizeX.getValuef();
            float fy = 6 - 7*sizeY.getValuef();
            float fz = 6 - 7*sizeZ.getValuef();
            for (LXVector p : getVectors()) {
                float dx = fx * (p.x - axisTarget(Axis.X, pAxis, vAxis, xPos, yVal, p.x));
                float dy = fy * (p.y - axisTarget(Axis.Y, pAxis, vAxis, xPos, yVal, p.y));
                float dz = fz * (p.z - axisTarget(Axis.Z, pAxis, vAxis, xPos, yVal, p.z));
                float b = (float)Math.max(0, bVal - Math.sqrt(dx*dx + dy*dy + dz*dz));
                if (b > 0) {
                    blendColor(p.index, lx.hsb(
                        palette.getHuef() + 0.2f*Math.abs(p.x - model.cx) + 0.2f*Math.abs(p.y - model.cy),
                        100,
                        b
                    ), LXColor.Blend.ADD);
                }
            }
        }
    }

    private float axisMin(Axis axis) {
        switch (axis) {
            case Y: return model.yMin;
            case Z: return model.zMin;
            default: return model.xMin;
        }
    }

    private float axisRange(Axis axis) {
        switch (axis) {
            case Y: return model.yRange;
            case Z: return model.zRange;
            default: return model.xRange;
        }
    }

    private float axisCoord(LXVector p, Axis axis) {
        switch (axis) {
            case Y: return p.y;
            case Z: return p.z;
            default: return p.x;
        }
    }

    private float axisTarget(Axis axis, Axis pitch, Axis vel, float pitchPos, float velPos, float coord) {
        if (axis == pitch) return pitchPos;
        if (axis == vel) return velPos;
        return coord;
    }

    private LightUp getLight() {
        for (LightUp light : lights) {
            if (light.isAvailable()) {
                return light;
            }
        }
        LightUp newLight = new LightUp();
        lights.add(newLight);
        synchronized(newLayers) {
            newLayers.push(newLight);
        }
        return newLight;
    }

    private Sweep getSweep() {
        for (Sweep s : sweeps) {
            if (!s.position.isRunning()) {
                return s;
            }
        }
        Sweep newSweep = new Sweep();
        sweeps.add(newSweep);
        synchronized(newLayers) {
            newLayers.push(newSweep);
        }
        return newSweep;
    }

    public void noteOnReceived(MidiNoteOn note) {
        if (note.getVelocity() > 0) {
            LightUp light = getLight();
            lightMap.put(note.getPitch(), light);
            light.noteOn(note);
        }
        //return true;
    }

 // public synchronized boolean noteOff(MidiNote note) {

    public void noteOffReceived(MidiNote note) {
        //if (note.getChannel() == 0) {
            LightUp light = lightMap.get(note.getPitch());
            if (light != null) {
                light.noteOff(note);
            }
        //}
        //return true;
    }

    final float[] wval = new float[16];
    float wavoff = 0;

    public synchronized void run(double deltaMs) {
        wavoff += deltaMs * .001;
        for (int i = 0; i < wval.length; ++i) {
            wval[i] = model.cy + 0.1f * model.yRange * (float)Math.sin(wavoff + i / 1.9f);
        }

        if (model instanceof StripsModel) {
            StripsModel<Strip> stripsModel = (StripsModel<Strip>) model;
            for (Strip s : stripsModel.getStrips()) {
                int length = s.points.length;

                float sparklePos = (sparkleDirection ? sparkle.getValuef() : (1 - sparkle.getValuef()))*length/2f;
                float maxBright = sparkleBright*(1 - sparkle.getValuef());

                int i = 0;
                for (LXVector p : getVectors(s.points)) {
                    float x = model.xRange < 1e-3f ? .5f : (p.x - model.xMin) / model.xRange;
                    int wavi = (int) LXUtils.constrain(x * wval.length, 0, wval.length - 1);
                    float wavb = (float) Math.max(0, wave.getValuef()*100. - 8.*Math.abs(p.y - wval[wavi]));
                    colors[p.index] = lx.hsb(
                        palette.getHuef() + 0.2f*Math.abs(p.x - model.cx) + 0.2f*Math.abs(p.y - model.cy),
                        100,
                        (float) LXUtils.constrain(wavb + Math.max(0, maxBright - 40.*Math.abs(sparklePos - Math.abs(i - (length - 1)/2.f))), 0, 100)

                    );
                    ++i;
                }
            }
        } else {
            Arrays.fill(colors, 0);
        }

        if (!newLayers.isEmpty()) {
            synchronized(newLayers) {
                while (!newLayers.isEmpty()) {
                    addLayer(newLayers.pop());
                }
            }
        }
    }
}
