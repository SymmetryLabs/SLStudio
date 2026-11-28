package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicUniverseSelector;
import heronarts.lx.LX;

/** Backward-compatible class name so saved .lxp projects load cleanly. */
public class UniverseSelectorMikey extends DynamicUniverseSelector {
    public UniverseSelectorMikey(LX lx) {
        super(lx);
    }
}
