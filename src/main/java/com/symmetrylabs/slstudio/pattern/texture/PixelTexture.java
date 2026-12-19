package com.symmetrylabs.slstudio.pattern.texture;

import heronarts.lx.LX;
import heronarts.lx.LXPattern;
import heronarts.lx.LXUtils;
import heronarts.lx.PolyBuffer;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.FunctionalParameter;
import heronarts.lx.transform.LXVector;

import static heronarts.lx.PolyBuffer.Space.SRGB8;

/** The tree textures use 10 pixels per leaf and 15 leaves per twig, here tiled in model order. */
public abstract class PixelTexture extends LXPattern {
    public static final String GROUP_NAME = "textures";
    static final int SEGMENT_SIZE = 10;
    static final int SEGMENTS_PER_BLOCK = 15;
    static final int BLOCK_SIZE = SEGMENTS_PER_BLOCK * SEGMENT_SIZE;

    protected PixelTexture(LX lx) {
        super(lx);
    }

    public String getAuthor() {
        return "Mark C. Slee";
    }

    protected void updateMask() { }

    protected abstract int colorAt(int ordinal);

    @Override
    protected final void run(double deltaMs, PolyBuffer.Space preferredSpace) {
        updateMask();
        int[] output = (int[]) getArray(SRGB8);
        LXVector[] pixels = getVectorArray();
        // A mask warp can hide pixels, but should not shift the texture on the remaining LEDs.
        for (int i = 0; i < pixels.length; ++i) {
            LXVector pixel = pixels[i];
            if (pixel != null) output[pixel.index] = colorAt(i);
        }
        markModified(SRGB8);
    }

    /** Chases light each segment as a unit rather than drawing a mask inside it. */
    abstract static class Chase extends PixelTexture {
        private int[] segments = new int[0];

        Chase(LX lx) {
            super(lx);
        }

        protected static FunctionalParameter offsetPeriod(CompoundParameter period, int offsetMs) {
            return new FunctionalParameter() {
                @Override
                public double getValue() {
                    return period.getValue() + offsetMs;
                }
            };
        }

        @Override
        protected final void updateMask() {
            int count = (model.size + SEGMENT_SIZE - 1) / SEGMENT_SIZE;
            if (segments.length != count) segments = new int[count];
            renderSegments(segments);
        }

        protected abstract void renderSegments(int[] segments);

        @Override
        protected final int colorAt(int ordinal) {
            return segments[ordinal / SEGMENT_SIZE];
        }
    }

    abstract static class Repeating extends PixelTexture {
        public final BooleanParameter rotate = new BooleanParameter("Rotate", false)
            .setDescription("Shift the mask by one pixel on each repeat");
        protected final int[] mask;

        Repeating(LX lx, int length) {
            super(lx);
            mask = new int[length];
            addParameter(rotate);
        }

        @Override
        protected int colorAt(int ordinal) {
            int offset = rotate.isOn() ? ordinal / mask.length : 0;
            return mask[(ordinal + offset) % mask.length];
        }

        protected final void drawLoop(int start, float position, float width) {
            float falloff = 100 / Math.max(1, width);
            for (int i = 0; i < SEGMENT_SIZE; ++i) {
                float distance = LXUtils.wrapdistf(i, position, SEGMENT_SIZE);
                mask[start + i] = LXColor.gray(Math.max(0, 100 - falloff * distance));
            }
        }
    }
}
