package com.symmetrylabs.slstudio.dynamicmapping;

import heronarts.lx.LX;

import java.io.File;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * The single live coordinator for a dynamic show: owns the mapping config,
 * strip groups, current model, and ArtNet output, and performs live hot-swaps.
 */
public class DynamicMappingController {

    public final String showName;
    public final File mappingFile;
    public final DynamicMappingConfig config;
    public final DynamicStripGroups stripGroups;

    private LX lx;
    public volatile DynamicStripsModel currentModel;
    public DynamicArtNetOutput output;

    public final List<Runnable> structureListeners = new CopyOnWriteArrayList<>();
    public final List<Runnable> geometryListeners = new CopyOnWriteArrayList<>();

    private final ScheduledExecutorService debounceExecutor;
    private ScheduledFuture<?> pendingRebuild = null;
    private final long debounceMillis;

    /** When true (tests), structural rebuilds use setModelImmediate instead of the queued setModel. */
    public boolean useImmediateSwapForTests = false;

    /** Guards all mutations/reads of the live config structure so the debounce thread never collides with UI edits. */
    private final Object configLock = new Object();

    private final DynamicMappingConfig.LegacyOptions legacyOptions;

    public DynamicMappingController(String showName, File mappingFile, File groupsFile, int numGroups,
                                    DynamicMappingConfig.LegacyOptions legacyOptions) {
        this(showName, mappingFile, groupsFile, numGroups, legacyOptions, 150);
    }

