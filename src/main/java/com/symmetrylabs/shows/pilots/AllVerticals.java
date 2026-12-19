package com.symmetrylabs.shows.pilots;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.model.StripsTopology;
import com.symmetrylabs.slstudio.model.StripsTopology.Bundle;
import com.symmetrylabs.slstudio.model.StripsTopology.Dir;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.transform.LXVector;

public class AllVerticals<T extends Strip> extends SLPattern<StripsModel<T>> {
    public static final String GROUP_NAME = PilotsShow.SHOW_NAME;

    public AllVerticals(LX lx) {
        super(lx);
    }

    @Override
    public void run(double deltaMs) {
        int black = LXColor.gray(0);
        for (int i = 0; i < colors.length; i++) {
            colors[i] = black;
        }
        StripsTopology topology = model.getTopology();
        if (topology == null) return;
        for (Bundle b : topology.bundles) {
            for (int stripIdx : b.strips) {
                for (LXVector p : getVectors(model.getStripByIndex(stripIdx).points)) {
                    colors[p.index] = b.dir == Dir.Y ? LXColor.WHITE : LXColor.BLACK;
                }
            }
        }
    }
}
