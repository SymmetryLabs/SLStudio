package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicUniverseSelector;
import heronarts.lx.LX;

/** Backward-compatible class name so saved .lxp projects load cleanly. */
public class UniverseSelector extends DynamicUniverseSelector {
    public UniverseSelector(LX lx) {
        super(lx);
    }
}