    public DynamicMappingController(String showName, File mappingFile, File groupsFile, int numGroups,
                                    DynamicMappingConfig.LegacyOptions legacyOptions, long debounceMillis) {
        this.showName = showName;
        this.mappingFile = mappingFile;
        this.legacyOptions = (legacyOptions != null) ? legacyOptions : new DynamicMappingConfig.LegacyOptions();
        this.config = DynamicMappingConfig.load(mappingFile, legacyOptions);
        this.stripGroups = new DynamicStripGroups(numGroups, groupsFile);
        this.stripGroups.loadFromDisk();
        this.debounceMillis = debounceMillis;
        this.debounceExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "DynamicMappingController-debounce");
            t.setDaemon(true);
            return t;
        });
    }

    public void buildInitialModel() {
        this.currentModel = DynamicStripsModel.build(showName, config);
        this.stripGroups.ensureSize(currentModel.getStrips().size());
    }

    public void attachLx(LX lx) {
        this.lx = lx;
        this.output = new DynamicArtNetOutput(lx);
        this.output.rebuildFromModel(currentModel);
        lx.addOutput(output);
    }

    public void dispose() {
        this.debounceExecutor.shutdownNow();
        if (this.output != null) {
            this.output.dispose();
        }
    }

    public void addStructureListener(Runnable r) {
        structureListeners.add(r);
    }

    public void addGeometryListener(Runnable r) {
        geometryListeners.add(r);
    }

    private void notifyStructureListeners() {
        for (Runnable r : structureListeners) {
            try {
                r.run();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private void notifyGeometryListeners() {
        for (Runnable r : geometryListeners) {
            try {
                r.run();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    /** Instant geometry update, zero rebuild. */
    public void updateStripGeometry(int globalStripIndex) {
        if (currentModel == null) return;
        DynamicStripsModel.StripEntry entry = currentModel.getStripEntry(globalStripIndex);
        if (entry == null) return;
        // Find the live config strip matching this entry's strip id
        DynamicMappingConfig.StripConfig live = findStripById(entry.ref.strip.id);
        if (live == null) return;
        currentModel.updateStripGeometry(globalStripIndex, live);
        notifyGeometryListeners();
    }

    private DynamicMappingConfig.StripConfig findStripById(String stripId) {
        for (DynamicMappingConfig.StripRef ref : config.allStrips()) {
            if (ref.strip.id.equals(stripId)) {
                return ref.strip;
            }
        }
        return null;
    }

    /** Instant output attribute rebuild (grb/blackout/mute/rgbw), zero model rebuild. */
    public void applyOutputAttributesNow() {
        if (currentModel == null || output == null) return;
        syncSnapshotConfigToLive();
        Runnable rebuild = () -> output.rebuildFromModel(currentModel);
        if (lx != null) {
            synchronized (lx.engine.networkOutputLock) {
                rebuild.run();
            }
        } else {
            rebuild.run();
        }
    }

    /**
     * Copies live config strip/universe attributes into the model snapshot so output
     * rebuilds see the latest values without touching model geometry identity.
     * Geometry fields are only copied for same-sized strips (structural edits
     * still require a rebuild).
     */
    private void syncSnapshotConfigToLive() {
        synchronized (configLock) {
            syncSnapshotConfigToLiveLocked();
        }
    }

    private void syncSnapshotConfigToLiveLocked() {
        DynamicMappingConfig snap = currentModel.configSnapshot;
        java.util.Map<String, DynamicMappingConfig.StripConfig> liveStrips = new java.util.HashMap<>();
        for (DynamicMappingConfig.StripRef ref : config.allStrips()) {
            liveStrips.put(ref.strip.id, ref.strip);
        }
        for (DynamicMappingConfig.StripRef ref : snap.allStrips()) {
            DynamicMappingConfig.StripConfig live = liveStrips.get(ref.strip.id);
            if (live == null) continue;
            ref.strip.grb = live.grb;
            ref.strip.blackout = live.blackout;
            if (live.px == ref.strip.px) {
                ref.strip.tx = live.tx; ref.strip.ty = live.ty; ref.strip.tz = live.tz;
                ref.strip.az = live.az; ref.strip.rx = live.rx; ref.strip.ry = live.ry;
                ref.strip.d = live.d; ref.strip.cv = live.cv;
                ref.strip.circle = live.circle; ref.strip.diameter = live.diameter;
            }
        }
        // universe-level attributes
        java.util.Map<String, DynamicMappingConfig.UniverseConfig> liveUniverses = new java.util.HashMap<>();
        for (DynamicMappingConfig.UniverseRef ref : config.allUniverses()) {
            liveUniverses.put(ref.universe.id, ref.universe);
        }
        for (DynamicMappingConfig.UniverseRef ref : snap.allUniverses()) {
            DynamicMappingConfig.UniverseConfig live = liveUniverses.get(ref.universe.id);
            if (live == null) continue;
            ref.universe.enabled = live.enabled;
            ref.universe.rgbw = live.rgbw;
            ref.universe.label = live.label;
            ref.universe.universeNumber = live.universeNumber;
            ref.universe.autoSpan = live.autoSpan;
        }
        // controller/channel-level attributes
        for (int ci = 0; ci < snap.controllers.size() && ci < config.controllers.size(); ci++) {
            DynamicMappingConfig.ControllerConfig sctrl = snap.controllers.get(ci);
            DynamicMappingConfig.ControllerConfig lctrl = config.controllers.get(ci);
            if (!sctrl.id.equals(lctrl.id)) continue;
            sctrl.enabled = lctrl.enabled;
            sctrl.ip = lctrl.ip;
            sctrl.packetGapMicros = lctrl.packetGapMicros;
            sctrl.fullDmxFrame = lctrl.fullDmxFrame;
            sctrl.sendArtSync = lctrl.sendArtSync;
            sctrl.universeWireOffset = lctrl.universeWireOffset;
            for (int chi = 0; chi < sctrl.channels.size() && chi < lctrl.channels.size(); chi++) {
                DynamicMappingConfig.ChannelConfig sch = sctrl.channels.get(chi);
                DynamicMappingConfig.ChannelConfig lch = lctrl.channels.get(chi);
                if (sch.id.equals(lch.id)) {
                    sch.enabled = lch.enabled;
                }
            }
        }
    }

    /** Debounced structural rebuild — coalesces rapid edits. */
    public void scheduleStructuralRebuild() {
        synchronized (this) {
            if (pendingRebuild != null) {
                pendingRebuild.cancel(false);
            }
            pendingRebuild = debounceExecutor.schedule(this::applyStructuralRebuildNow,
                debounceMillis, TimeUnit.MILLISECONDS);
        }
    }

    /** Immediate structural rebuild: builds new model, hot-swaps into LX, rebuilds output. */
    public synchronized void applyStructuralRebuildNow() {
        if (pendingRebuild != null) {
            pendingRebuild.cancel(false);
            pendingRebuild = null;
        }
        final DynamicStripsModel newModel;
        synchronized (configLock) {
            newModel = DynamicStripsModel.build(showName, config);
        }
        stripGroups.ensureSize(newModel.getStrips().size());

        if (lx == null) {
            currentModel = newModel;
            if (output != null) {
                output.rebuildFromModel(newModel);
            }
            notifyStructureListeners();
            return;
        }

        Runnable applyOutput = () -> {
            currentModel = newModel;
            if (output != null) {
                output.rebuildFromModel(newModel);
            }
        };
        if (useImmediateSwapForTests) {
            lx.setModelImmediate(newModel, applyOutput);
        } else {
            lx.setModel(newModel, applyOutput);
        }
        notifyStructureListeners();
    }

    // ---- High-level mutation helpers ----

    /** Adds a controller pre-populated with 1 channel, 1 universe, and 1 default 60px strip. */
    public DynamicMappingConfig.ControllerConfig addController(String name, String ip) {
        DynamicMappingConfig.ControllerConfig ctrl = DynamicMappingConfig.createDefaultController(name, ip);
        ctrl.universeWireOffset = legacyOptions.defaultUniverseWireOffset;
        ctrl.fullDmxFrame = legacyOptions.fullDmxFrame;
        ctrl.packetGapMicros = legacyOptions.packetGapMicros;
        DynamicMappingConfig.ChannelConfig ch = DynamicMappingConfig.createDefaultChannel(1);
        DynamicMappingConfig.UniverseConfig u = DynamicMappingConfig.createDefaultUniverse(1);
        u.strips.add(DynamicMappingConfig.createDefaultStrip(0));
        ch.universes.add(u);
        ctrl.channels.add(ch);
        synchronized (configLock) {
            config.controllers.add(ctrl);
        }
        stripGroups.insertStripRow(stripGroups.stripCount());
        applyStructuralRebuildNow();
        return ctrl;
    }

    /** Adds a completely empty controller (no channels) — mainly for tests. */
    public DynamicMappingConfig.ControllerConfig addEmptyController(String name, String ip) {
        DynamicMappingConfig.ControllerConfig ctrl = DynamicMappingConfig.createDefaultController(name, ip);
        ctrl.universeWireOffset = legacyOptions.defaultUniverseWireOffset;
        ctrl.fullDmxFrame = legacyOptions.fullDmxFrame;
        ctrl.packetGapMicros = legacyOptions.packetGapMicros;
        synchronized (configLock) {
            config.controllers.add(ctrl);
        }
        applyStructuralRebuildNow();
        return ctrl;
    }

    public void removeController(String controllerId) {
        int stripBase;
        int stripCount;
        synchronized (configLock) {
            stripBase = stripBaseIndexForController(controllerId);
            stripCount = stripCountForController(controllerId);
            config.controllers.removeIf(c -> c.id.equals(controllerId));
        }
        if (stripCount > 0) {
            stripGroups.removeStripRange(stripBase, stripCount);
        }
        applyStructuralRebuildNow();
    }

    public DynamicMappingConfig.ChannelConfig addChannel(String controllerId, String name) {
        return addChannel(controllerId, name, false);
    }

    /**
     * Adds a channel. When withDefaultUniverse is true (UI behavior), the channel is
     * pre-populated with 1 universe (next available number) holding 1 default strip.
     */
    public DynamicMappingConfig.ChannelConfig addChannel(String controllerId, String name, boolean withDefaultUniverse) {
        DynamicMappingConfig.ChannelConfig ch;
        synchronized (configLock) {
            DynamicMappingConfig.ControllerConfig ctrl = findController(controllerId);
            if (ctrl == null) return null;
            int chNum = config.nextAvailableChannelNumber(ctrl);
            ch = DynamicMappingConfig.createDefaultChannel(chNum);
            if (name != null) ch.name = name;
            if (withDefaultUniverse) {
                DynamicMappingConfig.UniverseConfig u = DynamicMappingConfig.createDefaultUniverse(
                    config.nextAvailableUniverseNumber(ctrl));
                u.strips.add(DynamicMappingConfig.createDefaultStrip(0));
                ch.universes.add(u);
            }
            ctrl.channels.add(ch);
        }
        if (withDefaultUniverse) {
            int flatIndex = flatStripIndexForStrip(ch.universes.get(0), 0);
            stripGroups.insertStripRow(flatIndex);
        }
        applyStructuralRebuildNow();
        return ch;
    }

    public void removeChannel(String controllerId, String channelId) {
        int stripBase = stripBaseIndexForChannel(channelId);
        int stripCount = stripCountForChannel(channelId);
        synchronized (configLock) {
            DynamicMappingConfig.ControllerConfig ctrl = findController(controllerId);
            if (ctrl == null) return;
            ctrl.channels.removeIf(c -> c.id.equals(channelId));
        }
        if (stripCount > 0) {
            stripGroups.removeStripRange(stripBase, stripCount);
        }
        applyStructuralRebuildNow();
    }

    public DynamicMappingConfig.UniverseConfig addUniverse(String controllerId, String channelId) {
        DynamicMappingConfig.ControllerConfig ctrl = findController(controllerId);
        DynamicMappingConfig.ChannelConfig ch = findChannel(controllerId, channelId);
        if (ctrl == null || ch == null) return null;
        DynamicMappingConfig.UniverseConfig u;
        synchronized (configLock) {
            u = DynamicMappingConfig.createDefaultUniverse(config.nextAvailableUniverseNumber(ctrl));
            ch.universes.add(u);
            // start each new universe with one default strip, matching legacy default UX
            u.strips.add(DynamicMappingConfig.createDefaultStrip(0));
        }
        int flatIndex = flatStripIndexForStrip(u, 0);
        stripGroups.insertStripRow(flatIndex);
        applyStructuralRebuildNow();
        return u;
    }

    public void removeUniverse(String controllerId, String channelId, String universeId) {
        int stripBase = stripBaseIndexForUniverse(universeId);
        int stripCount = stripCountForUniverse(universeId);
        synchronized (configLock) {
            DynamicMappingConfig.ChannelConfig ch = findChannel(controllerId, channelId);
            if (ch == null) return;
            ch.universes.removeIf(u -> u.id.equals(universeId));
        }
        if (stripCount > 0) {
            stripGroups.removeStripRange(stripBase, stripCount);
        }
        applyStructuralRebuildNow();
    }

    /** Resizes a universe's strip list, adding default strips or removing from the end. */
    public void setUniverseStripCount(String universeId, int newCount) {
        DynamicMappingConfig.UniverseConfig u = findUniverse(universeId);
        if (u == null) return;
        synchronized (configLock) {
            while (u.strips.size() < newCount) {
                int flatIndex = flatStripIndexForStrip(u, u.strips.size());
                u.strips.add(DynamicMappingConfig.createDefaultStrip(flatIndex));
                stripGroups.insertStripRow(flatIndex);
            }
            while (u.strips.size() > newCount) {
                int last = u.strips.size() - 1;
                int flatIndex = flatStripIndexForStrip(u, last);
                u.strips.remove(last);
                stripGroups.removeStripRow(flatIndex);
            }
        }
        scheduleStructuralRebuild();
    }

    /** Inserts a new default strip after the given strip index within a universe (-1 = at start). */
    public DynamicMappingConfig.StripConfig insertStripAfter(String universeId, int stripInUniverseIndex) {
        DynamicMappingConfig.UniverseConfig u = findUniverse(universeId);
        if (u == null) return null;
        int insertAt = stripInUniverseIndex + 1;
        DynamicMappingConfig.StripConfig strip = DynamicMappingConfig.createDefaultStrip(0);
        synchronized (configLock) {
            u.strips.add(insertAt, strip);
        }
        int flatIndex = flatStripIndexForStrip(u, insertAt);
        stripGroups.insertStripRow(flatIndex);
        applyStructuralRebuildNow();
        return strip;
    }

    public void removeStrip(String universeId, int stripInUniverseIndex) {
        DynamicMappingConfig.UniverseConfig u = findUniverse(universeId);
        if (u == null) return;
        if (stripInUniverseIndex < 0 || stripInUniverseIndex >= u.strips.size()) return;
        int flatIndex = flatStripIndexForStrip(u, stripInUniverseIndex);
        synchronized (configLock) {
            u.strips.remove(stripInUniverseIndex);
        }
        stripGroups.removeStripRow(flatIndex);
        applyStructuralRebuildNow();
    }

    public void saveMappingToDisk() {
        synchronized (configLock) {
            config.save(mappingFile);
        }
    }

    public void saveGroupsToDisk() {
        stripGroups.saveToDisk();
    }

    // ---- lookup helpers ----

    public DynamicMappingConfig.ControllerConfig findController(String controllerId) {
        for (DynamicMappingConfig.ControllerConfig c : config.controllers) {
            if (c.id.equals(controllerId)) return c;
        }
        return null;
    }

    public DynamicMappingConfig.ChannelConfig findChannel(String controllerId, String channelId) {
        DynamicMappingConfig.ControllerConfig ctrl = findController(controllerId);
        if (ctrl == null) return null;
        for (DynamicMappingConfig.ChannelConfig ch : ctrl.channels) {
            if (ch.id.equals(channelId)) return ch;
        }
        return null;
    }

    public DynamicMappingConfig.UniverseConfig findUniverse(String universeId) {
        for (DynamicMappingConfig.UniverseRef ref : config.allUniverses()) {
            if (ref.universe.id.equals(universeId)) return ref.universe;
        }
        return null;
    }

    /** Global (flat) strip index of strip stripInUniverseIndex within the given universe. */
    private int flatStripIndexForStrip(DynamicMappingConfig.UniverseConfig u, int stripInUniverseIndex) {
        int index = 0;
        for (DynamicMappingConfig.UniverseRef ref : config.allUniverses()) {
            if (ref.universe == u) {
                return index + stripInUniverseIndex;
            }
            index += ref.universe.strips.size();
        }
        return index;
    }

    private int stripBaseIndexForController(String controllerId) {
        int index = 0;
        for (DynamicMappingConfig.ControllerConfig c : config.controllers) {
            if (c.id.equals(controllerId)) return index;
            for (DynamicMappingConfig.ChannelConfig ch : c.channels) {
                for (DynamicMappingConfig.UniverseConfig u : ch.universes) {
                    index += u.strips.size();
                }
            }
        }
        return index;
    }

    private int stripCountForController(String controllerId) {
        DynamicMappingConfig.ControllerConfig c = findController(controllerId);
        if (c == null) return 0;
        int n = 0;
        for (DynamicMappingConfig.ChannelConfig ch : c.channels) {
            for (DynamicMappingConfig.UniverseConfig u : ch.universes) {
                n += u.strips.size();
            }
        }
        return n;
    }

    private int stripBaseIndexForChannel(String channelId) {
        int index = 0;
        for (DynamicMappingConfig.ControllerConfig c : config.controllers) {
            for (DynamicMappingConfig.ChannelConfig ch : c.channels) {
                if (ch.id.equals(channelId)) return index;
                for (DynamicMappingConfig.UniverseConfig u : ch.universes) {
                    index += u.strips.size();
                }
            }
        }
        return index;
    }

    private int stripCountForChannel(String channelId) {
        for (DynamicMappingConfig.ControllerConfig c : config.controllers) {
            for (DynamicMappingConfig.ChannelConfig ch : c.channels) {
                if (ch.id.equals(channelId)) {
                    int n = 0;
                    for (DynamicMappingConfig.UniverseConfig u : ch.universes) {
                        n += u.strips.size();
                    }
                    return n;
                }
            }
        }
        return 0;
    }

    private int stripBaseIndexForUniverse(String universeId) {
        int index = 0;
        for (DynamicMappingConfig.UniverseRef ref : config.allUniverses()) {
            if (ref.universe.id.equals(universeId)) return index;
            index += ref.universe.strips.size();
        }
        return index;
    }

    private int stripCountForUniverse(String universeId) {
        DynamicMappingConfig.UniverseConfig u = findUniverse(universeId);
        return u != null ? u.strips.size() : 0;
    }
}
