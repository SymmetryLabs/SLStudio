package com.symmetrylabs.slstudio.warp;

import com.symmetrylabs.slstudio.pattern.base.ModelParameter;
import com.symmetrylabs.util.CubeMarker;
import com.symmetrylabs.util.Marker;

import java.util.ArrayList;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.transform.LXVector;
import processing.core.PVector;

public class BoxMask extends SLWarp {
    private final ModelParameter xSizeParam = ModelParameter.relative("xSize", .5, 0, model.xRange);
    private final WarpCenter center = new WarpCenter(model);
    private final ModelParameter ySizeParam = ModelParameter.relative("ySize", .5, 0, model.yRange);
    private final ModelParameter zSizeParam = ModelParameter.relative("zSize", .5, 0, model.zRange);
    private BooleanParameter invertParam = new BooleanParameter("invert", false);

    public BoxMask(LX lx) {
        super(lx);
        addParameter(xSizeParam);
        addParameter(center.x);
        addParameter(ySizeParam);
        addParameter(center.y);
        addParameter(zSizeParam);
        addParameter(center.z);
        addParameter(invertParam);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        xSizeParam.remap(0, model.xRange);
        ySizeParam.remap(0, model.yRange);
        zSizeParam.remap(0, model.zRange);
        center.remap(model);
    }

    @Override
    public boolean run(double deltaMs, boolean inputVectorsChanged) {
        if (getAndClearParameterChangeDetectedFlag() || inputVectorsChanged) {
            float xSize = xSizeParam.getValuef();
            float cx = center.x.getValuef();
            float ySize = ySizeParam.getValuef();
            float cy = center.y.getValuef();
            float zSize = zSizeParam.getValuef();
            float cz = center.z.getValuef();
            boolean invert = invertParam.getValueb();

            for (int i = 0; i < inputVectors.length; i++)  {
                LXVector iv = inputVectors[i];
                if (iv == null) {
                    outputVectors[i] = null;
                    continue;
                }
                // Include faces of the box, particularly when an entire axis is flat.
                boolean inside = Math.abs(iv.x - cx) <= xSize + 1e-4f &&
                    Math.abs(iv.y - cy) <= ySize + 1e-4f && Math.abs(iv.z - cz) <= zSize + 1e-4f;
                if (inside ^ invert) {
                    outputVectors[i] = inputVectors[i];
                } else {
                    outputVectors[i] = null;
                }
            }
            return true;
        }
        return false;
    }

    @Override public List<Marker> getMarkers() {
        List<Marker> markers = new ArrayList<>();
        markers.add(new CubeMarker(
            new PVector(center.x.getValuef(), center.y.getValuef(), center.z.getValuef()),
            new PVector(xSizeParam.getValuef(), ySizeParam.getValuef(), zSizeParam.getValuef()),
            0x40ffffff
        ));
        return markers;
    }
}
