package com.symmetrylabs.slstudio.dynamicmapping;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Hierarchical, Gson-serializable v2 dynamic mapping configuration:
 * PixLite/Controller > Channel > Universe > Strip.
 *
 * Also provides lossless import of v1 legacy mapping files
 * (stripCounts/strips flat arrays, as written by Cuddlefish/Mikey/Flash shows).
 */
public class DynamicMappingConfig {

    public int version = 2;
    public List<ControllerConfig> controllers = new ArrayList<>();

    public static class ControllerConfig {
        public String id = UUID.randomUUID().toString();
        public String name = "PixLite 1";
        public String ip = "192.168.1.50";
        public boolean enabled = true;
        public boolean collapsed = false;
        public int packetGapMicros = 50;
        public boolean fullDmxFrame = true;
        public boolean sendArtSync = false;
        /** Added to universeNumber before sending on the wire (clamped >= 0).
         *  -1 gives standard 0-based Art-Net wire universes (U1 → wire 0). */
        public int universeWireOffset = 0;
        public List<ChannelConfig> channels = new ArrayList<>();
    }

    public static class ChannelConfig {
        public String id = UUID.randomUUID().toString();
        public String name = "Ch 1";
        public int channelNumber = 1;
        public boolean enabled = true;
        public boolean collapsed = false;
        public List<UniverseConfig> universes = new ArrayList<>();
    }

    public static class UniverseConfig {
        public String id = UUID.randomUUID().toString();
        public int universeNumber = 1;
        public String label = "";
        public boolean enabled = true;
        public boolean rgbw = false;
        public boolean collapsed = false;
        public boolean autoSpan = true;
        public List<StripConfig> strips = new ArrayList<>();
    }

    public static class StripConfig {
        public String id = UUID.randomUUID().toString();
        public float tx = 0f, ty = 0f, tz = 0f;
        public float az = 90f, rx = 0f, ry = 0f;
        public int px = 60;
        public float d = 1f;
        public float cv = 0f;
        /** Wire meaning: true = swap R/G on wire (GRB); false = normal RGB on wire. */
        public boolean grb = false;
        public boolean circle = false;
        public float diameter = 24f;
        public boolean blackout = false;
    }

    /** Reference to one strip within the hierarchy. */
    public static class StripRef {
        public final int controllerIndex;
        public final int channelIndex;
        public final int universeIndex;
        public final int stripInUniverseIndex;
        public final int globalStripIndex;
        public final int flatUniverseIndex;
        public final ControllerConfig controller;
        public final ChannelConfig channel;
        public final UniverseConfig universe;
        public final StripConfig strip;

        public StripRef(int controllerIndex, int channelIndex, int universeIndex, int stripInUniverseIndex,
                        int globalStripIndex, int flatUniverseIndex,
                        ControllerConfig controller, ChannelConfig channel, UniverseConfig universe, StripConfig strip) {
            this.controllerIndex = controllerIndex;
            this.channelIndex = channelIndex;
            this.universeIndex = universeIndex;
            this.stripInUniverseIndex = stripInUniverseIndex;
            this.globalStripIndex = globalStripIndex;
            this.flatUniverseIndex = flatUniverseIndex;
            this.controller = controller;
            this.channel = channel;
            this.universe = universe;
            this.strip = strip;
        }
    }

    /** Reference to one universe within the hierarchy. */
    public static class UniverseRef {
        public final int controllerIndex;
        public final int channelIndex;
        public final int universeIndex;
        public final int flatUniverseIndex;
        public final ControllerConfig controller;
        public final ChannelConfig channel;
        public final UniverseConfig universe;

        public UniverseRef(int controllerIndex, int channelIndex, int universeIndex, int flatUniverseIndex,
                           ControllerConfig controller, ChannelConfig channel, UniverseConfig universe) {
            this.controllerIndex = controllerIndex;
            this.channelIndex = channelIndex;
            this.universeIndex = universeIndex;
            this.flatUniverseIndex = flatUniverseIndex;
            this.controller = controller;
            this.channel = channel;
            this.universe = universe;
        }
    }

