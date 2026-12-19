package com.symmetrylabs.shows.pilots;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;
import com.symmetrylabs.util.ColorUtils;
import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.LXParameter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class StripStarfield<T extends Strip> extends SLPattern<StripsModel<T>> {
    public static final String GROUP_NAME = PilotsShow.SHOW_NAME;

    private final CompoundParameter period = new CompoundParameter("period", 100, 1, 1000);
    private final CompoundParameter release = new CompoundParameter("release", 250, 0, 5000);
    private final BooleanParameter sync = new BooleanParameter("sync", false).setMode(BooleanParameter.Mode.MOMENTARY);

    private List<List<Integer>> stripKeys;
    private float t = 0;
    private long stage;

    public StripStarfield(LX lx) {
        super(lx);
        addParameter(period);
        addParameter(release);
        addParameter(sync);

        resetStrips();
    }

    @Override
    protected void onModelChanged(LXModel model) {
        super.onModelChanged(model);
        resetStrips();
    }

    private void resetStrips() {
        t = 0;
        stage = 0;
        stripKeys = new ArrayList<>(model.getStrips().size());
        for (Strip strip : model.getStrips()) {
            List<Integer> keys = new ArrayList<>(strip.size);
            for (int j = 0; j < strip.size; j++) keys.add(j);
            Collections.shuffle(keys);
            stripKeys.add(keys);
        }
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        if (p == sync && sync.getValueb()) {
            t = 0;
        }
    }

    @Override
    public void run(double elapsedMs) {
        t += elapsedMs;
        float p = period.getValuef();
        boolean firstFrame = false;
        if (t > p) {
            stage += (long) (t / p);
            t = t % p;
            firstFrame = true;
        }

        final int white = LXColor.rgb(255, 255, 255);
        final int black = 0;
        final float duration = release.getValuef();

        for (int i = 0; i < stripKeys.size(); i++) {
            Strip s = model.getStripByIndex(i);
            List<Integer> skeys = stripKeys.get(i);
            if (skeys.isEmpty()) continue;
            int stripStage = (int) (stage % skeys.size());
            for (int j = 0; j < s.points.length; j++) {
                int pstage = Math.floorMod(stripStage - skeys.get(j), skeys.size());
                float age = p * pstage + t;
                colors[s.points[j].index] =
                    age > duration ? black :
                    pstage == 0 && (firstFrame || duration == 0) ? white :
                    ColorUtils.setAlpha(white, 1f - (age / duration));
            }
        }
    }
}
