package com.symmetrylabs.slstudio.warp;

import com.symmetrylabs.slstudio.pattern.base.ModelParameter;
import heronarts.lx.model.LXModel;

/** Keeps a warp's pivot at the same relative position as the model bounds change. */
final class WarpCenter {
    final ModelParameter x, y, z;

    WarpCenter(LXModel model) {
        x = ModelParameter.relative("cx", .5, model.xMin, model.xMax);
        y = ModelParameter.relative("cy", .5, model.yMin, model.yMax);
        z = ModelParameter.relative("cz", .5, model.zMin, model.zMax);
    }

    void remap(LXModel model) {
        x.remap(model.xMin, model.xMax);
        y.remap(model.yMin, model.yMax);
        z.remap(model.zMin, model.zMax);
    }
}
