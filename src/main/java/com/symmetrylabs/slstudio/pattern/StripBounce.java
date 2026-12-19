package com.symmetrylabs.slstudio.pattern;

import java.lang.Math;

import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.modulator.SinLFO;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.LXUtils;

//import com.symmetrylabs.slstudio.model.CubesModel;
import com.symmetrylabs.slstudio.model.Strip;
//import com.symmetrylabs.slstudio.util.Utils;

public class StripBounce extends SLPattern<StripsModel<Strip>> {
    private final int numOsc = 30;
    SinLFO[] fX = new SinLFO[numOsc];
    SinLFO[] fY = new SinLFO[numOsc];
    SinLFO[] fZ = new SinLFO[numOsc];
    SinLFO[] sat = new SinLFO[numOsc];
    float[] colorOffset = new float[numOsc];

    public final CompoundParameter size = new CompoundParameter("size", 30, 10, 100);
    public final CompoundParameter hueVariance = new CompoundParameter("hueVar");

    public StripBounce(LX lx) {
        super(lx);
        for (int i = 0; i < numOsc; i++) {
            fX[i] = new SinLFO(model.xMin, model.xMax, LXUtils.random(2000, 20000));
            fY[i] = new SinLFO(model.yMin, model.yMax, LXUtils.random(2000, 20000));
            fZ[i] = new SinLFO(model.zMin, model.zMax, LXUtils.random(2000, 20000));
            sat[i] = new SinLFO(60, 100, LXUtils.random(2000, 50000));
            addModulator(fX[i]).trigger();
            addModulator(fY[i]).trigger();
            addModulator(fZ[i]).trigger();
            colorOffset[i] = (float)LXUtils.random(0, 256);
        }

        addParameter(size);
        addParameter(hueVariance);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        super.onModelGeometryChanged(model);
        for (int i = 0; i < numOsc; i++) {
            fX[i].setRange(model.xMin, model.xMax);
            fY[i].setRange(model.yMin, model.yMax);
            fZ[i].setRange(model.zMin, model.zMax);
        }
    }

    public void run(double deltaMs) {
        if (model.points.length == 0) {
            return;
        }
        float[] bright = new float[model.points.length];

        for (Strip strip : model.getStrips()) {
            for (int i = 0; i < numOsc; i++) {
                float avgdist = (float)LXUtils.distance(strip.cx, strip.cy, fX[i].getValuef(), fY[i].getValuef());
                float hv = palette.getHuef() + colorOffset[i]*hueVariance.getValuef();
                float br = Math.max(0, 100 - avgdist*4);

                boolean on = avgdist < size.getValuef();
                for (LXPoint p : strip.points) {
                    if (p.index < 0 || p.index >= bright.length || p.index >= colors.length) {
                        continue;
                    }
                    if (on && br > bright[p.index]) {
                        colors[p.index] = lx.hsb(hv, sat[i].getValuef(), br);
                        bright[p.index] = br;
                    }
                }
            }
        }
    }
}
