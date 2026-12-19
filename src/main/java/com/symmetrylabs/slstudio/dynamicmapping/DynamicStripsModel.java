package com.symmetrylabs.slstudio.dynamicmapping;

import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.model.StripsModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.transform.LXTransform;

import java.util.ArrayList;
import java.util.List;

/**
 * A StripsModel built from a DynamicMappingConfig snapshot, with contiguous
 * point indices 0..size-1 and support for fast in-place geometry updates.
 */
public class DynamicStripsModel extends StripsModel<Strip> {

    /** Serializes point-id counter resets + strip construction across threads. */
    public static final Object MODEL_BUILD_LOCK = new Object();

    public final DynamicMappingConfig configSnapshot;

    public static class StripEntry {
        public final int globalStripIndex;
        public final Strip strip;
        public final DynamicMappingConfig.StripRef ref;

        public StripEntry(int globalStripIndex, Strip strip, DynamicMappingConfig.StripRef ref) {
            this.globalStripIndex = globalStripIndex;
            this.strip = strip;
            this.ref = ref;
        }
    }

    public static class UniverseEntry {
        public final DynamicMappingConfig.UniverseRef universeRef;
        /** Points in exact output order (strip order within the universe). */
        public final List<LXPoint> points;
        /** Model strip index for each strip of this universe (-1 if none). */
        public final int[] modelStripIndices;
        public final List<StripEntry> strips;

        public UniverseEntry(DynamicMappingConfig.UniverseRef universeRef, List<LXPoint> points,
                             int[] modelStripIndices, List<StripEntry> strips) {
            this.universeRef = universeRef;
            this.points = points;
            this.modelStripIndices = modelStripIndices;
            this.strips = strips;
        }
    }

    public final List<StripEntry> stripEntries;
    public final List<UniverseEntry> universeEntries;

    private DynamicStripsModel(String modelId, List<Strip> strips, DynamicMappingConfig configSnapshot,
                               List<StripEntry> stripEntries, List<UniverseEntry> universeEntries) {
        super(modelId, strips);
        this.configSnapshot = configSnapshot;
        this.stripEntries = stripEntries;
        this.universeEntries = universeEntries;
    }

    @Override
    protected boolean splitOverlappingBundles() {
        // Newly added controllers can share the same origin until the user positions them.
        return true;
    }

    public StripEntry getStripEntry(int globalStripIndex) {
        return (globalStripIndex >= 0 && globalStripIndex < stripEntries.size())
            ? stripEntries.get(globalStripIndex) : null;
    }

    public UniverseEntry getUniverseEntry(int flatUniverseIndex) {
        return (flatUniverseIndex >= 0 && flatUniverseIndex < universeEntries.size())
            ? universeEntries.get(flatUniverseIndex) : null;
    }

    public int findStripIndexById(String stripId) {
        for (StripEntry entry : stripEntries) {
            if (entry.ref.strip.id.equals(stripId)) {
                return entry.globalStripIndex;
            }
        }
        return -1;
    }

    /** Returns the model strip index for strip s (0-based) of flat universe u, or -1. */
    public int getModelStripIndex(int flatUniverseIndex, int stripInUniverseIndex) {
        UniverseEntry entry = getUniverseEntry(flatUniverseIndex);
        if (entry == null) return -1;
        return (stripInUniverseIndex >= 0 && stripInUniverseIndex < entry.modelStripIndices.length)
            ? entry.modelStripIndices[stripInUniverseIndex] : -1;
    }

    public static DynamicStripsModel build(String modelId, DynamicMappingConfig config) {
        DynamicMappingConfig snapshot = config.deepCopy();
        synchronized (MODEL_BUILD_LOCK) {
            LXPoint.resetIdCounter();
            List<Strip> strips = new ArrayList<>();
            List<StripEntry> stripEntries = new ArrayList<>();
            List<UniverseEntry> universeEntries = new ArrayList<>();

            List<DynamicMappingConfig.StripRef> allStrips = snapshot.allStrips();
            // Per-universe assembly
            int flatUniverseIndex = 0;
            java.util.Map<Integer, List<StripEntry>> entriesByUniverse = new java.util.HashMap<>();
            for (DynamicMappingConfig.StripRef ref : allStrips) {
                Strip strip = buildStrip(ref.strip, strips.size());
                strips.add(strip);
                StripEntry entry = new StripEntry(ref.globalStripIndex, strip, ref);
                stripEntries.add(entry);
                entriesByUniverse.computeIfAbsent(ref.flatUniverseIndex, k -> new ArrayList<>()).add(entry);
            }

            for (DynamicMappingConfig.UniverseRef uref : snapshot.allUniverses()) {
                List<StripEntry> uStrips = entriesByUniverse.getOrDefault(flatUniverseIndex, new ArrayList<>());
                List<LXPoint> uPoints = new ArrayList<>();
                int[] modelStripIndices = new int[uStrips.size()];
                for (int i = 0; i < uStrips.size(); i++) {
                    modelStripIndices[i] = uStrips.get(i).globalStripIndex;
                    uPoints.addAll(uStrips.get(i).strip.getPoints());
                }
                universeEntries.add(new UniverseEntry(uref, uPoints, modelStripIndices, uStrips));
                flatUniverseIndex++;
            }

            return new DynamicStripsModel(modelId, strips, snapshot, stripEntries, universeEntries);
        }
    }

