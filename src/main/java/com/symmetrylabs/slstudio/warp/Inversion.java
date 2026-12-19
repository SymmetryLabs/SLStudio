package com.symmetrylabs.slstudio.warp;

import com.symmetrylabs.slstudio.pattern.base.ModelParameter;
import com.symmetrylabs.util.Marker;
import com.symmetrylabs.util.SphereMarker;

import java.util.ArrayList;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.transform.LXVector;
import processing.core.PVector;

public class Inversion extends SLWarp {
    private final ModelParameter radiusParam = ModelParameter.proportional("Radius", .5, 1,
        Math.max(1f, Inversion.getMaxRadius(model)));
    private final WarpCenter center = new WarpCenter(model);

    public Inversion(LX lx) {
        super(lx);

        addParameter(radiusParam);
        addParameter(center.x);
        addParameter(center.y);
        addParameter(center.z);
    }

    public static float getMaxRadius(LXModel model) {
        float maxSqRadius = 0;
        for (LXPoint p : model.points) {
            float dx = p.x - model.cx;
            float dy = p.y - model.cy;
            float dz = p.z - model.cz;
            float sqRadius = dx * dx + dy * dy + dz * dz;
            if (sqRadius > maxSqRadius) {
                maxSqRadius = sqRadius;
            }
        }
        return (float) Math.sqrt(maxSqRadius);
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
            float radius = radiusParam.getValuef();
            float sqRadius = radius * radius;

            for (int i = 0; i < inputVectors.length; i++) {
                LXVector iv = inputVectors[i];
                if (iv == null) {
                    outputVectors[i] = null;
                } else {
                    LXVector ov = new LXVector(iv);
                    float dx = iv.x - ox;
                    float dy = iv.y - oy;
                    float dz = iv.z - oz;
                    float r = (float) Math.sqrt(dx*dx + dy*dy + dz*dz) + 1e-6f;
                    float nr = sqRadius/r;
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
            radiusParam.getValuef(),
            0x40ff00ff
        ));
        return markers;
    }
}
