package com.symmetrylabs.shows.flash;

import com.symmetrylabs.slstudio.component.HiddenComponent;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicGroupStripFilter;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicShowBase;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicStripGroups;
import heronarts.lx.LX;

import java.io.File;

/** Backward-compatible class name so saved .lxp projects load cleanly. */
@HiddenComponent
public class GroupStripFilter extends DynamicGroupStripFilter {

    private static DynamicStripGroups fallbackGroups;

    public GroupStripFilter(LX lx) {
        super(lx, () -> {
            if (DynamicShowBase.activeController != null) {
                return DynamicShowBase.activeController.stripGroups;
            }
            if (fallbackGroups == null) {
                fallbackGroups = new DynamicStripGroups(14, new File("data/flash-groups.json"));
                fallbackGroups.loadFromDisk();
            }
            return fallbackGroups;
        });
        this.label.setValue("Flash Group Strip Filter");
    }
}