    public List<StripRef> allStrips() {
        List<StripRef> out = new ArrayList<>();
        int globalStrip = 0;
        int flatUniverse = 0;
        for (int ci = 0; ci < controllers.size(); ci++) {
            ControllerConfig ctrl = controllers.get(ci);
            for (int chi = 0; chi < ctrl.channels.size(); chi++) {
                ChannelConfig ch = ctrl.channels.get(chi);
                for (int ui = 0; ui < ch.universes.size(); ui++) {
                    UniverseConfig u = ch.universes.get(ui);
                    for (int si = 0; si < u.strips.size(); si++) {
                        out.add(new StripRef(ci, chi, ui, si, globalStrip++, flatUniverse, ctrl, ch, u, u.strips.get(si)));
                    }
                    flatUniverse++;
                }
            }
        }
        return out;
    }

    public List<UniverseRef> allUniverses() {
        List<UniverseRef> out = new ArrayList<>();
        int flatUniverse = 0;
        for (int ci = 0; ci < controllers.size(); ci++) {
            ControllerConfig ctrl = controllers.get(ci);
            for (int chi = 0; chi < ctrl.channels.size(); chi++) {
                ChannelConfig ch = ctrl.channels.get(chi);
                for (int ui = 0; ui < ch.universes.size(); ui++) {
                    out.add(new UniverseRef(ci, chi, ui, flatUniverse++, ctrl, ch, ch.universes.get(ui)));
                }
            }
        }
        return out;
    }

    public int totalStripCount() {
        int n = 0;
        for (ControllerConfig c : controllers) {
            for (ChannelConfig ch : c.channels) {
                for (UniverseConfig u : ch.universes) {
                    n += u.strips.size();
                }
            }
        }
        return n;
    }

    public int totalUniverseCount() {
        int n = 0;
        for (ControllerConfig c : controllers) {
            for (ChannelConfig ch : c.channels) {
                n += ch.universes.size();
            }
        }
        return n;
    }

    public int totalPixelCount() {
        int n = 0;
        for (ControllerConfig c : controllers) {
            for (ChannelConfig ch : c.channels) {
                for (UniverseConfig u : ch.universes) {
                    for (StripConfig s : u.strips) {
                        n += Math.max(1, s.px);
                    }
                }
            }
        }
        return n;
    }

    /** Smallest positive universe number not explicitly claimed on this controller. */
    public int nextAvailableUniverseNumber(ControllerConfig ctrl) {
        java.util.Set<Integer> claimed = new java.util.HashSet<>();
        for (ChannelConfig ch : ctrl.channels) {
            for (UniverseConfig u : ch.universes) {
                claimed.add(u.universeNumber);
            }
        }
        int n = 1;
        while (claimed.contains(n)) n++;
        return n;
    }

    public int nextAvailableChannelNumber(ControllerConfig ctrl) {
        java.util.Set<Integer> used = new java.util.HashSet<>();
        for (ChannelConfig ch : ctrl.channels) {
            used.add(ch.channelNumber);
        }
        int n = 1;
        while (used.contains(n)) n++;
        return n;
    }

    /** Default IP for a new controller: same as last controller, or a sane default. */
    public String nextDefaultIp() {
        if (!controllers.isEmpty()) {
            return controllers.get(controllers.size() - 1).ip;
        }
        return "192.168.1.50";
    }

    public static DynamicMappingConfig createBlank() {
        return new DynamicMappingConfig();
    }

    public static ControllerConfig createDefaultController(String name, String ip) {
        ControllerConfig c = new ControllerConfig();
        c.name = name;
        c.ip = ip;
        return c;
    }

    public static ChannelConfig createDefaultChannel(int chNum) {
        ChannelConfig ch = new ChannelConfig();
        ch.channelNumber = chNum;
        ch.name = "Ch " + chNum;
        return ch;
    }