    /** Builds one strip with exact Cuddlefish/Flash geometry math. */
    private static Strip buildStrip(DynamicMappingConfig.StripConfig cfg, int stripIndex) {
        float az = cfg.az > 180f ? cfg.az - 360f : cfg.az;
        float rx = cfg.rx > 180f ? cfg.rx - 360f : cfg.rx;
        float ry = cfg.ry > 180f ? cfg.ry - 360f : cfg.ry;
        float rotZRad = (float) Math.toRadians(-az);
        float rotXRad = (float) Math.toRadians(-rx);
        float rotYRad = (float) Math.toRadians(-ry);

        LXTransform transform = new LXTransform();
        transform.push();
        transform.translate(cfg.tx, cfg.ty, cfg.tz);
        transform.rotateX(rotXRad);
        transform.rotateY(rotYRad);
        transform.rotateZ(rotZRad);
        String stripId = String.valueOf(stripIndex + 1);
        int px = Math.max(1, cfg.px);
        Strip.Metrics metrics = new Strip.Metrics(px, cfg.d);
        metrics.grbSwap = cfg.grb;
        Strip strip = new Strip(stripId, metrics, transform);
        transform.pop();

        applyCurveAndCircle(strip, cfg);
        if (cfg.cv != 0f || cfg.circle) strip.update(false);
        return strip;
    }

    /** Recomputes curve/circle point positions in-place, matching CuddlefishShow exactly. */
    private static void applyCurveAndCircle(Strip strip, DynamicMappingConfig.StripConfig cfg) {
        if (cfg.cv == 0f && !cfg.circle) {
            return;
        }
        float az = cfg.az > 180f ? cfg.az - 360f : cfg.az;
        float rx = cfg.rx > 180f ? cfg.rx - 360f : cfg.rx;
        float ry = cfg.ry > 180f ? cfg.ry - 360f : cfg.ry;
        float rotZRad = (float) Math.toRadians(-az);
        float rotXRad = (float) Math.toRadians(-rx);
        float rotYRad = (float) Math.toRadians(-ry);

        List<LXPoint> pts = strip.getPoints();
        int n = pts.size();
        LXTransform ct = new LXTransform();
        ct.translate(cfg.tx, cfg.ty, cfg.tz);
        ct.rotateX(rotXRad);
        ct.rotateY(rotYRad);
        ct.rotateZ(rotZRad);
        float radius = cfg.diameter / 2f;
        for (int i = 0; i < n; i++) {
            float tParam = (n > 1) ? (float) i / (n - 1) : 0f;
            float bezier = 4f * cfg.cv * tParam * (1f - tParam);
            ct.push();
            if (cfg.circle) {
                float angle = (float) (2 * Math.PI * i / n);
                ct.translate(radius * (float) Math.cos(angle), radius * (float) Math.sin(angle), 0);
            } else {
                ct.translate(cfg.d * i, 0, bezier);
            }
            pts.get(i).update(ct.x(), ct.y(), ct.z());
            ct.pop();
        }
    }

    /**
     * Fast in-place geometry update of one strip: recomputes point positions,
     * refreshes model bounds/normals/vectors, bumps geometryVersion, and notifies
     * model listeners (e.g. UIGLPointCloud) — all without rebuilding the model.
     */
    public void updateStripGeometry(int globalStripIndex, DynamicMappingConfig.StripConfig cfg) {
        StripEntry entry = getStripEntry(globalStripIndex);
        if (entry == null) {
            return;
        }
        Strip strip = entry.strip;
        // Rebuild point positions in place: first recompute the straight-strip layout,
        // then apply curve/circle exactly as at build time.
        float az = cfg.az > 180f ? cfg.az - 360f : cfg.az;
        float rx = cfg.rx > 180f ? cfg.rx - 360f : cfg.rx;
        float ry = cfg.ry > 180f ? cfg.ry - 360f : cfg.ry;
        float rotZRad = (float) Math.toRadians(-az);
        float rotXRad = (float) Math.toRadians(-rx);
        float rotYRad = (float) Math.toRadians(-ry);

        List<LXPoint> pts = strip.getPoints();
        int n = pts.size();
        LXTransform t = new LXTransform();
        t.translate(cfg.tx, cfg.ty, cfg.tz);
        t.rotateX(rotXRad);
        t.rotateY(rotYRad);
        t.rotateZ(rotZRad);
        for (int i = 0; i < n; i++) {
            t.push();
            t.translate(cfg.d * i, 0, 0);
            pts.get(i).update(t.x(), t.y(), t.z());
            t.pop();
        }
        applyCurveAndCircle(strip, cfg);
        strip.update(false); // Refresh strip-local bounds before the parent publishes the new geometry.

        strip.metrics.grbSwap = cfg.grb;

        // Keep snapshot consistent
        DynamicMappingConfig.StripConfig snapCfg = entry.ref.strip;
        snapCfg.tx = cfg.tx; snapCfg.ty = cfg.ty; snapCfg.tz = cfg.tz;
        snapCfg.az = cfg.az; snapCfg.rx = cfg.rx; snapCfg.ry = cfg.ry;
        snapCfg.px = cfg.px; snapCfg.d = cfg.d; snapCfg.cv = cfg.cv;
        snapCfg.grb = cfg.grb; snapCfg.circle = cfg.circle;
        snapCfg.diameter = cfg.diameter; snapCfg.blackout = cfg.blackout;

        // Recompute bounds, renormalize, refresh vectors (bumps geometryVersion), bang listeners
        this.update(true, false);
    }
}
