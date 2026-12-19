package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.modulator.LXModulator;
import heronarts.lx.modulator.SawLFO;
import heronarts.lx.modulator.SinLFO;
import heronarts.lx.modulator.TriangleLFO;

public class CrawlTexture extends PixelTexture.Repeating {
    private static final int LOOPS = 24;
    private final LXModulator[] positions = new LXModulator[LOOPS];
    private final LXModulator[] widths = new LXModulator[LOOPS];

    public CrawlTexture(LX lx) {
        super(lx, LOOPS * SEGMENT_SIZE);
        for (int i = 0; i < LOOPS; ++i) {
            LXModulator period = startModulator(new SinLFO(2000, 7000, 19000).randomBasis());
            positions[i] = startModulator(new SawLFO(0, SEGMENT_SIZE, period));
            widths[i] = startModulator(new TriangleLFO(-3, 2 * SEGMENT_SIZE, 19000).randomBasis());
        }
    }

    @Override
    protected void updateMask() {
        for (int i = 0; i < LOOPS; ++i) {
            drawLoop(i * SEGMENT_SIZE, positions[i].getValuef(), widths[i].getValuef());
        }
    }
}
