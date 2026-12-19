package com.symmetrylabs.slstudio.pattern;

import com.symmetrylabs.color.Ops8;
import heronarts.lx.LX;
import heronarts.lx.LXPattern;
import heronarts.lx.LXUtils;
import heronarts.lx.PolyBuffer;
import heronarts.lx.color.LXColor;
import heronarts.lx.modulator.SawLFO;
import heronarts.lx.modulator.SinLFO;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.transform.LXProjection;

import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.StreamSupport;

import static heronarts.lx.PolyBuffer.Space.SRGB8;

public class Balance extends LXPattern {

    class Sphere {
        float x, y, z;
    }

    // Projection stuff
    private LXProjection projection;

    private final SinLFO sphere1Z = new SinLFO(0, 0, 15323);
    private final SinLFO sphere2Z = new SinLFO(0, 0, 8323);
    private final SinLFO rotationX = new SinLFO(-Math.PI / 32, Math.PI / 32, 9000);
    private final SinLFO rotationY = new SinLFO(-Math.PI / 16, Math.PI / 16, 7000);
    private final SinLFO rotationZ = new SinLFO(-Math.PI / 16, Math.PI / 16, 11000);
    private final SawLFO phaseLFO = new SawLFO(0, 2 * Math.PI, 5000 - 4500 * 0.5f);
    private final SinLFO heightMod = new SinLFO(0.8, 1.9, 17298);

    private final CompoundParameter crazyParam = new CompoundParameter("Crazy", 0.2f);
    private final CompoundParameter hueScale = new CompoundParameter("Hue", 0.4);
    private final CompoundParameter phaseParam = new CompoundParameter("Speed", 0.5f);
    private final Sphere[] spheres;
    private final float centerX, centerY, centerZ, modelHeight, modelWidth, modelDepth;

    public Balance(LX lx) {
        super(lx);
        onVectorsChanged();

        addParameter(hueScale);
        addParameter(phaseParam);
        addParameter(crazyParam);

        spheres = new Sphere[2];
        centerX = (model.xMax + model.xMin) / 2;
        centerY = (model.yMax + model.yMin) / 2;
        centerZ = (model.zMax + model.zMin) / 2;
        modelHeight = model.yMax - model.yMin;
        modelWidth = model.xMax - model.xMin;
        modelDepth = model.zMax - model.zMin;

        spheres[0] = new Sphere();
        spheres[0].x = 1 * modelWidth / 2 + model.xMin;
        spheres[0].y = centerY + 20;
        spheres[0].z = centerZ;

        spheres[1] = new Sphere();
        spheres[1].x = model.xMin;
        spheres[1].y = centerY - 20;
        spheres[1].z = centerZ;

        addModulator(rotationX).trigger();
        addModulator(rotationY).trigger();
        addModulator(rotationZ).trigger();
        addModulator(sphere1Z).trigger();
        addModulator(sphere2Z).trigger();
        addModulator(phaseLFO).trigger();
        addModulator(heightMod).trigger();
    }

    @Override
    public void onParameterChanged(LXParameter parameter) {
        if (parameter == phaseParam) {
            phaseLFO.setPeriod(5000 - 4500 * parameter.getValuef());
        }
    }

    @Override
    public void onVectorsChanged() {
        super.onVectorsChanged();
        projection = new LXProjection(model, getVectorArray());
    }

    int beat = 0;
    float prevRamp = 0;

    @Override
    public void run(double deltaMs, PolyBuffer.Space reqSpace) {
        int[] colors = (int[]) getArray(SRGB8);

        // Sync to the beat
        float ramp = (float) lx.tempo.ramp();
        if (ramp < prevRamp) {
            beat = (beat + 1) % 4;
        }
        prevRamp = ramp;
        float phase = phaseLFO.getValuef();

        float crazy_factor = crazyParam.getValuef() / 0.2f;
        projection.reset().center()
            .rotate(rotationZ.getValuef() * crazy_factor, 0, 1, 0)
            .rotate(rotationX.getValuef() * crazy_factor, 0, 0, 1)
            .rotate(rotationY.getValuef() * crazy_factor, 0, 1, 0)
            .translate(model.cx, model.cy, model.cz);

        StreamSupport.stream(
            Spliterators.spliteratorUnknownSize(projection.iterator(), Spliterator.CONCURRENT),
            true
        ).forEach(p -> {
            if (p == null) return;
            float x_percentage = model.xRange < 1e-3f ? .5f : (p.x - model.xMin) / model.xRange;
            float y_in_range = model.yRange < 1e-3f ? 0 : heightMod.getValuef() * (2 * p.y - model.yMax - model.yMin) / model.yRange;
            float sin_x = (float) Math.sin(Math.PI / 2 + phase + 2 * Math.PI * x_percentage);

            // Color fade near the top of the sin wave
            float v1 = Math.max(0, 100 * (1 - 4 * (float) Math.abs(sin_x - y_in_range)));

            float hue_color =
                palette.getHuef() + hueScale.getValuef() * ((float) Math.abs(p.x - model.cx) + (float) Math.abs(p.y - model.cy) * .2f + (float) Math
                    .abs(p.z - model.cz) * .5f);

            int color = LXColor.hsb(hue_color, 100, v1);

            // // Now draw the spheres
            // for (Sphere s : spheres) {
            //     float phase_x = (float) ((s.x - phase / (2 * Math.PI) * modelWidth) % modelWidth);
            //     float x_dist = LXUtils.wrapdistf(p.x, phase_x, modelWidth);

            //     float sphere_z = (s == spheres[0]) ? (s.z + sphere1Z.getValuef()) : (s.z - sphere2Z.getValuef());


            //     float d = (float) Math.sqrt((float) Math.pow(x_dist, 2) + (float) Math.pow(
            //         p.y - s.y,
            //         2
            //     ) + (float) Math.pow(p.z - sphere_z, 2));

            //     float distance_from_beat = (beat % 2 == 1) ? 1 - ramp : ramp;

            //     float r = 40 - (float) Math.pow(distance_from_beat, 0.75) * 20;

            //     float distance_value = Math.max(0, 1 - Math.max(0, d - r) / 10);
            //     float beat_value = 1;

            //     float value = Math.min(beat_value, distance_value);

            //     float sphere_color = palette.getHuef() - (1 - hueScale.getValuef()) * d / r * 45;

            //     color = Ops8.add(color, LXColor.hsb(sphere_color + 270, 60, Math.min(1, value) * 100));
            // }
            colors[p.index] = color;
        });
        markModified(SRGB8);
    }
}
