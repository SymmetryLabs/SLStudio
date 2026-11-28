package com.symmetrylabs.shows.flash;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingConfig;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicShowBase;
import heronarts.lx.LX;
import heronarts.lx.LXChannel;

public class FlashShow extends DynamicShowBase {
    public static final String SHOW_NAME = "flash";

    public static StripIlluminator illuminator;
    public static LXChannel illumChannel;

    public FlashShow() {
        super(SHOW_NAME,
            "data/flash-mapping.json",
            "data/flash-groups.json",
            14,
            legacyOptions());
    }

    private static DynamicMappingConfig.LegacyOptions legacyOptions() {
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.defaultControllerName = "Flash";
        opts.defaultIp = "192.168.1.50";
        opts.defaultUniverseCount = 64;
        opts.legacyGrbInverted = true;
        opts.fullDmxFrame = false;
        opts.packetGapMicros = 3;
        opts.defaultUniversesCollapsed = true;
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
