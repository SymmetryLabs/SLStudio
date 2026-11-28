package com.symmetrylabs.slstudio.dynamicmapping;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.DiscreteParameter;

import java.util.List;

/**
 * Dynamic-strip illuminator: always reads the live model strip list so it tracks
 * hot-swapped models without rebuilding.
 */
public class DynamicStripIlluminator extends SLPattern<StripsModel> {

    /** 0-based strip index to illuminate, or -1 for all black. */
    public final DiscreteParameter stripIndex =
        new DiscreteParameter("strip", -1, -1, 100000);

    public DynamicStripIlluminator(LX lx) {
        super(lx);
        addParameter(stripIndex);
    }

    @Override
    public void run(double deltaMs) {
        setColors(LXColor.BLACK);
        int[] colors = getColors();
        int idx = stripIndex.getValuei();
        if (idx < 0) return;
        if (!(model instanceof StripsModel)) return;
        List<Strip> strips = ((StripsModel) model).getStrips();
        if (idx < strips.size()) {
            for (LXPoint p : strips.get(idx).getPoints()) {
                if (p.index >= 0 && p.index < colors.length) {
                    colors[p.index] = LXColor.WHITE;
                }
            }
        }
    }
}
