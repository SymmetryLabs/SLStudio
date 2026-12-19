package com.symmetrylabs.slstudio.warp;

import com.symmetrylabs.slstudio.ApplicationState;
import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.model.StripsTopology;
import heronarts.lx.LX;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.BooleanParameter;

public class BundleDirMask<T extends Strip> extends SLWarp<StripsModel<T>> {
    BooleanParameter maskX = new BooleanParameter("x", false);
    BooleanParameter maskY = new BooleanParameter("y", false);
    BooleanParameter maskZ = new BooleanParameter("z", false);

    public BundleDirMask(LX lx) {
        super(lx);

        if (!(lx.model instanceof StripsModel)) throw new IllegalArgumentException("BundleDirMask only works with StripsModels");

        addParameter(maskX);
        addParameter(maskY);
        addParameter(maskZ);
    }

    @Override
    protected boolean run(double deltaMs, boolean inputVectorsChanged) {
        if (!getAndClearParameterChangeDetectedFlag() && !inputVectorsChanged) return false;
        StripsModel<?> stripModel = (StripsModel<?>) model;
        StripsTopology topology = stripModel.getTopology();
        // A strip may rotate out of the graph, so start with a fresh pass-through, including nulls.
        System.arraycopy(inputVectors, 0, outputVectors, 0, inputVectors.length);
        ApplicationState.setWarning("BundleDirMask", topology == null ? "topology isn't present" : null);
        if (topology == null) return true;
        boolean mx = maskX.getValueb();
        boolean my = maskY.getValueb();
        boolean mz = maskZ.getValueb();
        for (StripsTopology.Bundle b : topology.bundles) {
            if ((mx && b.dir == StripsTopology.Dir.X) || (my && b.dir == StripsTopology.Dir.Y) ||
                    (mz && b.dir == StripsTopology.Dir.Z)) {
                for (int sidx : b.strips) {
                    for (LXPoint p : stripModel.getStripByIndex(sidx).points) outputVectors[p.index] = null;
                }
            }
        }
        return true;
    }
}
