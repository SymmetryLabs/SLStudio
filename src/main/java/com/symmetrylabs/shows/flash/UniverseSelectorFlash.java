package com.symmetrylabs.shows.flash;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicUniverseSelector;
import heronarts.lx.LX;

/** Backward-compatible class name so saved .lxp projects load cleanly. */
public class UniverseSelectorFlash extends DynamicUniverseSelector {
    public UniverseSelectorFlash(LX lx) {
        super(lx);
    }
}
