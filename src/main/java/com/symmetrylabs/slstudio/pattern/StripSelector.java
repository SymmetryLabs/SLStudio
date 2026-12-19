package com.symmetrylabs.slstudio.pattern;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.PolyBuffer;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.transform.LXVector;

public class StripSelector extends SLPattern<StripsModel> {
    private DiscreteParameter selectedstrip;

    public StripSelector(LX lx){
        super(lx);
        int N = model.getStrips().size();
        addParameter(selectedstrip = new DiscreteParameter("strip", Math.max(1, N)));
    }

    @Override
    protected void onModelChanged(LXModel model) {
        super.onModelChanged(model);
        int count = Math.max(1, this.model.getStrips().size());
        selectedstrip.setValue(Math.min(selectedstrip.getValuei(), count - 1));
        selectedstrip.setRange(count);
    }

    public void run(double deltaMs){
        setColors(LXColor.BLACK);
        if (model.getStrips().isEmpty()) return;
        for (LXPoint v : model.getStripByIndex(selectedstrip.getValuei()).getPoints()) {
            colors[v.index] = LXColor.BLUE;
        }
    }
}
