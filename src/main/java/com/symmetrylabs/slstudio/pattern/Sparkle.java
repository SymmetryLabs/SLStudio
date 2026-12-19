package com.symmetrylabs.slstudio.pattern;

import com.symmetrylabs.color.Ops8;

import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;

import heronarts.lx.LX;
import heronarts.lx.LXPattern;
import heronarts.lx.LXUtils;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;

public class Sparkle extends LXPattern {
    private CompoundParameter densityParameter = new CompoundParameter("Dens", 0.15);
    private CompoundParameter attackParameter = new CompoundParameter("Attack", 0.4);
    private CompoundParameter decayParameter = new CompoundParameter("Decay", 0.3);
    private CompoundParameter hueParameter = new CompoundParameter("Hue", 0.5);
    private CompoundParameter hueVarianceParameter = new CompoundParameter("HueVar", 0.25);
    private CompoundParameter saturationParameter = new CompoundParameter("Sat", 0.5);

    private boolean[] occupied;

    class Spark {
        float value;
        float hue;
        boolean hasPeaked;
        final int index;

        Spark(int index) {
            this.index = index;
            hue = (float) LXUtils.random(0, 1);
            boolean infiniteAttack = (attackParameter.getValuef() > 0.999);
            hasPeaked = infiniteAttack;
            value = (infiniteAttack ? 1 : 0);
        }

        // returns TRUE if this should die
        boolean age(double ms) {
            if (!hasPeaked) {
                value = value + (float) (ms / 1000.0f * ((attackParameter.getValuef() + 0.01) * 5));
                if (value >= 1.0) {
                    value = (float)1.0;
                    hasPeaked = true;
                }
                return false;
            } else {
                value = value - (float) (ms / 1000.0f * ((decayParameter.getValuef() + 0.01) * 10));
                return value <= 0;
            }
        }
    }

    private float leftoverMs = 0;
    private final List<Spark> sparks = new LinkedList<>();

    public Sparkle(LX lx) {
        super(lx);
        addParameter(densityParameter);
        addParameter(attackParameter);
        addParameter(decayParameter);
        addParameter(hueParameter);
        addParameter(hueVarianceParameter);
        addParameter(saturationParameter);
        occupied = new boolean[model.size];
    }

    @Override
    protected void onModelChanged(LXModel model) {
        super.onModelChanged(model);
        // A structural edit can reassign point indexes even when the size is unchanged.
        sparks.clear();
        occupied = new boolean[model.size];
        leftoverMs = 0;
    }

    public void run(double deltaMs) {
        Arrays.fill(colors, Ops8.BLACK);
        List<LXVector> vectors = getVectorList();
        if (vectors.isEmpty()) return;

        leftoverMs += deltaMs;
        // A single vertical strip has effectively no X span.
        float span = model.xRange < .001f ? Math.max(1, Math.max(model.yRange, model.zRange)) : model.xRange;
        float msPerSpark = 1000.f / (float)((densityParameter.getValuef() + .01) * (span * 10));
        while (leftoverMs > msPerSpark) {
            leftoverMs -= msPerSpark;
            int index = vectors.get((int) LXUtils.random(0, vectors.size())).index;
            if (!occupied[index]) {
                sparks.add(new Spark(index));
                occupied[index] = true;
            }
        }

        for (Spark spark : sparks) {
            float hue = ((float)(hueParameter.getValuef() + (hueVarianceParameter.getValuef() * spark.hue))) % 1.0f;
            int c = lx.hsb(hue * 360, saturationParameter.getValuef() * 100, (spark.value) * 100);
            colors[spark.index] = c;
        }

        Iterator<Spark> i = sparks.iterator();
        while (i.hasNext()) {
            Spark spark = i.next();
            boolean dead = spark.age(deltaMs);
            if (dead) {
                i.remove();
                occupied[spark.index] = false;
            }
        }
    }
}
