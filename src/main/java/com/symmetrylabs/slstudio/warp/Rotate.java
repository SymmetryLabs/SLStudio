package com.symmetrylabs.slstudio.warp;

import heronarts.lx.LX;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXProjection;
import heronarts.lx.transform.LXVector;
import heronarts.lx.warp.LXWarp;

public class Rotate extends LXWarp {
    private final WarpCenter center = new WarpCenter(model);
    private CompoundParameter angle = new CompoundParameter("angle", 0, -4 * Math.PI, 4 * Math.PI);

    public Rotate(LX lx) {
        super(lx);

        addParameter(center.x);
        addParameter(center.y);
        addParameter(center.z);
        addParameter(angle);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        center.remap(model);
    }

    public boolean run(double deltaMs, boolean inputVectorsChanged) {
        if (getAndClearParameterChangeDetectedFlag() || inputVectorsChanged) {
            LXProjection proj = new LXProjection(inputVectors);
            float ox = center.x.getValuef();
            float oy = center.y.getValuef();
            float oz = center.z.getValuef();
            proj.translate(-ox, -oy, -oz);
            proj.rotateZ(angle.getValuef());
            proj.translate(ox, oy, oz);

            LXVector[] res = proj.getArray();
            for (int i = 0; i < res.length; i++) {
                outputVectors[i] = res[i];
            }
            return true;
        }
        return false;
    }
}
