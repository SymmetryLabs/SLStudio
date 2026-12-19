package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.modulator.LXModulator;
import heronarts.lx.modulator.SinLFO;
import heronarts.lx.parameter.CompoundParameter;

public class WaveTexture extends PixelTexture.Repeating {
    public final CompoundParameter speed = new CompoundParameter("Speed", 1000, 4000, 250)
        .setDescription("Speed of oscillation between the two sides of each segment");
    private final LXModulator[] sides = new LXModulator[SEGMENTS_PER_BLOCK];

    public WaveTexture(LX lx) {
        super(lx, BLOCK_SIZE);
        speed.setExponent(.5);
        addParameter("speed", speed);
        for (int i = 0; i < sides.length; ++i) {
            sides[i] = startModulator(new SinLFO("Side", 0, 100, speed).setBasis(i / (float) sides.length));
        }
    }

    @Override
    protected void updateMask() {
        int index = 0;
        for (LXModulator side : sides) {
            float level = side.getValuef();
            int a = LXColor.gray(level);
            int b = LXColor.gray(100 - level);
            // The original wave separates the two sides with one dark LED.
            for (int i = 0; i < SEGMENT_SIZE; ++i) {
                mask[index++] = i < 3 ? a : i == 3 ? LXColor.BLACK : b;
            }
        }
    }
}
