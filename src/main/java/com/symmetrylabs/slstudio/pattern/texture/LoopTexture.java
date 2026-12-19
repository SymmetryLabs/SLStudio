package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.modulator.LXModulator;
import heronarts.lx.modulator.SawLFO;
import heronarts.lx.parameter.CompoundParameter;

public class LoopTexture extends PixelTexture.Repeating {
    public final CompoundParameter speed = new CompoundParameter("Speed", 500, 2000, 200)
        .setDescription("Speed of the loop motion");
    public final CompoundParameter size = new CompoundParameter("Size", 3, 1, SEGMENT_SIZE)
        .setDescription("Size of the thread");
    private final LXModulator position;

    public LoopTexture(LX lx) {
        super(lx, SEGMENT_SIZE);
        speed.setExponent(.5);
        addParameter("rate", speed);
        addParameter("size", size);
        position = startModulator(new SawLFO(0, SEGMENT_SIZE, speed));
    }

    @Override
    protected void updateMask() {
        drawLoop(0, position.getValuef(), size.getValuef());
    }
}
