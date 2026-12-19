package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.modulator.SinLFO;
import heronarts.lx.parameter.CompoundParameter;

import static com.symmetrylabs.util.MathUtils.random;

public class SparkleTexture extends PixelTexture.Repeating {
    public final CompoundParameter speed = new CompoundParameter("Speed", 1000, 5000, 200)
        .setDescription("Speed of the sparkling");
    public final CompoundParameter bright = new CompoundParameter("Bright", 60, 20, 100)
        .setDescription("Minimum peak brightness of a sparkle");
    private final SinLFO[] levels = new SinLFO[BLOCK_SIZE];

    public SparkleTexture(LX lx) {
        super(lx, BLOCK_SIZE);
        speed.setExponent(.5);
        addParameter("speed", speed);
        addParameter("bright", bright);
        for (int i = 0; i < levels.length; ++i) {
            levels[i] = new SinLFO(0, 0, 1000);
            startModulator(levels[i]);
            initialize(levels[i]);
        }
    }

    private void initialize(SinLFO level) {
        level.setRange(0, random(bright.getValuef(), 100));
        level.setPeriod(Math.min(7000, speed.getValuef() * random(1, 2)));
    }

    @Override
    protected void updateMask() {
        for (int i = 0; i < levels.length; ++i) {
            if (levels[i].loop()) initialize(levels[i]);
            mask[i] = LXColor.gray(levels[i].getValuef());
        }
    }
}
