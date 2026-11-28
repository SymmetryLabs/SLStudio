package com.symmetrylabs.shows.cuddlefish;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicStripIlluminator;
import heronarts.lx.LX;

/** Backward-compatible class name so saved .lxp projects load cleanly. */
public class StripIlluminator extends DynamicStripIlluminator {
    public StripIlluminator(LX lx) {
        super(lx);
    }
}