    public static UniverseConfig createDefaultUniverse(int universeNum) {
        UniverseConfig u = new UniverseConfig();
        u.universeNumber = universeNum;
        return u;
    }

    public static StripConfig createDefaultStrip(int indexHint) {
        StripConfig s = new StripConfig();
        s.tx = 24f * indexHint;
        return s;
    }

    /** Deep copy through JSON round-trip so snapshots are isolated from live edits. */
    public DynamicMappingConfig deepCopy() {
        Gson gson = new Gson();
        return gson.fromJson(gson.toJson(this), DynamicMappingConfig.class);
    }

    /** Options controlling how missing/v1-legacy mapping files are imported. */
    public static class LegacyOptions {
        public String defaultControllerName;
        public String defaultIp = "192.168.1.50";
        public int defaultUniverseCount = 64;
        /** true for Cuddlefish/Flash (v1 col[9]==0 meant GRB on wire, col[9]==1 meant RGB);
         *  false for Mikey (col[9]==1 meant GRB). */
        public boolean legacyGrbInverted = false;
        public boolean fullDmxFrame = true;
        public int packetGapMicros = 50;
        public boolean startBlank = false;
        public boolean defaultUniversesCollapsed = false;
        public int defaultUniverseWireOffset = 0;
    }

    public static DynamicMappingConfig load(File file, LegacyOptions opts) {
        if (!file.exists()) {
            if (opts.startBlank) {
                return createBlank();
            }
            DynamicMappingConfig config = new DynamicMappingConfig();
            ControllerConfig ctrl = createDefaultController(
                opts.defaultControllerName != null ? opts.defaultControllerName : "PixLite 1", opts.defaultIp);
            ctrl.fullDmxFrame = opts.fullDmxFrame;
            ctrl.packetGapMicros = opts.packetGapMicros;
            ctrl.universeWireOffset = opts.defaultUniverseWireOffset;
            ChannelConfig ch = createDefaultChannel(1);
            for (int u = 0; u < opts.defaultUniverseCount; u++) {
                UniverseConfig uni = createDefaultUniverse(u + 1);
                uni.collapsed = opts.defaultUniversesCollapsed;
                StripConfig strip = createDefaultStrip(u);
                strip.grb = opts.legacyGrbInverted;
                uni.strips.add(strip);
                ch.universes.add(uni);
            }
            ctrl.channels.add(ch);
            config.controllers.add(ctrl);
            return config;
        }

        JsonObject obj;
        try (FileReader reader = new FileReader(file)) {
            obj = new JsonParser().parse(reader).getAsJsonObject();
        } catch (Exception e) {
            System.err.println("DynamicMappingConfig: failed to parse " + file + ": " + e.getMessage());
            return createBlank();
        }

        if (obj.has("controllers")) {
            DynamicMappingConfig config;
            try (FileReader reader = new FileReader(file)) {
                config = new Gson().fromJson(reader, DynamicMappingConfig.class);
            } catch (Exception e) {
                System.err.println("DynamicMappingConfig: failed to read v2 " + file + ": " + e.getMessage());
                return createBlank();
            }
            if (config == null) {
                return createBlank();
            }
            sanitize(config);
            // older v2 files may lack universeWireOffset — apply the legacy default when absent
            if (opts.defaultUniverseWireOffset != 0 && obj.has("controllers")) {
                com.google.gson.JsonArray ctrlArr = obj.getAsJsonArray("controllers");
                for (int i = 0; i < config.controllers.size() && i < ctrlArr.size(); i++) {
                    com.google.gson.JsonElement el = ctrlArr.get(i);
                    if (el.isJsonObject() && !el.getAsJsonObject().has("universeWireOffset")) {
                        config.controllers.get(i).universeWireOffset = opts.defaultUniverseWireOffset;
                    }
                }
            }
            return config;
        }

        if (obj.has("stripCounts") && obj.has("strips")) {
            return loadV1(obj, opts);
        }

        System.err.println("DynamicMappingConfig: unrecognized mapping format in " + file);
        return createBlank();
    }

