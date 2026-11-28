package com.symmetrylabs.shows.mikey;

import java.util.List;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;

import heronarts.lx.LX;
import heronarts.lx.LXEffect;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;

/**
 * Ambient: a guaranteed minimum light level for any pattern.
 *
 * Pixels darker than Level are lifted towards a soft ambient colour; pixels
 * already brighter than Level are left untouched, so the pattern's peaks and
 * movement keep their full contrast. Put it on the master to make sure the
 * space is never too dark, whatever is playing.
 *
 * Long string runs are skipped by default so they never glow as a solid
 * outline.
 */
public class Ambient extends LXEffect {

    public final CompoundParameter level = (CompoundParameter)
        new CompoundParameter("Level", 0.2, 0, 0.6)
        .setDescription("Minimum brightness of the space");
    public final CompoundParameter hue = (CompoundParameter)
        new CompoundParameter("Hue", 35, 0, 360)
        .setDescription("Colour of the ambient light");
    public final CompoundParameter sat = (CompoundParameter)
        new CompoundParameter("Sat", 0.3, 0, 1)
        .setDescription("Saturation of the ambient light (low = soft white)");
    public final BooleanParameter skipStrings = new BooleanParameter("NoStr", true)
        .setDescription("Leave long string runs alone so they don't outline the edges");

    private static final int STRING_MIN_POINTS = 20;

    public Ambient(LX lx) {
        super(lx);
        addParameter("level", level);
        addParameter("hue", hue);
        addParameter("sat", sat);
        addParameter("skipStrings", skipStrings);
    }

    @Override
    public void run(double deltaMs, double amount) {
        final float lv = level.getValuef() * (float) amount;
        if (lv <= 0) return;

        int amb = LXColor.hsb(hue.getValuef(), sat.getValuef() * 100, lv * 100);
        final int ar = (amb >> 16) & 0xff, ag = (amb >> 8) & 0xff, ab = amb & 0xff;

        if (skipStrings.getValueb() && lx.model instanceof StripsModel) {
            @SuppressWarnings("unchecked")
            List<Strip> strips = ((StripsModel<Strip>) lx.model).getStrips();
            for (Strip s : strips) {
                if (s.getPoints().size() >= STRING_MIN_POINTS) continue;
                for (LXPoint p : s.getPoints()) lift(p.index, lv, ar, ag, ab);
            }
        } else {
            for (int i = 0; i < colors.length; i++) lift(i, lv, ar, ag, ab);
        }
    }

    private void lift(int i, float lv, int ar, int ag, int ab) {
        int c = colors[i];
        int r = (c >> 16) & 0xff, g = (c >> 8) & 0xff, b = c & 0xff;
        float bright = Math.max(r, Math.max(g, b)) / 255f;
        if (bright >= lv) return;
        // Fill in the missing light smoothly: full ambient at black, none at Level
        float u = 1 - bright / lv;
        float w = u * u * (3 - 2 * u);
        r = Math.min(255, r + (int) (ar * w));
        g = Math.min(255, g + (int) (ag * w));
        b = Math.min(255, b + (int) (ab * w));
        colors[i] = (c & 0xff000000) | (r << 16) | (g << 8) | b;
    }
}
