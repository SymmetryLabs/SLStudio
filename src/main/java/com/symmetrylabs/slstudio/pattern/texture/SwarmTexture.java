package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.LXUtils;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import heronarts.lx.modulator.LXModulator;
import heronarts.lx.modulator.SawLFO;
import heronarts.lx.modulator.SinLFO;
import heronarts.lx.parameter.CompoundParameter;

import static com.symmetrylabs.util.MathUtils.dist;

public class SwarmTexture extends PixelTexture.Chase {
    public final CompoundParameter speed = new CompoundParameter("Speed", 2000, 10000, 500)
        .setDescription("Speed of swarm motion");
    public final CompoundParameter base = new CompoundParameter("Base", 10, 60, 1)
        .setDescription("Base size of swarm");
    public final CompoundParameter floor = new CompoundParameter("Floor", 20, 0, 100)
        .setDescription("Base level of swarm brightness");

    private final LXModulator[] positions = new LXModulator[5];
    private final LXModulator swarmX = axis(17000, 15000);
    private final LXModulator swarmY = axis(19000, 13000);
    private final LXModulator swarmZ = axis(19000, 13000);

    public SwarmTexture(LX lx) {
        super(lx);
        speed.setExponent(.25);
        addParameter("speed", speed);
        addParameter("base", base);
        addParameter("floor", floor);
        for (int i = 0; i < positions.length; ++i) {
            int start = i % 2 == 0 ? 0 : SEGMENTS_PER_BLOCK;
            positions[i] = startModulator(new SawLFO(start, SEGMENTS_PER_BLOCK - start,
                offsetPeriod(speed, 500 * i)).randomBasis());
        }
    }

    private LXModulator axis(int lowPeriod, int highPeriod) {
        LXModulator low = startModulator(new SinLFO(0, .2f,
            startModulator(new SinLFO(3000, 9000, lowPeriod).randomBasis())));
        LXModulator high = startModulator(new SinLFO(.8f, 1,
            startModulator(new SinLFO(4000, 7000, highPeriod).randomBasis())));
        LXModulator period = startModulator(new SinLFO(9000, 17000, 33000).randomBasis());
        return startModulator(new SinLFO(low, high, period).randomBasis());
    }

    @Override
    protected void renderSegments(int[] segments) {
        float x = swarmX.getValuef(), y = swarmY.getValuef(), z = swarmZ.getValuef();
        float size = base.getValuef(), minimum = floor.getValuef();
        for (int start = 0; start < segments.length; start += SEGMENTS_PER_BLOCK) {
            int group = (start / SEGMENTS_PER_BLOCK) % positions.length;
            int length = Math.min(SEGMENTS_PER_BLOCK, segments.length - start);
            float center = positions[group].getValuef() * (length / (float) SEGMENTS_PER_BLOCK);
            for (int i = 0; i < length; ++i) {
                LXPoint anchor = model.points[(start + i) * SEGMENT_SIZE];
                float falloff = Math.min(100, size + 40 * dist(anchor.xn, anchor.yn, anchor.zn, x, y, z));
                float distance = LXUtils.wrapdistf(i, center, length);
                segments[start + i] = LXColor.gray(Math.max(minimum, 100 - falloff * distance));
            }
        }
    }
}
