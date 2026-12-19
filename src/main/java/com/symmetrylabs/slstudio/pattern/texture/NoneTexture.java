package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;

/** Neutral white mask, including pixels added while this pattern is running. */
public class NoneTexture extends PixelTexture {
    public NoneTexture(LX lx) {
        super(lx);
    }

    @Override
    protected int colorAt(int ordinal) {
        return LXColor.WHITE;
    }
}
