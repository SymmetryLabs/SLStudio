package com.symmetrylabs.shows.kantreehouse;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingConfig;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicShowBase;

/**
 * Kan Treehouse Panels.obj: one RGB pixel per LED at 60 LEDs/m (4 ft per OBJ unit).
 * Each panel n starts at its lowest rim vertex and follows the outer face winding.
 * Universe 2n-1 carries LEDs 1-170; 2n carries the rest, with no other panel sharing it.
 */
public class KanTreehouseShow extends DynamicShowBase {
    public static final String SHOW_NAME = "kan treehouse";

    public KanTreehouseShow() {
        super(SHOW_NAME,
            "data/kan-treehouse-mapping.json",
            "data/kan-treehouse-groups.json",
            12,
            legacyOptions());
    }

    private static DynamicMappingConfig.LegacyOptions legacyOptions() {
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.startBlank = true;
        opts.defaultUniverseWireOffset = -1;
        return opts;
    }
}
