package com.symmetrylabs.slstudio.dynamicmapping;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import heronarts.lx.LX;
import heronarts.lx.LXEffect;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.BooleanParameter;

import java.util.List;
import java.util.function.Supplier;

/**
 * Group-strip filter effect driven by a live DynamicStripGroups supplier.
 * Works for both 12-group and 14-group shows.
 */
public class DynamicGroupStripFilter extends LXEffect {

    public final BooleanParameter[] groups;
    private final Supplier<DynamicStripGroups> groupsSupplier;

    /** No-arg-supplier constructor bound to the active dynamic show — lets LXClassLoader
     *  auto-discover this effect in the browser. */
    public DynamicGroupStripFilter(LX lx) {
        this(lx, () -> DynamicShowBase.activeController != null
            ? DynamicShowBase.activeController.stripGroups : null);
    }

    public DynamicGroupStripFilter(LX lx, Supplier<DynamicStripGroups> groupsSupplier) {
        super(lx);
        this.groupsSupplier = groupsSupplier;
        int numGroups = groupsSupplier.get() != null ? groupsSupplier.get().numGroups : 12;
        this.label.setValue("Group Strip Filter");
        groups = new BooleanParameter[numGroups];
        for (int g = 0; g < numGroups; g++) {
            groups[g] = new BooleanParameter("g" + (g + 1), false);
            addParameter(groups[g]);
        }
    }

    @Override
    public void run(double deltaMs, double amount) {
        DynamicStripGroups stripGroups = groupsSupplier.get();
        if (stripGroups == null) return;
        if (!(lx.model instanceof StripsModel)) return;

        boolean anyEnabled = false;
        boolean[] enabled = new boolean[groups.length];
        for (int g = 0; g < groups.length; g++) {
            enabled[g] = groups[g].getValueb();
            anyEnabled |= enabled[g];
        }
        if (!anyEnabled) return;

        @SuppressWarnings("unchecked")
        List<Strip> strips = ((StripsModel<Strip>) lx.model).getStrips();
        for (int s = 0; s < strips.size(); s++) {
            boolean keep = false;
            for (int g = 0; g < groups.length; g++) {
                if (enabled[g] && stripGroups.isInGroup(s, g)) {
                    keep = true;
                    break;
                }
            }
            if (!keep) {
                int[] colors = getColors();
                for (LXPoint p : strips.get(s).getPoints()) {
                    if (p.index >= 0 && p.index < colors.length) {
                        colors[p.index] = LXColor.BLACK;
                    }
                }
            }
        }
    }
}