    private static void sanitize(DynamicMappingConfig config) {
        if (config.controllers == null) {
            config.controllers = new ArrayList<>();
        }
        for (ControllerConfig ctrl : config.controllers) {
            if (ctrl.id == null) ctrl.id = UUID.randomUUID().toString();
            if (ctrl.channels == null) ctrl.channels = new ArrayList<>();
            for (ChannelConfig ch : ctrl.channels) {
                if (ch.id == null) ch.id = UUID.randomUUID().toString();
                if (ch.universes == null) ch.universes = new ArrayList<>();
                for (UniverseConfig u : ch.universes) {
                    if (u.id == null) u.id = UUID.randomUUID().toString();
                    if (u.strips == null) u.strips = new ArrayList<>();
                    for (StripConfig s : u.strips) {
                        if (s.id == null) s.id = UUID.randomUUID().toString();
                        if (s.px < 1) s.px = 1;
                    }
                }
            }
        }
    }

    /** Lossless import of the v1 flat stripCounts/strips format. */
    private static DynamicMappingConfig loadV1(JsonObject obj, LegacyOptions opts) {
        int[] stripCounts = readIntArray(obj.getAsJsonArray("stripCounts"));
        float[][] rows = readFloatMatrix(obj.getAsJsonArray("strips"));
        String[] universeLabels = obj.has("universeLabels") ? readStringArray(obj.getAsJsonArray("universeLabels")) : new String[0];
        boolean[] universeRgbw = obj.has("universeRgbw") ? readBoolArray(obj.getAsJsonArray("universeRgbw")) : new boolean[0];
        boolean[] stripBlackout = obj.has("stripBlackout") ? readBoolArray(obj.getAsJsonArray("stripBlackout")) : new boolean[0];

        int totalStrips = 0;
        for (int c : stripCounts) totalStrips += c;

        // Clamp/trim per-universe counts so their sum matches strips.length exactly,
        // same logic as CuddlefishShow so no existing file ever breaks.
        if (rows.length != totalStrips) {
            System.out.println("DynamicMappingConfig: mapping has " + rows.length
                + " strips but counts sum to " + totalStrips + " — adjusting counts to match mapping");
            int loaded = rows.length;
            int assigned = 0;
            for (int u = 0; u < stripCounts.length; u++) {
                int give = Math.min(stripCounts[u], loaded - assigned);
                stripCounts[u] = Math.max(0, give);
                assigned += stripCounts[u];
                if (assigned >= loaded) {
                    for (int r = u + 1; r < stripCounts.length; r++) stripCounts[r] = 0;
                    break;
                }
            }
        }

        DynamicMappingConfig config = new DynamicMappingConfig();
        ControllerConfig ctrl = createDefaultController(
            opts.defaultControllerName != null ? opts.defaultControllerName : "PixLite 1", opts.defaultIp);
        ctrl.fullDmxFrame = opts.fullDmxFrame;
        ctrl.packetGapMicros = opts.packetGapMicros;
        ctrl.universeWireOffset = opts.defaultUniverseWireOffset;
        ChannelConfig ch = createDefaultChannel(1);

        int globalStrip = 0;
        for (int u = 0; u < stripCounts.length; u++) {
            UniverseConfig uni = createDefaultUniverse(u + 1);
            if (u < universeLabels.length && universeLabels[u] != null) {
                uni.label = universeLabels[u];
            }
            if (u < universeRgbw.length) {
                uni.rgbw = universeRgbw[u];
            }
            uni.collapsed = opts.defaultUniversesCollapsed;
            for (int s = 0; s < stripCounts[u]; s++) {
                if (globalStrip >= rows.length) break;
                StripConfig strip = parseV1Strip(rows[globalStrip], opts);
                if (globalStrip < stripBlackout.length) {
                    strip.blackout = stripBlackout[globalStrip];
                }
                uni.strips.add(strip);
                globalStrip++;
            }
            ch.universes.add(uni);
        }
        ctrl.channels.add(ch);
        config.controllers.add(ctrl);
        return config;
    }

