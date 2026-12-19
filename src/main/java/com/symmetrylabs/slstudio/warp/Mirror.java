package com.symmetrylabs.slstudio.warp;

import com.symmetrylabs.util.CubeMarker;
import com.symmetrylabs.util.Marker;
import com.symmetrylabs.slstudio.model.SLModel;

import java.util.ArrayList;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.transform.LXVector;
import processing.core.PVector;

public class Mirror extends SLWarp<SLModel> {
    private BooleanParameter xParam = new BooleanParameter("x", false);
    private final WarpCenter center = new WarpCenter(model);
    private BooleanParameter yParam = new BooleanParameter("y", false);
    private BooleanParameter zParam = new BooleanParameter("z", false);
    private BooleanParameter flipParam = new BooleanParameter("flip", false);

    public Mirror(LX lx) {
        super(lx);
        addParameter(xParam);
        addParameter(center.x);
        addParameter(yParam);
        addParameter(center.y);
        addParameter(zParam);
        addParameter(center.z);
        addParameter(flipParam);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        center.remap(model);
    }

    @Override
    public boolean run(double deltaMs, boolean inputVectorsChanged) {
        if (getAndClearParameterChangeDetectedFlag() || inputVectorsChanged) {
            boolean x = xParam.getValueb();
            float cx = center.x.getValuef();
            boolean y = yParam.getValueb();
            float cy = center.y.getValuef();
            boolean z = zParam.getValueb();
            float cz = center.z.getValuef();
            float flip = flipParam.getValueb() ? -1 : 1;

            for (int i = 0; i < inputVectors.length; i++) {
                LXVector iv = inputVectors[i];
                if (iv == null) {
                    outputVectors[i] = null;
                } else {
                    LXVector ov = new LXVector(iv);  // sets ov.point and ov.index
                    if (x) ov.x = flip * Math.abs(iv.x - cx) + cx;
                    if (y) ov.y = flip * Math.abs(iv.y - cy) + cy;
                    if (z) ov.z = flip * Math.abs(iv.z - cz) + cz;
                    outputVectors[i] = ov;
                }
            }
            return true;
        }
        return false;
    }

    @Override public List<Marker> getMarkers() {
        List<Marker> markers = new ArrayList<>();
        if (xParam.getValueb()) {
            markers.add(new CubeMarker(
                new PVector(center.x.getValuef(), model.cy, model.cz),
                new PVector(0, model.yRange/2, model.zRange/2),
                0x4000ffff
            ));
        }
        if (yParam.getValueb()) {
            markers.add(new CubeMarker(
                new PVector(model.cx, center.y.getValuef(), model.cz),
                new PVector(model.xRange/2, 0, model.zRange/2),
                0x4000ffff
            ));
        }
        if (zParam.getValueb()) {
            markers.add(new CubeMarker(
                new PVector(model.cx, model.cy, center.z.getValuef()),
                new PVector(model.xRange/2, model.yRange/2, 0),
                0x4000ffff
            ));
        }
        return markers;
    }
}
