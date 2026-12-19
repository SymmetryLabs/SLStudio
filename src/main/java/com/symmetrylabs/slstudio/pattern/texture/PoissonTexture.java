package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;

import java.util.Random;

public class PoissonTexture extends PixelTexture {
    public final CompoundParameter rate = new CompoundParameter("rate", 400, 0, 5000)
        .setDescription("Number of segment advances per frame");
    public final CompoundParameter rampExp = new CompoundParameter("ramp", .8, .01, 10)
        .setDescription("Exponent of the brightness ramp");
    public final BooleanParameter symm = new BooleanParameter("symm", true);
    public final BooleanParameter rewind = new BooleanParameter("rewind", false);

    private final Random random = new Random(0);
    private final int[] ramp = new int[SEGMENT_SIZE];
    private int[] steps = new int[0];

    public PoissonTexture(LX lx) {
        super(lx);
        rate.setExponent(2);
        rampExp.setExponent(2);
        addParameter(rate);
        addParameter(rampExp);
        addParameter(symm);
        addParameter(rewind);
    }

    @Override
    public String getAuthor() {
        return "Haldean Danger Brown";
    }

    @Override
    protected void updateMask() {
        int count = (model.size + SEGMENT_SIZE - 1) / SEGMENT_SIZE;
        if (steps.length != count) {
            steps = new int[count];
            for (int i = 0; i < count; ++i) steps[i] = random.nextInt(SEGMENT_SIZE);
        }
        if (count == 0) return;

        int advances = (int) Math.ceil(rate.getValue());
        // On a single segment the default 400 steps would always land on the same pixel.
        if (count == 1 && advances > 0 && advances % SEGMENT_SIZE == 0) advances = 1;
        int direction = rewind.isOn() ? -1 : 1;
        for (int i = 0; i < advances; ++i) {
            int segment = random.nextInt(count);
            steps[segment] = Math.floorMod(steps[segment] + direction, SEGMENT_SIZE);
        }

        boolean symmetric = symm.isOn();
        float span = symmetric ? SEGMENT_SIZE / 2f : SEGMENT_SIZE;
        for (int i = 0; i < SEGMENT_SIZE; ++i) {
            int distance = symmetric ? Math.min(i, SEGMENT_SIZE - i) : i;
            ramp[i] = LXColor.gray(100 * (1 - Math.pow(distance / span, rampExp.getValue())));
        }
    }

    @Override
    protected int colorAt(int ordinal) {
        int step = steps[ordinal / SEGMENT_SIZE];
        return ramp[(ordinal + SEGMENT_SIZE - step) % SEGMENT_SIZE];
    }
}