    private static StripConfig parseV1Strip(float[] m, LegacyOptions opts) {
        StripConfig strip = new StripConfig();
        float az, rx, ry, d, cv, diameter;
        int px;
        boolean rawGrb, circle;
        if (m.length >= 12) {
            az = m[3]; rx = m[4]; ry = m[5]; px = (int) m[6]; d = m[7]; cv = m[8];
            rawGrb = m[9] > 0.5f;
            circle = m[10] > 0.5f;
            diameter = m[11];
        } else if (m.length >= 10) {
            az = m[3]; rx = m[4]; ry = m[5]; px = (int) m[6]; d = m[7]; cv = m[8];
            rawGrb = m[9] > 0.5f;
            circle = false;
            diameter = 24f;
        } else if (m.length == 9) {
            az = m[3]; rx = m[4]; ry = m[5]; px = (int) m[6]; d = m[7]; cv = m[8];
            rawGrb = false;
            circle = false;
            diameter = 24f;
        } else if (m.length == 8) {
            az = m[3]; rx = m[4]; ry = m[5]; px = (int) m[6]; d = m[7]; cv = 0f;
            rawGrb = false;
            circle = false;
            diameter = 24f;
        } else {
            az = m[3]; rx = 0f; ry = 0f; px = (int) m[4]; d = m[5]; cv = 0f;
            rawGrb = false;
            circle = false;
            diameter = 24f;
        }
        strip.tx = m[0];
        strip.ty = m[1];
        strip.tz = m[2];
        strip.az = az;
        strip.rx = rx;
        strip.ry = ry;
        strip.px = Math.max(1, px);
        strip.d = d;
        strip.cv = cv;
        strip.grb = opts.legacyGrbInverted ? !rawGrb : rawGrb;
        strip.circle = circle;
        strip.diameter = diameter;
        return strip;
    }

    private static int[] readIntArray(JsonArray arr) {
        int[] out = new int[arr.size()];
        for (int i = 0; i < out.length; i++) out[i] = arr.get(i).getAsInt();
        return out;
    }

    private static String[] readStringArray(JsonArray arr) {
        String[] out = new String[arr.size()];
        for (int i = 0; i < out.length; i++) {
            JsonElement el = arr.get(i);
            out[i] = el.isJsonNull() ? "" : el.getAsString();
        }
        return out;
    }

    private static boolean[] readBoolArray(JsonArray arr) {
        boolean[] out = new boolean[arr.size()];
        for (int i = 0; i < out.length; i++) {
            JsonElement el = arr.get(i);
            if (el.isJsonPrimitive()) {
                try {
                    out[i] = el.getAsBoolean();
                } catch (Exception e) {
                    out[i] = el.getAsFloat() > 0.5f;
                }
            }
        }
        return out;
    }

    private static float[][] readFloatMatrix(JsonArray arr) {
        float[][] out = new float[arr.size()][];
        for (int i = 0; i < out.length; i++) {
            JsonArray row = arr.get(i).getAsJsonArray();
            out[i] = new float[row.size()];
            for (int j = 0; j < row.size(); j++) {
                out[i][j] = row.get(j).getAsFloat();
            }
        }
        return out;
    }

    /** Atomic save: write to sibling .tmp then replace. */
    public void save(File file) {
        if (file.getParentFile() != null) {
            file.getParentFile().mkdirs();
        }
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try (Writer writer = new FileWriter(tmp)) {
            gson.toJson(this, writer);
        } catch (IOException e) {
            System.err.println("DynamicMappingConfig: failed to write " + tmp + ": " + e.getMessage());
            return;
        }
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e2) {
                System.err.println("DynamicMappingConfig: failed to replace " + file + ": " + e2.getMessage());
            }
        }
    }
}
