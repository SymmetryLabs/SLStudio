package com.symmetrylabs.slstudio.dynamicmapping;

import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.DiscreteParameter;

import java.util.List;

/**
 * Universe selector that reads live DynamicStripsModel.universeEntries so adding or
 * removing universes or LEDs updates it immediately.
 */
public class DynamicUniverseSelector extends SLPattern<StripsModel> {

    public final DiscreteParameter universe = new DiscreteParameter("universe", 1, 1, 2);
    public final DiscreteParameter pixel = new DiscreteParameter("pixel", 1, 1, 2);
    public final BooleanParameter wholeUniverse = new BooleanParameter("all-pixels", true);

    public DynamicUniverseSelector(LX lx) {
        super(lx);
        addParameter(universe);
        addParameter(pixel);
        addParameter(wholeUniverse);
        // initialize ranges immediately so .lxp-restored values don't get clamped before first run()
        updateRanges();
    }

    private DynamicStripsModel dynModel() {
        LXModel m = lx.model;
        return (m instanceof DynamicStripsModel) ? (DynamicStripsModel) m : null;
    }

    private void updateRanges() {
        DynamicStripsModel dm = dynModel();
        int universeCount = (dm != null) ? dm.universeEntries.size() : 0;
        // DiscreteParameter max is exclusive; only bang listeners when the range actually changes
        int universeMaxExcl = Math.max(2, universeCount + 1);
        if (universe.getMaxValue() + 1 != universeMaxExcl || universe.getMinValue() != 1) {
            universe.setRange(1, universeMaxExcl);
        }
        int maxPixels = 1;
        if (dm != null) {
            for (DynamicStripsModel.UniverseEntry e : dm.universeEntries) {
                if (e.points.size() > maxPixels) maxPixels = e.points.size();
            }
        }
        int pixelMaxExcl = Math.max(2, maxPixels + 1);
        if (pixel.getMaxValue() + 1 != pixelMaxExcl || pixel.getMinValue() != 1) {
            pixel.setRange(1, pixelMaxExcl);
        }
    }

    @Override
    protected void onModelChanged(LXModel model) {
        updateRanges();
    }

    @Override
    public void run(double deltaMs) {
        setColors(LXColor.BLACK);
        int[] colors = getColors();
        DynamicStripsModel dm = dynModel();
        if (dm == null) return;
        // keep parameter ranges live: adding/removing universes or LEDs updates immediately
        updateRanges();

        int u = universe.getValuei() - 1;
        if (u < 0 || u >= dm.universeEntries.size()) return;

        List<LXPoint> pts = dm.universeEntries.get(u).points;
        if (pts.isEmpty()) return;

        if (wholeUniverse.isOn()) {
            for (LXPoint p : pts) {
                if (p.index >= 0 && p.index < colors.length) {
                    colors[p.index] = LXColor.WHITE;
                }
            }
        } else {
            int px = pixel.getValuei() - 1;
            if (px >= 0 && px < pts.size()) {
                LXPoint p = pts.get(px);
                if (p.index >= 0 && p.index < colors.length) {
                    colors[p.index] = LXColor.WHITE;
                }
            }
        }
    }
}
