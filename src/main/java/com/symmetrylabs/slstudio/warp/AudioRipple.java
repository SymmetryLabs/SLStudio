package com.symmetrylabs.slstudio.warp;

import com.symmetrylabs.util.Marker;
import com.symmetrylabs.util.SphereMarker;

import java.util.ArrayList;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.audio.AudioBrain;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.EnumParameter;
import heronarts.lx.transform.LXVector;
import processing.core.PVector;

/**
 * Audio Ripple: on each beat a ring travels outward from the centre and pushes
 * the pattern's coordinates as it passes, so any pattern underneath gets a
 * rippling shockwave. Swell makes the whole space breathe in and out with the
 * bass.
 *
 * Reads the Audio Brain. With Trigger = Beat the rings follow the Brain's
 * steady beat clock. With no audio the ripples fade out (Rest = 0, default);
 * raise Rest to keep gentle ripples going through silence. Trigger = Kick
 * follows real drum hits only.
 */
public class AudioRipple extends SLWarp {

    public enum Trigger { BEAT, KICK }

    private final EnumParameter<Trigger> trigger =
        new EnumParameter<Trigger>("Trigger", Trigger.BEAT)
        .setDescription("Beat = steady clock (survives dropouts), Kick = real drum hits");

    private final CompoundParameter push = (CompoundParameter)
        new CompoundParameter("Push", 0.15, 0, 0.5)
        .setDescription("How far each ring displaces the pattern");

    private final CompoundParameter swell = (CompoundParameter)
        new CompoundParameter("Swell", 0, 0, 0.3)
        .setDescription("Whole-space breathing with the bass");

    private final CompoundParameter speed = (CompoundParameter)
        new CompoundParameter("Speed", 0.8, 0.1, 3)
        .setDescription("How fast rings travel outward (model radii per second)");

    private final CompoundParameter width = (CompoundParameter)
        new CompoundParameter("Width", 0.15, 0.02, 0.5)
        .setDescription("Thickness of each ring");

    private final CompoundParameter rest = (CompoundParameter)
        new CompoundParameter("Rest", 0, 0, 1)
        .setDescription("Ripple strength kept when there is no audio (0 = no ripples without audio)");

    private final CompoundParameter cxParam = new CompoundParameter("cx", model.cx, model.xMin, model.xMax);
    private final CompoundParameter cyParam = new CompoundParameter("cy", model.cy, model.yMin, model.yMax);
    private final CompoundParameter czParam = new CompoundParameter("cz", model.cz, model.zMin, model.zMax);

    private static final int MAX_RINGS = 8;
    private final float[] ringR = new float[MAX_RINGS];     // radius, in model radii
    private final float[] ringAmp = new float[MAX_RINGS];   // 0 = inactive
    private int nextRing = 0;

    private final float maxRadius;
    private AudioBrain brain = null;
    private float lastPhase = 0;
    private float lastKick = 0;

    public AudioRipple(LX lx) {
        super(lx);
        this.maxRadius = Math.max(1, Inversion.getMaxRadius(model));
        addParameter("trigger", this.trigger);
        addParameter("push", this.push);
        addParameter("swell", this.swell);
        addParameter("speed", this.speed);
        addParameter("width", this.width);
        addParameter("rest", this.rest);
        addParameter("cx", this.cxParam);
        addParameter("cy", this.cyParam);
        addParameter("cz", this.czParam);
    }

    private AudioBrain brain() {
        if (this.brain == null || !getLX().engine.modulation.getModulators().contains(this.brain)) {
            this.brain = AudioBrain.find(getLX());
        }
        return this.brain;
    }

    public boolean run(double deltaMs, boolean inputVectorsChanged) {
        AudioBrain b = brain();
        float dt = (float) (deltaMs / 1000.);

        // ---- Spawn rings ----
        float phase = b.phase.getValuef();
        float kick = b.kick.getValuef();
        boolean fire;
        if (this.trigger.getEnum() == Trigger.KICK) {
            fire = kick > 0.9f && this.lastKick < 0.9f;
        } else {
            fire = phase < this.lastPhase - 0.5f; // phase wrapped = new beat
        }
        this.lastPhase = phase;
        this.lastKick = kick;
        if (fire) {
            // Louder bass = stronger ring; during dropouts the Brain's idle bass keeps it gentle
            this.ringR[this.nextRing] = 0;
            float r = this.rest.getValuef();
            float presence = r + (1 - r) * b.confidence.getValuef();
            this.ringAmp[this.nextRing] = (0.35f + 0.65f * b.bass.getValuef()) * presence;
            this.nextRing = (this.nextRing + 1) % MAX_RINGS;
        }

        // ---- Advance rings ----
        float spd = this.speed.getValuef();
        boolean anyActive = false;
        for (int k = 0; k < MAX_RINGS; ++k) {
            if (this.ringAmp[k] > 0) {
                this.ringR[k] += spd * dt;
                // Fade as it travels so it dies out smoothly at the edge
                if (this.ringR[k] > 1.3f) {
                    this.ringAmp[k] = 0;
                } else {
                    anyActive = true;
                }
            }
        }

        float pushV = this.push.getValuef();
        float restV = this.rest.getValuef();
        float swellV = this.swell.getValuef() * b.bass.getValuef()
            * (restV + (1 - restV) * b.confidence.getValuef());
        float w = this.width.getValuef();
        float ox = this.cxParam.getValuef();
        float oy = this.cyParam.getValuef();
        float oz = this.czParam.getValuef();
        float R = this.maxRadius;

        for (int i = 0; i < this.inputVectors.length; i++) {
            LXVector iv = this.inputVectors[i];
            if (iv == null) {
                this.outputVectors[i] = null;
                continue;
            }
            float dx = iv.x - ox, dy = iv.y - oy, dz = iv.z - oz;
            float r = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + 1e-6f;
            float rn = r / R; // 0..1

            // Sum of ring bumps at this radius: smooth cosine bump per ring
            float disp = 0;
            if (anyActive && pushV > 0) {
                for (int k = 0; k < MAX_RINGS; ++k) {
                    float amp = this.ringAmp[k];
                    if (amp <= 0) continue;
                    float d = (rn - this.ringR[k]) / w;
                    if (d > -1 && d < 1) {
                        float fade = 1 - Math.min(1, this.ringR[k] / 1.3f);
                        disp += amp * fade * 0.5f * (1 + (float) Math.cos(Math.PI * d));
                    }
                }
            }
            // Push outward (pattern appears to bulge as the ring passes) + swell
            float scale = 1 - swellV - disp * pushV / Math.max(rn, 0.05f) * 0.5f;
            if (scale < 0.05f) scale = 0.05f;

            LXVector ov = this.outputVectors[i];
            if (ov == null || ov.point != iv.point) {
                ov = new LXVector(iv);
                this.outputVectors[i] = ov;
            }
            ov.set(ox + dx * scale, oy + dy * scale, oz + dz * scale);
        }
        return true;
    }

    @Override
    public List<Marker> getMarkers() {
        List<Marker> markers = new ArrayList<>();
        PVector c = new PVector(this.cxParam.getValuef(), this.cyParam.getValuef(), this.czParam.getValuef());
        for (int k = 0; k < MAX_RINGS; ++k) {
            if (this.ringAmp[k] > 0) {
                markers.add(new SphereMarker(c, Math.max(1, this.ringR[k] * this.maxRadius), 0x40ffc000));
            }
        }
        return markers;
    }
}
