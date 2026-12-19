package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.modulator.LXModulator;
import heronarts.lx.modulator.SinLFO;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.FunctionalParameter;

public class InOutTexture extends PixelTexture.Repeating {
    public final CompoundParameter speed = new CompoundParameter("Speed", 1000, 5000, 200)
        .setDescription("Speed of the motion");
    public final CompoundParameter size = new CompoundParameter("Size", 2, 1, 4)
        .setDescription("Size of the streak");
    private final LXModulator[] positions = new LXModulator[SEGMENTS_PER_BLOCK];

    public InOutTexture(LX lx) {
        super(lx, BLOCK_SIZE);
        speed.setExponent(.5);
        addParameter("speed", speed);
        addParameter("size", size);
        for (int i = 0; i < positions.length; ++i) {
            final double scale = 1 + .05 * i;
            FunctionalParameter period = new FunctionalParameter() {
                @Override
                public double getValue() {
                    return speed.getValue() * scale;
                }
            };
            positions[i] = startModulator(new SinLFO(0, (SEGMENT_SIZE - 1) / 2., period).randomBasis());
        }
    }

    @Override
    protected void updateMask() {
        float falloff = 100 / size.getValuef();
        int index = 0;
        for (LXModulator position : positions) {
            float center = position.getValuef();
            for (int i = 0; i < SEGMENT_SIZE; ++i) {
                mask[index++] = LXColor.gray(Math.max(0, 100 - falloff * Math.abs(i - center)));
            }
        }
    }
}
