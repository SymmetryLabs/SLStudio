package com.symmetrylabs.slstudio.effect;

import com.symmetrylabs.slstudio.pattern.base.ModelParameter;
import heronarts.lx.LX;
import heronarts.lx.LXEffect;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.transform.LXVector;

public class CircleWipe extends LXEffect {
    private final ModelParameter radius = ModelParameter.absolute("rad", 0, 0, Math.max(1f, model.rMax));
    private final BooleanParameter invert = new BooleanParameter("invert", false);
    private final ModelParameter cXParam = ModelParameter.relative("cx", .5, model.xMin, model.xMax);
    private final ModelParameter cYParam = ModelParameter.relative("cy", .5, model.yMin, model.yMax);

    public CircleWipe(LX lx) {
        super(lx);
        addParameter(radius);
        addParameter(invert);
        addParameter(cXParam);
        addParameter(cYParam);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        radius.remap(0, Math.max(1f, model.rMax));
        cXParam.remap(model.xMin, model.xMax);
        cYParam.remap(model.yMin, model.yMax);
    }

    @Override
    public void run(double deltaMs, double amount) {
        double thresholdRadius = Math.pow(radius.getValue(), 2);
        boolean outside = invert.getValueb();
        for (LXVector v : getVectors()) {
            double rad = Math.pow(v.x - cXParam.getValue(), 2) + Math.pow(v.y - cYParam.getValue(), 2);
            boolean inside = rad < thresholdRadius;
            if (!(inside ^ outside)) {
                colors[v.index] = LXColor.BLACK;
            }
        }
    }
}
