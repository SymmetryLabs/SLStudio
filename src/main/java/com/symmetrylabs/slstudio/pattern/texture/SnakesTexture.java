package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.LXUtils;
import heronarts.lx.color.LXColor;
import heronarts.lx.modulator.LXModulator;
import heronarts.lx.modulator.SawLFO;
import heronarts.lx.modulator.SinLFO;
import heronarts.lx.parameter.CompoundParameter;

public class SnakesTexture extends PixelTexture.Chase {
    private static final int SEGMENTS_PER_BRANCH = 8 * SEGMENTS_PER_BLOCK;
    private static final int SNAKES = 24;
    private final LXModulator[] positions = new LXModulator[SNAKES];
    private final LXModulator[] sizes = new LXModulator[SNAKES];

    public final CompoundParameter speed = new CompoundParameter("Speed", 7000, 19000, 2000)
        .setDescription("Speed of snakes moving");
    public final CompoundParameter modSpeed = new CompoundParameter("ModSpeed", 7000, 19000, 2000)
        .setDescription("Speed of snake length modulation");
    public final CompoundParameter size = new CompoundParameter("Size", 15, 10, 100)
        .setDescription("Size of longest snake");

    public SnakesTexture(LX lx) {
        super(lx);
        speed.setExponent(.5);
        modSpeed.setExponent(.5);
        addParameter("speed", speed);
        addParameter("modSpeed", modSpeed);
        addParameter("size", size);
        for (int i = 0; i < SNAKES; ++i) {
            positions[i] = startModulator(new SawLFO(0, SEGMENTS_PER_BRANCH, speed).randomBasis());
            sizes[i] = startModulator(new SinLFO(4, size, offsetPeriod(modSpeed, 100 * i)).randomBasis());
        }
    }

    @Override
    protected void renderSegments(int[] segments) {
        for (int start = 0; start < segments.length; start += SEGMENTS_PER_BRANCH) {
            int snake = (start / SEGMENTS_PER_BRANCH) % SNAKES;
            int length = Math.min(SEGMENTS_PER_BRANCH, segments.length - start);
            // Fit the whole chase to a short run, keeping the head at least one segment wide.
            float scale = length / (float) SEGMENTS_PER_BRANCH;
            float center = positions[snake].getValuef() * scale;
            float falloff = 100 / Math.max(1, sizes[snake].getValuef() * scale);
            for (int i = 0; i < length; ++i) {
                float distance = LXUtils.wrapdistf(i, center, length);
                segments[start + i] = LXColor.gray(Math.max(0, 100 - falloff * distance));
            }
        }
    }
}
