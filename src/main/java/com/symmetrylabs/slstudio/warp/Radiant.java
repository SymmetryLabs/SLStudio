package com.symmetrylabs.slstudio.warp;

import com.symmetrylabs.slstudio.pattern.base.ModelParameter;
import com.symmetrylabs.util.Marker;
import com.symmetrylabs.util.SphereMarker;

import java.util.ArrayList;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;
import processing.core.PVector;

public class Radiant extends SLWarp {
    private final ModelParameter radiusParam = ModelParameter.proportional("Radius", .5, 1,
        Math.max(1f, Inversion.getMaxRadius(model)));
    private CompoundParameter widthParam;
    private final WarpCenter center = new WarpCenter(model);

    public Radiant(LX lx) {
        super(lx);

        addParameter(radiusParam);
        widthParam = new CompoundParameter("Width", 0.1, 0, 1);
        addParameter(widthParam);
        addParameter(center.x);
        addParameter(center.y);
        addParameter(center.z);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        center.remap(model);
        radiusParam.remap(1, Math.max(1f, Inversion.getMaxRadius(model)));
    }

    public boolean run(double deltaMs, boolean inputVectorsChanged) {
        if (getAndClearParameterChangeDetectedFlag() || inputVectorsChanged) {
            float ox = center.x.getValuef();
            float oy = center.y.getValuef();
            float oz = center.z.getValuef();
            float rMid = radiusParam.getValuef();
            float rMin = rMid * (1 - widthParam.getValuef());
            float rMax = rMid * (1 + widthParam.getValuef());

            for (int i = 0; i < inputVectors.length; i++) {
                LXVector iv = inputVectors[i];
                if (iv == null) {
                    outputVectors[i] = null;
                } else {
                    float dx = iv.x - ox;
                    float dy = iv.y - oy;
                    float dz = iv.z - oz;
                    float r = (float) Math.sqrt(dx*dx + dy*dy + dz*dz) + 1e-6f;
                    float nr = rMin + (1f - 1f/(r/rMid + 1f))*(rMax - rMin);
                    LXVector ov = new LXVector(iv);  // sets ov.point and ov.index
                    ov.set(ox + dx*nr/r, oy + dy*nr/r, oz + dz*nr/r);
                    outputVectors[i] = ov;
                }
            }
            return true;
        }
        return false;
    }

    @Override public List<Marker> getMarkers() {
        List<Marker> markers = new ArrayList<>();
        markers.add(new SphereMarker(
            new PVector(center.x.getValuef(), center.y.getValuef(), center.z.getValuef()),
            radiusParam.getValuef() * (1 - widthParam.getValuef()),
            0x40ffff00
        ));
        markers.add(new SphereMarker(
            new PVector(center.x.getValuef(), center.y.getValuef(), center.z.getValuef()),
            radiusParam.getValuef() * (1 + widthParam.getValuef()),
            0x40ffc000
        ));
        return markers;
    }
}
