package com.symmetrylabs.shows.cuddlefish;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingConfig;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicShowBase;
import heronarts.lx.LX;
import heronarts.lx.LXChannel;

public class CuddlefishShow extends DynamicShowBase {
    public static final String SHOW_NAME = "cuddlefish";

    public static StripIlluminator illuminator;
    public static LXChannel illumChannel;

    public CuddlefishShow() {
        super(SHOW_NAME,
            "data/cuddlefish-mapping.json",
            "data/cuddlefish-groups.json",
            12,
            legacyOptions());
    }

    private static DynamicMappingConfig.LegacyOptions legacyOptions() {
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.defaultControllerName = "Cuddlefish";
        opts.defaultIp = "192.168.1.50";
        opts.defaultUniverseCount = 96;
        opts.legacyGrbInverted = true;
        opts.fullDmxFrame = true;
        opts.packetGapMicros = 50;
        return opts;
    }

    @Override
    protected com.symmetrylabs.slstudio.dynamicmapping.DynamicStripIlluminator createIlluminator(LX lx) {
        return new StripIlluminator(lx);
    }

    @Override
    public void setupLx(LX lx) {
        super.setupLx(lx);
        illuminator = (StripIlluminator) this.illuminator;
        illumChannel = this.illumChannel;
    }
}
