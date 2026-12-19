package com.symmetrylabs.slstudio.pattern;

import heronarts.lx.LX;
import heronarts.lx.LXPattern;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.color.LXColor;


public class PointIndex extends LXPattern {

    private CompoundParameter indexParam;

    public PointIndex(LX lx) {
        super(lx);

        addParameter(indexParam = new CompoundParameter("index", 0, 0, Math.max(0, model.size - 1)));
    }

    @Override
    protected void onModelChanged(LXModel model) {
        super.onModelChanged(model);
        indexParam.setRange(0, Math.max(0, model.size - 1), indexParam.getBaseValue());
    }

    public void run(double deltaMs) {
        if (model.size == 0) return;
        setColors(LXColor.BLACK);
        setColor((int)indexParam.getValue(), palette.getColor());
    }
}
