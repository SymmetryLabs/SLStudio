package com.symmetrylabs.shows.mikey;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingConfig;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicShowBase;
import heronarts.lx.LX;
import heronarts.lx.LXChannel;

public class MikeyShow extends DynamicShowBase {
    public static final String SHOW_NAME = "mikey";

    public static StripIlluminator illuminator;
    public static LXChannel illumChannel;

    public MikeyShow() {
        super(SHOW_NAME,
            "data/mikey-mapping.json",
            "data/mikey-groups.json",
            12,
            legacyOptions());
    }

    private static DynamicMappingConfig.LegacyOptions legacyOptions() {
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.defaultControllerName = "Mikey";
        opts.defaultIp = "192.168.1.50";
        opts.defaultUniverseCount = 64;
        opts.legacyGrbInverted = false;
        opts.fullDmxFrame = false;
        opts.packetGapMicros = 3;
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
