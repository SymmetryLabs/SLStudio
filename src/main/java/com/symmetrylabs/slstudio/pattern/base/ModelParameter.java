package com.symmetrylabs.slstudio.pattern.base;

import heronarts.lx.parameter.CompoundParameter;

/** A model-space control that remembers its setting when an axis disappears. */
public final class ModelParameter extends CompoundParameter {
    private enum Scale { ABSOLUTE, RELATIVE, PROPORTIONAL }

    private final Scale scale;
    private final double initial;
    private double setting;

    public static ModelParameter relative(String label, double fraction, double min, double max) {
        return new ModelParameter(label, fraction, min, max, Scale.RELATIVE);
    }

    public static ModelParameter absolute(String label, double value, double min, double max) {
        return new ModelParameter(label, value, min, max, Scale.ABSOLUTE);
    }

    /** A fraction of the full extent, with a lower limit on the displayed value. */
    public static ModelParameter proportional(String label, double fraction, double min, double max) {
        return new ModelParameter(label, fraction, min, max, Scale.PROPORTIONAL);
    }

    private ModelParameter(String label, double value, double min, double max, Scale scale) {
        super(label, valueAt(scale, value, min, max), min, max);
        this.scale = scale;
        this.initial = this.setting = value;
    }

    private static double valueAt(Scale scale, double setting, double min, double max) {
        if (scale == Scale.RELATIVE) return min + (max - min) * setting;
        if (scale == Scale.PROPORTIONAL) return max * setting;
        return setting;
    }

    public void remap(double min, double max) {
        if (min == range.min && max == range.max) return;
        // A previous range may have clamped the displayed value without a user edit.
        double previous = Math.max(range.min, Math.min(range.max, valueAt(scale, setting, range.min, range.max)));
        if (getBaseValue() != previous) {
            if (scale == Scale.RELATIVE) setting = getBaseNormalized();
            else if (scale == Scale.PROPORTIONAL && range.max > 0) setting = getBaseValue() / range.max;
            else setting = getBaseValue();
        }
        setRange(min, max, valueAt(scale, setting, min, max));
    }

    @Override
    public ModelParameter reset() {
        setting = initial;
        setValue(valueAt(scale, setting, range.min, range.max));
        return this;
    }
}
