package com.symmetrylabs.shows.mikey;

import java.util.List;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;

import heronarts.lx.LX;
import heronarts.lx.LXEffect;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;

/**
 * Accent: turns the chosen groups into accent lighting for whatever pattern is
 * running. On those strips only the bright moments (crests, sparkles, hits)
 * come through; the dimmer wash underneath is removed, so decorative fixtures
 * like edge strings never glow as a solid outline.
 *
 * Pick groups with g1-g8 (same numbering as the GROUPS tab). With no group
 * picked the effect does nothing. Other strips are untouched.
 */
public class AccentFilter extends LXEffect {

    public final CompoundParameter threshold = (CompoundParameter)
        new CompoundParameter("Thresh", 0.5, 0, 1)
        .setDescription("Brightness a pixel must reach before it shows on accent strips");

    public final CompoundParameter soft = (CompoundParameter)
        new CompoundParameter("Soft", 0.2, 0.01, 1)
        .setDescription("How gradually accents fade in above the threshold");

    public final CompoundParameter level = (CompoundParameter)
        new CompoundParameter("Level", 0.7, 0, 1)
        .setDescription("Overall brightness of accent strips");

    public final BooleanParameter[] groups = new BooleanParameter[StripGroups.NUM_GROUPS];

    public AccentFilter(LX lx) {
        super(lx);
        addParameter("threshold", threshold);
        addParameter("soft", soft);
        addParameter("level", level);
        for (int g = 0; g < StripGroups.NUM_GROUPS; g++) {
            groups[g] = new BooleanParameter("g" + (g + 1), false)
                .setDescription("Treat group " + (g + 1) + " as accent lighting");
            addParameter("g" + (g + 1), groups[g]);
        }
    }

    @Override
    public void run(double deltaMs, double amount) {
        if (amount <= 0 || !(lx.model instanceof StripsModel)) return;

        boolean any = false;
        boolean[] on = new boolean[StripGroups.NUM_GROUPS];
        for (int g = 0; g < StripGroups.NUM_GROUPS; g++) {
            on[g] = groups[g].getValueb();
            any |= on[g];
        }
        if (!any) return;

        final float th = threshold.getValuef();
        final float sf = soft.getValuef();
        final float lv = level.getValuef();
        final float amt = (float) amount;

        @SuppressWarnings("unchecked")
        List<Strip> strips = ((StripsModel<Strip>) lx.model).getStrips();
        for (int s = 0; s < strips.size(); s++) {
            boolean accent = false;
            for (int g = 0; g < StripGroups.NUM_GROUPS; g++) {
                if (on[g] && StripGroups.isInGroup(s, g)) {
                    accent = true;
                    break;
                }
            }
            if (!accent) continue;

            for (LXPoint p : strips.get(s).getPoints()) {
                int c = colors[p.index];
                int r = (c >> 16) & 0xff, gr = (c >> 8) & 0xff, b = c & 0xff;
                float bright = Math.max(r, Math.max(gr, b)) / 255f;
                float u = (bright - th) / sf;
                u = u < 0 ? 0 : (u > 1 ? 1 : u);
                float keep = u * u * (3 - 2 * u) * lv;
                // Blend with the original by the effect's enabled amount
                float k = 1 - amt + amt * keep;
                colors[p.index] = (c & 0xff000000)
                    | ((int) (r * k) << 16) | ((int) (gr * k) << 8) | (int) (b * k);
            }
        }
    }
}
