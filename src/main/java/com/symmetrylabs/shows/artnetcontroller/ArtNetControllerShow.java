package com.symmetrylabs.shows.artnetcontroller;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingConfig;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicShowBase;

/**
 * Blank fully-dynamic ArtNet/PixLite show: starts with zero controllers, zero strips,
 * zero LEDs. Everything is configured live in the MODEL tab.
 */
public class ArtNetControllerShow extends DynamicShowBase {
    public static final String SHOW_NAME = "artnet controller";

    public ArtNetControllerShow() {
        super(SHOW_NAME,
            "data/artnet-controller-mapping.json",
            "data/artnet-controller-groups.json",
            12,
            legacyOptions());
    }

    private static DynamicMappingConfig.LegacyOptions legacyOptions() {
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.startBlank = true;
        opts.defaultIp = "192.168.1.50";
        opts.fullDmxFrame = true;
        opts.packetGapMicros = 50;
        opts.legacyGrbInverted = false;
        // standard 0-based Art-Net wire universes: UI U1 → wire 0 (Universe 1 in node-dmx-simulator)
        opts.defaultUniverseWireOffset = -1;
        return opts;
    }
}
