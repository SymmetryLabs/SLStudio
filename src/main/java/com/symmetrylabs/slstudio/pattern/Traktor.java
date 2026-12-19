package com.symmetrylabs.slstudio.pattern;

import heronarts.lx.LX;
import heronarts.lx.LXPattern;
import heronarts.lx.audio.GraphicMeter;
import heronarts.lx.audio.LXAudioInput;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;

import com.symmetrylabs.util.MathUtils;

public class Traktor extends LXPattern {

    private LXAudioInput audioInput = lx.engine.audio.getInput();
    private GraphicMeter eq = new GraphicMeter(audioInput);

    final int FRAME_WIDTH = 120;

    final CompoundParameter speed = new CompoundParameter("Speed", 0.5);
    final CompoundParameter hueSpread = new CompoundParameter("HueVar", .4, 0, 1);
    final CompoundParameter trebleGain = new CompoundParameter("trebG", 1, 0, 10);
    final CompoundParameter bassGain = new CompoundParameter("bassG", 1, 0, 10);
    private float[] bass = new float[FRAME_WIDTH];
    private float[] treble = new float[FRAME_WIDTH];

    private int index = 0;

    public Traktor(LX lx) {
        super(lx);
        for (int i = 0; i < FRAME_WIDTH; ++i) {
            bass[i] = 0;
            treble[i] = 0;
        }
        addParameter(speed);
        addParameter(hueSpread);
        addParameter(bassGain);
        addParameter(trebleGain);
        addModulator(eq).start();
    }

    public void onActive() {
        eq.slope.setValue(6);
        eq.gain.setValue(12);
        eq.range.setValue(36);
        eq.release.setValue(200);
        // addParameter(eq.gain);
        // addParameter(eq.range);
        // addParameter(eq.attack);
        // addParameter(eq.release);
        // addParameter(eq.slope);
    }

    int counter = 0;

    static int historyIndex(int index, int length, float x, float width) {
        int lag = width < 1e-3f ? 0 : (int) MathUtils.constrain((1 - x / width) * length, 0, length - 1);
        return (index + length - lag) % length;
    }

    static int flatColor(float hue, float bass, float treble) {
        return LXColor.blend(LXColor.hsb(hue, 100, MathUtils.constrain(100 * bass, 0, 100)),
            LXColor.hsb(hue + 40, 60, MathUtils.constrain(100 * treble, 0, 100)), LXColor.Blend.ADD);
    }

    public void run(double deltaMs) {

        int stepThresh = (int) (40 - 39 * speed.getValuef());
        counter += deltaMs;
        if (counter < stepThresh) {
            return;
        }
        counter = counter % stepThresh;

        index = (index + 1) % FRAME_WIDTH;

        final float rawBass = eq.getAveragef(0, 4);
        final float rawTreble = eq.getAveragef(eq.numBands - 7, 7);

        bass[index] = rawBass * rawBass * rawBass * rawBass;
        treble[index] = rawTreble * rawTreble;
        final float hueV = hueSpread.getValuef();
        final float bassG = bassGain.getValuef();
        final float trebG = trebleGain.getValuef();


        getVectorList().parallelStream().forEach(p -> {
            int pos = historyIndex(index, FRAME_WIDTH, p.x - model.xMin, model.xRange);
            if (model.yRange < 1e-3f) {
                colors[p.index] = flatColor(palette.getHuef() + .8f * hueV * MathUtils.abs(p.x - model.cx), bassG * bass[pos], trebG * treble[pos]);
                return;
            }
            float halfHeight = model.yRange * .5f;

            int c = lx.hsb(
                360 + palette.getHuef() + .8f * hueV * MathUtils.abs(p.x - model.cx),
                100,
                MathUtils.constrain(9 * bassG * (bass[pos] * halfHeight - MathUtils.abs(p.y - model.cy + 5)), 0, 100)
            );

            colors[p.index] = LXColor.blend(c, lx.hsb(
                400 + palette.getHuef() + .5f * hueV * MathUtils.abs(p.x - model.cx),
                60,
                MathUtils.constrain(7 * trebG * (treble[pos] * .6f * halfHeight - MathUtils.abs(p.y - model.cy)), 0, 100)
            ), LXColor.Blend.ADD);
        });
    }
}
