package com.symmetrylabs.slstudio.dynamicmapping;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.symmetrylabs.slstudio.ApplicationState;
import com.symmetrylabs.slstudio.component.GammaExpander;
import com.symmetrylabs.slstudio.logging.PatternErrorGuard;
import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.pattern.Sparkle;
import heronarts.lx.LX;
import heronarts.lx.LXChannel;
import heronarts.lx.PolyBuffer;
import heronarts.lx.color.LXColor;
import heronarts.lx.data.LXVersion;
import heronarts.lx.model.LXPoint;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileReader;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DynamicMappingTest {

    private static final int DATA_OFFSET = 18; // 12-byte ArtNet header + 6-byte ArtDMX header

    private final List<LX> lxToDispose = new ArrayList<>();

    @Before
    public void setUp() {
        ApplicationState.setProvider(new ApplicationState.DummyProvider());
    }

    @After
    public void tearDown() {
        for (LX lx : lxToDispose) {
            try { lx.dispose(); } catch (Exception ignored) {}
        }
        lxToDispose.clear();
    }

    // ---------- helpers ----------

    private static class Captured {
        final InetAddress address;
        final byte[] data;
        Captured(InetAddress address, byte[] data) {
            this.address = address;
            this.data = data;
        }
        int universe() {
            return (data[14] & 0xff) | ((data[15] & 0xff) << 8);
        }
        boolean isArtDmx() {
            return data.length > 9 && (data[8] & 0xff) == 0x00 && (data[9] & 0xff) == 0x50;
        }
    }

    private static class CaptureSender implements DynamicArtNetOutput.PacketSender {
        final List<Captured> packets = new ArrayList<>();
        @Override
        public void send(DatagramPacket packet) {
            byte[] copy = new byte[packet.getLength()];
            System.arraycopy(packet.getData(), packet.getOffset(), copy, 0, packet.getLength());
            synchronized (packets) {
                packets.add(new Captured(packet.getAddress(), copy));
            }
        }
        List<Captured> dmxPackets() {
            List<Captured> out = new ArrayList<>();
            synchronized (packets) {
                for (Captured c : packets) if (c.isArtDmx()) out.add(c);
            }
            return out;
        }
        List<Captured> dmxFor(InetAddress addr) {
            List<Captured> out = new ArrayList<>();
            for (Captured c : dmxPackets()) if (c.address.equals(addr)) out.add(c);
            return out;
        }
        void clear() {
            synchronized (packets) { packets.clear(); }
        }
    }

    private LX newLX(heronarts.lx.model.LXModel model) {
        LX lx = new LX(LXVersion.SLSTUDIO_ORIG, model);
        lxToDispose.add(lx);
        return lx;
    }

    /** Sends one frame of the given colors through the output; returns sender for inspection. */
    private void sendFrame(LX lx, DynamicArtNetOutput output, int[] colors) {
        output.framesPerSecond.setValue(0);
        output.gammaCorrection.setValue(0);
        output.brightness.setValue(1);
        PolyBuffer pbuf = new PolyBuffer(lx);
        int[] arr = (int[]) pbuf.getArray(PolyBuffer.Space.RGB8);
        for (int i = 0; i < arr.length && i < colors.length; i++) {
            arr[i] = colors[i];
        }
        pbuf.markModified(PolyBuffer.Space.RGB8);
        output.send(pbuf);
    }

    private static DynamicMappingConfig.LegacyOptions cuddlefishOpts() {
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.defaultControllerName = "Cuddlefish";
        opts.defaultIp = "192.168.1.50";
        opts.defaultUniverseCount = 96;
        opts.legacyGrbInverted = true;
        return opts;
    }

    private static DynamicMappingConfig.LegacyOptions mikeyOpts() {
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.defaultControllerName = "Mikey";
        opts.defaultIp = "192.168.1.50";
        opts.defaultUniverseCount = 64;
        opts.legacyGrbInverted = false;
        return opts;
    }

    private static DynamicMappingConfig.LegacyOptions flashOpts() {
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.defaultControllerName = "Flash";
        opts.defaultIp = "192.168.1.50";
        opts.defaultUniverseCount = 64;
        opts.legacyGrbInverted = true;
        opts.defaultUniversesCollapsed = true;
        return opts;
    }

    private static JsonObject readJson(File f) throws Exception {
        try (FileReader r = new FileReader(f)) {
            return new JsonParser().parse(r).getAsJsonObject();
        }
    }

    /** Builds a simple 1-controller config with given strip pixel counts on one universe. */
    private static DynamicMappingConfig simpleConfig(String ip, int universeNumber, int... stripPixels) {
        DynamicMappingConfig config = DynamicMappingConfig.createBlank();
        DynamicMappingConfig.ControllerConfig ctrl = DynamicMappingConfig.createDefaultController("Test", ip);
        ctrl.packetGapMicros = 0;
        ctrl.fullDmxFrame = false;
        DynamicMappingConfig.ChannelConfig ch = DynamicMappingConfig.createDefaultChannel(1);
        DynamicMappingConfig.UniverseConfig u = DynamicMappingConfig.createDefaultUniverse(universeNumber);
        for (int px : stripPixels) {
            DynamicMappingConfig.StripConfig s = DynamicMappingConfig.createDefaultStrip(0);
            s.px = px;
            u.strips.add(s);
        }
        ch.universes.add(u);
        ctrl.channels.add(ch);
        config.controllers.add(ctrl);
        return config;
    }

    // ---------- 1. Legacy imports ----------

    @Test
    public void testLegacyCuddlefishImport() throws Exception {
        File f = new File("data/cuddlefish-mapping.json");
        DynamicMappingConfig config = DynamicMappingConfig.load(f, cuddlefishOpts());
        Assert.assertEquals(96, config.totalUniverseCount());
        Assert.assertEquals(264, config.totalStripCount());

        JsonObject raw = readJson(f);
        JsonArray rows = raw.getAsJsonArray("strips");
        // GRB inversion: v2 grb must be inverted vs raw col9
        int checked = 0, mismatches = 0;
        int gi = 0;
        for (DynamicMappingConfig.StripRef ref : config.allStrips()) {
            JsonArray row = rows.get(gi++).getAsJsonArray();
            if (row.size() >= 10) {
                boolean rawGrb = row.get(9).getAsFloat() > 0.5f;
                if (ref.strip.grb == rawGrb) mismatches++;
                checked++;
            }
        }
        Assert.assertTrue("expected some 12-col strips", checked > 100);
        Assert.assertEquals("cuddlefish grb must be inverted", 0, mismatches);

        // total pixel count matches sum of raw px column
        int rawPixels = 0;
        for (int i = 0; i < rows.size(); i++) {
            rawPixels += (int) rows.get(i).getAsJsonArray().get(6).getAsFloat();
        }
        Assert.assertEquals(rawPixels, config.totalPixelCount());

        // model builds with contiguous indices
        DynamicStripsModel model = DynamicStripsModel.build("cf", config);
        Assert.assertEquals(rawPixels, model.size);
        for (int i = 0; i < model.points.length; i++) {
            Assert.assertEquals(i, model.points[i].index);
        }
        Assert.assertEquals(96, model.universeEntries.size());
    }

    @Test
    public void testLegacyMikeyImport() throws Exception {
        File f = new File("data/mikey-mapping.json");
        DynamicMappingConfig config = DynamicMappingConfig.load(f, mikeyOpts());
        Assert.assertEquals(64, config.totalUniverseCount());
        Assert.assertEquals(172, config.totalStripCount());

        JsonObject raw = readJson(f);
        JsonArray rows = raw.getAsJsonArray("strips");
        // mikey grb NOT inverted; rows are 9-wide so no grb column at all → all false
        int gi = 0;
        for (DynamicMappingConfig.StripRef ref : config.allStrips()) {
            JsonArray row = rows.get(gi++).getAsJsonArray();
            if (row.size() >= 10) {
                boolean rawGrb = row.get(9).getAsFloat() > 0.5f;
                Assert.assertEquals(rawGrb, ref.strip.grb);
            } else {
                Assert.assertFalse(ref.strip.grb);
            }
        }
        DynamicStripsModel model = DynamicStripsModel.build("mk", config);
        for (int i = 0; i < model.points.length; i++) {
            Assert.assertEquals(i, model.points[i].index);
        }
    }

    @Test
    public void testLegacyFlashImport() throws Exception {
        File f = new File("data/flash-mapping.json");
        DynamicMappingConfig config = DynamicMappingConfig.load(f, flashOpts());
        Assert.assertEquals(64, config.totalUniverseCount());
        Assert.assertEquals(563, config.totalStripCount());

        JsonObject raw = readJson(f);
        // rgbw flags
        if (raw.has("universeRgbw")) {
            JsonArray rgbw = raw.getAsJsonArray("universeRgbw");
            List<DynamicMappingConfig.UniverseRef> urefs = config.allUniverses();
            int rgbwCount = 0;
            for (int u = 0; u < rgbw.size() && u < urefs.size(); u++) {
                Assert.assertEquals(rgbw.get(u).getAsBoolean(), urefs.get(u).universe.rgbw);
                if (urefs.get(u).universe.rgbw) rgbwCount++;
            }
            Assert.assertTrue("flash should have some rgbw universes", rgbwCount > 0);
        }
        // blackout flags
        if (raw.has("stripBlackout")) {
            JsonArray blackout = raw.getAsJsonArray("stripBlackout");
            int gi = 0, blackoutCount = 0;
            for (DynamicMappingConfig.StripRef ref : config.allStrips()) {
                if (gi < blackout.size()) {
                    Assert.assertEquals(blackout.get(gi).getAsBoolean(), ref.strip.blackout);
                    if (ref.strip.blackout) blackoutCount++;
                }
                gi++;
            }
            Assert.assertTrue("flash should have some blacked-out strips", blackoutCount > 0);
        }
        // collapsed UX flag
        Assert.assertTrue(config.allUniverses().get(0).universe.collapsed);
    }

    // ---------- 2. v2 round-trip ----------

    @Test
    public void testV2RoundTrip() throws Exception {
        DynamicMappingConfig config = DynamicMappingConfig.createBlank();
        for (int c = 0; c < 2; c++) {
            DynamicMappingConfig.ControllerConfig ctrl =
                DynamicMappingConfig.createDefaultController("PixLite " + (c + 1), "10.0.0." + (c + 1));
            ctrl.packetGapMicros = 42 + c;
            ctrl.sendArtSync = (c == 1);
            ctrl.fullDmxFrame = (c == 0);
            for (int chi = 0; chi < 2; chi++) {
                DynamicMappingConfig.ChannelConfig ch = DynamicMappingConfig.createDefaultChannel(chi + 1);
                for (int u = 0; u < 2; u++) {
                    DynamicMappingConfig.UniverseConfig uni = DynamicMappingConfig.createDefaultUniverse(u + 1 + chi * 2);
                    uni.rgbw = (u == 1);
                    uni.label = "U" + u;
                    for (int s = 0; s < 3; s++) {
                        DynamicMappingConfig.StripConfig strip = DynamicMappingConfig.createDefaultStrip(s);
                        strip.px = 10 + s;
                        strip.grb = (s == 1);
                        strip.circle = (s == 2);
                        strip.cv = s * 0.5f;
                        strip.blackout = (s == 0 && u == 0);
                        strip.diameter = 30f + s;
                        strip.tx = s; strip.az = 45f + s;
                        uni.strips.add(strip);
                    }
                    ch.universes.add(uni);
                }
                ctrl.channels.add(ch);
            }
            config.controllers.add(ctrl);
        }

        File tmp = File.createTempFile("mapping-v2", ".json");
        tmp.deleteOnExit();
        config.save(tmp);
        Assert.assertTrue(tmp.exists());

        DynamicMappingConfig loaded = DynamicMappingConfig.load(tmp, new DynamicMappingConfig.LegacyOptions());
        Assert.assertEquals(2, loaded.controllers.size());
        Assert.assertEquals(config.totalStripCount(), loaded.totalStripCount());
        Assert.assertEquals(config.totalPixelCount(), loaded.totalPixelCount());
        for (int c = 0; c < 2; c++) {
            DynamicMappingConfig.ControllerConfig a = config.controllers.get(c);
            DynamicMappingConfig.ControllerConfig b = loaded.controllers.get(c);
            Assert.assertEquals(a.id, b.id);
            Assert.assertEquals(a.name, b.name);
            Assert.assertEquals(a.ip, b.ip);
            Assert.assertEquals(a.packetGapMicros, b.packetGapMicros);
            Assert.assertEquals(a.sendArtSync, b.sendArtSync);
            Assert.assertEquals(a.fullDmxFrame, b.fullDmxFrame);
        }
        List<DynamicMappingConfig.StripRef> as = config.allStrips();
        List<DynamicMappingConfig.StripRef> bs = loaded.allStrips();
        Assert.assertEquals(as.size(), bs.size());
        for (int i = 0; i < as.size(); i++) {
            DynamicMappingConfig.StripConfig x = as.get(i).strip, y = bs.get(i).strip;
            Assert.assertEquals(x.id, y.id);
            Assert.assertEquals(x.px, y.px);
            Assert.assertEquals(x.grb, y.grb);
            Assert.assertEquals(x.circle, y.circle);
            Assert.assertEquals(x.blackout, y.blackout);
            Assert.assertEquals(x.cv, y.cv, 0.0001f);
            Assert.assertEquals(x.diameter, y.diameter, 0.0001f);
            Assert.assertEquals(x.tx, y.tx, 0.0001f);
            Assert.assertEquals(x.az, y.az, 0.0001f);
        }
        // rgbw flags survive
        List<DynamicMappingConfig.UniverseRef> aus = config.allUniverses();
        List<DynamicMappingConfig.UniverseRef> bus = loaded.allUniverses();
        for (int i = 0; i < aus.size(); i++) {
            Assert.assertEquals(aus.get(i).universe.rgbw, bus.get(i).universe.rgbw);
            Assert.assertEquals(aus.get(i).universe.universeNumber, bus.get(i).universe.universeNumber);
        }
    }

    // ---------- 3. blank start + hot swap ----------

    @Test
    public void sparkleSurvivesStripAndControllerDeletion() {
        File dir = new File(System.getProperty("java.io.tmpdir"), "dm-sparkle-" + System.nanoTime());
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.startBlank = true;
        DynamicMappingController ctrl = new DynamicMappingController(
            "sparkle", new File(dir, "mapping.json"), new File(dir, "groups.json"), 12, opts);
        try {
            ctrl.useImmediateSwapForTests = true;
            ctrl.config.controllers.addAll(simpleConfig("127.0.0.1", 1, 60, 60).controllers);
            ctrl.config.controllers.addAll(simpleConfig("127.0.0.2", 2, 60).controllers);
            DynamicMappingConfig.UniverseConfig universe = ctrl.config.allUniverses().get(0).universe;
            universe.strips.get(1).tx = 100;
            ctrl.buildInitialModel();
            LX lx = newLX(ctrl.currentModel);
            ctrl.attachLx(lx);
            ctrl.output.setPacketSender(new CaptureSender());
            LXChannel channel = lx.engine.addChannel();
            channel.fader.setValue(1);
            Sparkle sparkle = new Sparkle(lx);
            sparkle.getParameter("Attack").setValue(1);
            sparkle.getParameter("Dens").setValue(1);
            channel.addPattern(sparkle);

            checkSparklePreview(lx, channel, sparkle, 180);
            ctrl.removeStrip(universe.id, 1);
            checkSparklePreview(lx, channel, sparkle, 120);
            ctrl.removeController(ctrl.config.controllers.get(1).id);
            checkSparklePreview(lx, channel, sparkle, 60);
            ctrl.removeStrip(universe.id, 0);
            checkSparklePreview(lx, channel, sparkle, 0);
            ctrl.insertStripAfter(universe.id, -1);
            checkSparklePreview(lx, channel, sparkle, 60);
        } finally {
            ctrl.dispose();
        }
    }

    private void checkSparklePreview(LX lx, LXChannel channel, Sparkle sparkle, int pixels) {
        for (int frame = 0; frame < 4; frame++) {
            channel.loop(50);
            lx.engine.run();
            Assert.assertFalse(PatternErrorGuard.isQuarantined(sparkle));
            int[] preview = (int[]) lx.engine.getUIPolyBufferNonThreadSafe().getArray(PolyBuffer.Space.SRGB8);
            Assert.assertEquals(pixels, preview.length);
            boolean lit = false;
            for (int color : preview) lit |= (color & 0xffffff) != 0;
            Assert.assertEquals(pixels > 0, lit);
        }
    }

    @Test
    public void testBlankStartHotSwap() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "dmtest-blank-" + System.nanoTime());
        dir.mkdirs();
        File mappingFile = new File(dir, "mapping.json");
        File groupsFile = new File(dir, "groups.json");

        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.startBlank = true;

        DynamicMappingController ctrl = new DynamicMappingController(
            "blanktest", mappingFile, groupsFile, 12, opts, 10000);
        ctrl.useImmediateSwapForTests = true;
        ctrl.buildInitialModel();
        Assert.assertEquals(0, ctrl.config.controllers.size());
        Assert.assertEquals(0, ctrl.currentModel.getStrips().size());
        Assert.assertEquals(0, ctrl.currentModel.size);

        LX lx = newLX(ctrl.currentModel);
        ctrl.attachLx(lx);
        CaptureSender capture = new CaptureSender();
        ctrl.output.setPacketSender(capture);
        GammaExpander.getInstance(lx).enabled.setValue(false);

        // dynamically add controller > channel > universe > strip
        DynamicMappingConfig.ControllerConfig c = ctrl.addEmptyController("Pix 1", "10.0.0.9");
        c.packetGapMicros = 0;
        c.fullDmxFrame = false;
        DynamicMappingConfig.ChannelConfig ch = ctrl.addChannel(c.id, "Ch 1");
        DynamicMappingConfig.UniverseConfig u = ctrl.addUniverse(c.id, ch.id);
        ctrl.applyStructuralRebuildNow();

        Assert.assertTrue(lx.model instanceof DynamicStripsModel);
        Assert.assertEquals(1, ((DynamicStripsModel) lx.model).getStrips().size());
        int initialPixels = lx.model.size;
        Assert.assertEquals(60, initialPixels); // default strip px

        // grow px live
        DynamicMappingConfig.StripConfig strip = u.strips.get(0);
        strip.px = 100;
        ctrl.applyStructuralRebuildNow();
        Assert.assertEquals(100, lx.model.size);

        // valid ArtNet packets flow immediately
        int[] colors = new int[100];
        for (int i = 0; i < colors.length; i++) colors[i] = 0xff000000 | 0x0000ff; // blue
        capture.clear();
        sendFrame(lx, ctrl.output, colors);
        List<Captured> pkts = capture.dmxPackets();
        Assert.assertEquals(1, pkts.size());
        Assert.assertEquals(InetAddress.getByName("10.0.0.9"), pkts.get(0).address);
        Assert.assertEquals(0x00, pkts.get(0).data[DATA_OFFSET] & 0xff);   // R
        Assert.assertEquals(0x00, pkts.get(0).data[DATA_OFFSET + 1] & 0xff); // G
        Assert.assertEquals(0xff, pkts.get(0).data[DATA_OFFSET + 2] & 0xff); // B

        ctrl.dispose();
    }

    // ---------- 4. ArtNet output verification ----------

    @Test
    public void testMultiControllerRouting() throws Exception {
        DynamicMappingConfig config = DynamicMappingConfig.createBlank();
        for (int c = 0; c < 2; c++) {
            DynamicMappingConfig partial = simpleConfig("10.0.0." + (c + 1), 1, 10);
            config.controllers.add(partial.controllers.get(0));
        }
        DynamicStripsModel model = DynamicStripsModel.build("t", config);
        LX lx = newLX(model);
        GammaExpander.getInstance(lx).enabled.setValue(false);
        DynamicArtNetOutput output = new DynamicArtNetOutput(lx);
        CaptureSender capture = new CaptureSender();
        output.setPacketSender(capture);
        output.rebuildFromModel(model);

        int[] colors = new int[model.size];
        for (int i = 0; i < colors.length; i++) colors[i] = 0xff000000 | 0xffffff;
        sendFrame(lx, output, colors);

        List<Captured> toA = capture.dmxFor(InetAddress.getByName("10.0.0.1"));
        List<Captured> toB = capture.dmxFor(InetAddress.getByName("10.0.0.2"));
        Assert.assertEquals(1, toA.size());
        Assert.assertEquals(1, toB.size());
        output.dispose();
    }

    @Test
    public void testGrbRgbByteOrderAndRgbw() throws Exception {
        // universe 1: RGB strip; universe 2: GRB strip; universe 3: RGBW strip
        DynamicMappingConfig config = DynamicMappingConfig.createBlank();
        DynamicMappingConfig.ControllerConfig ctrl = DynamicMappingConfig.createDefaultController("T", "10.0.0.7");
        ctrl.packetGapMicros = 0;
        ctrl.fullDmxFrame = false;
        DynamicMappingConfig.ChannelConfig ch = DynamicMappingConfig.createDefaultChannel(1);

        DynamicMappingConfig.UniverseConfig u1 = DynamicMappingConfig.createDefaultUniverse(1);
        DynamicMappingConfig.StripConfig rgb = DynamicMappingConfig.createDefaultStrip(0);
        rgb.px = 2; rgb.grb = false;
        u1.strips.add(rgb);

        DynamicMappingConfig.UniverseConfig u2 = DynamicMappingConfig.createDefaultUniverse(2);
        DynamicMappingConfig.StripConfig grb = DynamicMappingConfig.createDefaultStrip(1);
        grb.px = 2; grb.grb = true;
        u2.strips.add(grb);

        DynamicMappingConfig.UniverseConfig u3 = DynamicMappingConfig.createDefaultUniverse(3);
        u3.rgbw = true;
        DynamicMappingConfig.StripConfig rgbwStrip = DynamicMappingConfig.createDefaultStrip(2);
        rgbwStrip.px = 1;
        u3.strips.add(rgbwStrip);

        ch.universes.add(u1); ch.universes.add(u2); ch.universes.add(u3);
        ctrl.channels.add(ch);
        config.controllers.add(ctrl);

        DynamicStripsModel model = DynamicStripsModel.build("t", config);
        LX lx = newLX(model);
        GammaExpander.getInstance(lx).enabled.setValue(false);
        DynamicArtNetOutput output = new DynamicArtNetOutput(lx);
        CaptureSender capture = new CaptureSender();
        output.setPacketSender(capture);
        output.rebuildFromModel(model);

        int[] colors = new int[model.size];
        // strips in order: u1 rgb (px 0-1), u2 grb (px 2-3), u3 rgbw (px 4)
        colors[0] = 0xff000000 | 0xff0000; // pure red
        colors[1] = 0xff000000 | 0xff0000;
        colors[2] = 0xff000000 | 0xff0000;
        colors[3] = 0xff000000 | 0xff0000;
        colors[4] = 0xff000000 | 0xffffff; // white for rgbw
        sendFrame(lx, output, colors);

        Map<Integer, Captured> byUniverse = new HashMap<>();
        for (Captured c : capture.dmxPackets()) byUniverse.put(c.universe(), c);

        Captured rgbPkt = byUniverse.get(1);
        Assert.assertNotNull(rgbPkt);
        Assert.assertEquals(0xff, rgbPkt.data[DATA_OFFSET] & 0xff);     // R first
        Assert.assertEquals(0x00, rgbPkt.data[DATA_OFFSET + 1] & 0xff); // G
        Assert.assertEquals(0x00, rgbPkt.data[DATA_OFFSET + 2] & 0xff); // B

        Captured grbPkt = byUniverse.get(2);
        Assert.assertNotNull(grbPkt);
        Assert.assertEquals(0x00, grbPkt.data[DATA_OFFSET] & 0xff);     // G first (0)
        Assert.assertEquals(0xff, grbPkt.data[DATA_OFFSET + 1] & 0xff); // R second
        Assert.assertEquals(0x00, grbPkt.data[DATA_OFFSET + 2] & 0xff); // B

        Captured rgbwPkt = byUniverse.get(3);
        Assert.assertNotNull(rgbwPkt);
        Assert.assertEquals(0x00, rgbwPkt.data[DATA_OFFSET] & 0xff);
        Assert.assertEquals(0x00, rgbwPkt.data[DATA_OFFSET + 1] & 0xff);
        Assert.assertEquals(0x00, rgbwPkt.data[DATA_OFFSET + 2] & 0xff);
        Assert.assertEquals(0xff, rgbwPkt.data[DATA_OFFSET + 3] & 0xff); // W channel
        output.dispose();
    }

    @Test
    public void testBlackoutZerosWireOnly() throws Exception {
        DynamicMappingConfig config = simpleConfig("10.0.0.3", 1, 2, 2);
        // blackout the second strip
        DynamicMappingConfig.UniverseConfig u = config.controllers.get(0).channels.get(0).universes.get(0);
        u.strips.get(1).blackout = true;

        DynamicStripsModel model = DynamicStripsModel.build("t", config);
        LX lx = newLX(model);
        GammaExpander.getInstance(lx).enabled.setValue(false);
        DynamicArtNetOutput output = new DynamicArtNetOutput(lx);
        CaptureSender capture = new CaptureSender();
        output.setPacketSender(capture);
        output.rebuildFromModel(model);

        int[] colors = new int[model.size];
        for (int i = 0; i < colors.length; i++) colors[i] = 0xff000000 | 0xffffff;
        sendFrame(lx, output, colors);

        List<Captured> pkts = capture.dmxPackets();
        Assert.assertEquals(1, pkts.size());
        byte[] d = pkts.get(0).data;
        // strip 1 pixels 0-1: white
        for (int i = 0; i < 6; i++) {
            Assert.assertEquals("pixel 0-1 should be white, byte " + i, 0xff, d[DATA_OFFSET + i] & 0xff);
        }
        // strip 2 pixels 2-3: blacked out on wire
        for (int i = 6; i < 12; i++) {
            Assert.assertEquals("blacked-out strip byte " + i + " must be 0", 0x00, d[DATA_OFFSET + i] & 0xff);
        }
        output.dispose();
    }

    @Test
    public void testMuting() throws Exception {
        DynamicMappingConfig config = DynamicMappingConfig.createBlank();
        DynamicMappingConfig.ControllerConfig ctrl = DynamicMappingConfig.createDefaultController("T", "10.0.0.4");
        ctrl.packetGapMicros = 0;
        ctrl.fullDmxFrame = false;
        DynamicMappingConfig.ChannelConfig ch1 = DynamicMappingConfig.createDefaultChannel(1);
        DynamicMappingConfig.ChannelConfig ch2 = DynamicMappingConfig.createDefaultChannel(2);
        for (DynamicMappingConfig.ChannelConfig ch : new DynamicMappingConfig.ChannelConfig[]{ch1, ch2}) {
            DynamicMappingConfig.UniverseConfig u = DynamicMappingConfig.createDefaultUniverse(ch.channelNumber);
            DynamicMappingConfig.StripConfig s = DynamicMappingConfig.createDefaultStrip(0);
            s.px = 5;
            u.strips.add(s);
            ch.universes.add(u);
            ctrl.channels.add(ch);
        }
        config.controllers.add(ctrl);

        DynamicStripsModel model = DynamicStripsModel.build("t", config);
        LX lx = newLX(model);
        GammaExpander.getInstance(lx).enabled.setValue(false);
        DynamicArtNetOutput output = new DynamicArtNetOutput(lx);
        CaptureSender capture = new CaptureSender();
        output.setPacketSender(capture);
        output.rebuildFromModel(model);
        int[] colors = new int[model.size];
        for (int i = 0; i < colors.length; i++) colors[i] = 0xff000000 | 0xffffff;

        // baseline: both channels send
        sendFrame(lx, output, colors);
        Assert.assertEquals(2, capture.dmxPackets().size());

        // mute universe on ch1 via datagram enabled and rebuild
        output.getSnapshot().allPackets.get(0).datagram.enabled.setValue(false);
        capture.clear();
        sendFrame(lx, output, colors);
        Assert.assertEquals(1, capture.dmxPackets().size());

        // mute channel 2 in the model's snapshot config, rebuild
        model.configSnapshot.controllers.get(0).channels.get(1).enabled = false;
        output.getSnapshot().allPackets.get(0).datagram.enabled.setValue(true);
        output.rebuildFromModel(model);
        capture.clear();
        sendFrame(lx, output, colors);
        List<Captured> afterChMute = capture.dmxPackets();
        Assert.assertEquals(1, afterChMute.size());
        Assert.assertEquals(1, afterChMute.get(0).universe());

        // mute whole controller
        model.configSnapshot.controllers.get(0).enabled = false;
        output.rebuildFromModel(model);
        capture.clear();
        sendFrame(lx, output, colors);
        Assert.assertEquals(0, capture.dmxPackets().size());
        output.dispose();
    }

    @Test
    public void testAutoSpan() throws Exception {
        // 250 px in one universe → U1 (170) + overflow U2 (80)
        DynamicMappingConfig config = simpleConfig("10.0.0.6", 1, 250);
        DynamicStripsModel model = DynamicStripsModel.build("t", config);
        LX lx = newLX(model);
        GammaExpander.getInstance(lx).enabled.setValue(false);
        DynamicArtNetOutput output = new DynamicArtNetOutput(lx);
        CaptureSender capture = new CaptureSender();
        output.setPacketSender(capture);
        output.rebuildFromModel(model);

        int[] colors = new int[model.size];
        for (int i = 0; i < colors.length; i++) colors[i] = 0xff000000 | 0xffffff;
        sendFrame(lx, output, colors);

        Map<Integer, Captured> byUniverse = new HashMap<>();
        for (Captured c : capture.dmxPackets()) byUniverse.put(c.universe(), c);
        Assert.assertTrue("U1 expected", byUniverse.containsKey(1));
        Assert.assertTrue("overflow U2 expected", byUniverse.containsKey(2));
        // U1 has 170 rgb pixels = 510 bytes (even, no pad); data length field at [16,17]
        int lenU1 = ((byUniverse.get(1).data[16] & 0xff) << 8) | (byUniverse.get(1).data[17] & 0xff);
        Assert.assertEquals(510, lenU1);
        int lenU2 = ((byUniverse.get(2).data[16] & 0xff) << 8) | (byUniverse.get(2).data[17] & 0xff);
        Assert.assertEquals(240, lenU2); // 80 px * 3

        // now claim universe 2 explicitly → overflow must NOT be emitted there
        DynamicMappingConfig.UniverseConfig explicit2 = DynamicMappingConfig.createDefaultUniverse(2);
        DynamicMappingConfig.StripConfig es = DynamicMappingConfig.createDefaultStrip(0);
        es.px = 5;
        explicit2.strips.add(es);
        config.controllers.get(0).channels.get(0).universes.add(explicit2);

        DynamicStripsModel model2 = DynamicStripsModel.build("t2", config);
        output.rebuildFromModel(model2);
        capture.clear();
        int[] colors2 = new int[model2.size];
        for (int i = 0; i < colors2.length; i++) colors2[i] = 0xff000000 | 0xffffff;
        sendFrame(lx, output, colors2);

        int u1Count = 0, u2Count = 0;
        for (Captured c : capture.dmxPackets()) {
            if (c.universe() == 1) u1Count++;
            if (c.universe() == 2) u2Count++;
        }
        Assert.assertEquals(1, u1Count);
        Assert.assertEquals("U2 only from explicit universe, no auto-span collision", 1, u2Count);
        // the u1 packet should carry only 170 px since overflow was blocked
        for (Captured c : capture.dmxPackets()) {
            if (c.universe() == 1) {
                int len = ((c.data[16] & 0xff) << 8) | (c.data[17] & 0xff);
                Assert.assertEquals(510, len);
            }
        }
        // truncated flag on the first universe's packet
        boolean truncatedFound = false;
        for (DynamicArtNetOutput.UniversePacket pkt : output.getSnapshot().allPackets) {
            if (pkt.universeNumber == 1) truncatedFound = pkt.overflowTruncated;
        }
        Assert.assertTrue(truncatedFound);
        output.dispose();
    }

    // ---------- 5. group shifting ----------

    @Test
    public void testGroupShifting() {
        File f = new File(System.getProperty("java.io.tmpdir"), "dmtest-groups-" + System.nanoTime() + ".json");
        DynamicStripGroups groups = new DynamicStripGroups(12, f);
        groups.ensureSize(5);
        groups.setInGroup(2, 3, true);
        groups.setInGroup(4, 7, true);

        groups.insertStripRow(2);
        // original index 2 → now at index 3
        Assert.assertFalse(groups.isInGroup(2, 3));
        Assert.assertTrue(groups.isInGroup(3, 3));
        Assert.assertTrue(groups.isInGroup(5, 7));
        Assert.assertEquals(6, groups.stripCount());

        groups.removeStripRow(2);
        Assert.assertTrue(groups.isInGroup(2, 3));
        Assert.assertTrue(groups.isInGroup(4, 7));
        Assert.assertEquals(5, groups.stripCount());

        groups.removeStripRange(1, 2);
        // strips 0, [1,2 removed], old 3,4 → new 1,2. old idx4 group7 → new idx2
        Assert.assertEquals(3, groups.stripCount());
        Assert.assertTrue(groups.isInGroup(2, 7));

        // save/load round trip compatible with legacy format
        groups.saveToDisk();
        DynamicStripGroups loaded = new DynamicStripGroups(12, f);
        loaded.loadFromDisk();
        Assert.assertTrue(loaded.isInGroup(2, 7));

        // 14-group support
        DynamicStripGroups g14 = new DynamicStripGroups(14, null);
        g14.ensureSize(3);
        g14.setInGroup(1, 13, true);
        Assert.assertTrue(g14.isInGroup(1, 13));
        Assert.assertTrue(g14.isInAnyGroup(1));
        Assert.assertFalse(g14.isInAnyGroup(0));
    }

    // ---------- 6. live geometry ----------

    @Test
    public void testLiveGeometryUpdate() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "dmtest-geo-" + System.nanoTime());
        dir.mkdirs();
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.startBlank = true;
        DynamicMappingController ctrl = new DynamicMappingController(
            "geotest", new File(dir, "m.json"), new File(dir, "g.json"), 12, opts, 10000);
        ctrl.useImmediateSwapForTests = true;
        ctrl.buildInitialModel();
        LX lx = newLX(ctrl.currentModel);
        ctrl.attachLx(lx);

        DynamicMappingConfig.ControllerConfig c = ctrl.addEmptyController("P", "10.0.0.8");
        DynamicMappingConfig.ChannelConfig ch = ctrl.addChannel(c.id, "Ch 1");
        DynamicMappingConfig.UniverseConfig u = ctrl.addUniverse(c.id, ch.id);
        ctrl.applyStructuralRebuildNow();

        DynamicStripsModel model = (DynamicStripsModel) lx.model;
        int geoBefore = model.geometryVersion;
        float x0 = model.getStrips().get(0).getPoints().get(0).x;
        float cxBefore = model.cx;

        // move strip +100 in x
        DynamicMappingConfig.StripConfig strip = u.strips.get(0);
        strip.tx += 100f;
        final boolean[] geoNotified = {false};
        ctrl.addGeometryListener(() -> geoNotified[0] = true);
        ctrl.updateStripGeometry(0);

        Assert.assertSame("model must NOT be rebuilt", model, lx.model);
        Assert.assertTrue("geometryVersion must bump", model.geometryVersion > geoBefore);
        float x1 = model.getStrips().get(0).getPoints().get(0).x;
        Assert.assertEquals(100f, x1 - x0, 0.5f);
        Assert.assertNotEquals(cxBefore, model.cx);
        Assert.assertTrue(geoNotified[0]);
        // vectors refreshed
        Assert.assertEquals(x1, model.getVectorArray()[model.getStrips().get(0).getPoints().get(0).index].x, 0.001f);
        ctrl.dispose();
    }

    // ---------- 7. live patterns ----------

    @Test
    public void testLivePatterns() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "dmtest-pat-" + System.nanoTime());
        dir.mkdirs();
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.startBlank = true;
        DynamicMappingController ctrl = new DynamicMappingController(
            "pattest", new File(dir, "m.json"), new File(dir, "g.json"), 12, opts, 10000);
        ctrl.useImmediateSwapForTests = true;
        ctrl.buildInitialModel();
        LX lx = newLX(ctrl.currentModel);
        ctrl.attachLx(lx);
        ctrl.output.setPacketSender(packet -> { }); // Exercise output without sending to live controllers.

        DynamicMappingConfig.ControllerConfig c = ctrl.addEmptyController("P", "10.0.0.10");
        DynamicMappingConfig.ChannelConfig ch = ctrl.addChannel(c.id, "Ch 1");
        DynamicMappingConfig.UniverseConfig u = ctrl.addUniverse(c.id, ch.id);
        u.strips.get(0).px = 4;
        ctrl.applyStructuralRebuildNow();

        // add patterns to the default look's first channel
        LXChannel channel = lx.engine.looks.get(0).channels.get(0);
        DynamicUniverseSelector selector = new DynamicUniverseSelector(lx);
        DynamicStripIlluminator illuminator = new DynamicStripIlluminator(lx);
        channel.addPattern(selector);

        lx.engine.run();
        // whole universe white: 4 pixels lit
        int lit = 0;
        for (int col : selector.getColors()) {
            if ((col & 0xffffff) != 0) lit++;
        }
        Assert.assertEquals(4, lit);

        // single pixel mode: pixel 3 (1-based) → index 2
        selector.wholeUniverse.setValue(false);
        selector.pixel.setValue(3);
        lx.engine.run();
        int[] cols = selector.getColors();
        for (int i = 0; i < 4; i++) {
            boolean shouldBeLit = (i == 2);
            Assert.assertEquals("pixel " + i, shouldBeLit, (cols[i] & 0xffffff) != 0);
        }

        // grow strip live → selector tracks new size
        u.strips.get(0).px = 10;
        ctrl.applyStructuralRebuildNow();
        Assert.assertEquals(10, lx.model.size);
        selector.wholeUniverse.setValue(true);
        lx.engine.run();
        lit = 0;
        for (int col : selector.getColors()) {
            if ((col & 0xffffff) != 0) lit++;
        }
        Assert.assertEquals(10, lit);

        // illuminator on the live model
        channel.addPattern(illuminator);
        illuminator.stripIndex.setValue(0);
        illuminator.run(16);  // direct run after engine propagated the model
        lit = 0;
        for (int col : illuminator.getColors()) {
            if ((col & 0xffffff) != 0) lit++;
        }
        Assert.assertEquals(10, lit);

        // add a second strip + universe → universe selector tracks new universe count
        DynamicMappingConfig.UniverseConfig u2 = ctrl.addUniverse(c.id, ch.id);
        u2.strips.get(0).px = 3;
        ctrl.applyStructuralRebuildNow();
        Assert.assertEquals(2, ((DynamicStripsModel) lx.model).universeEntries.size());
        selector.universe.setValue(2);
        lx.engine.run();
        lit = 0;
        for (int col : selector.getColors()) {
            if ((col & 0xffffff) != 0) lit++;
        }
        Assert.assertEquals(3, lit);

        ctrl.dispose();
    }

    // ---------- groups filter effect ----------

    @Test
    public void testGroupStripFilterEffect() throws Exception {
        DynamicMappingConfig config = simpleConfig("10.0.0.11", 1, 3, 3);
        DynamicStripsModel model = DynamicStripsModel.build("t", config);
        LX lx = newLX(model);

        DynamicStripGroups groups = new DynamicStripGroups(12, null);
        groups.ensureSize(2);
        groups.setInGroup(0, 0, true); // strip 0 in group 1

        DynamicGroupStripFilter filter = new DynamicGroupStripFilter(lx, () -> groups);
        filter.groups[0].setValue(true);
        filter.setModel(model);

        int[] colors = filter.getColors();
        for (int i = 0; i < colors.length; i++) colors[i] = 0xff000000 | 0xffffff;
        filter.run(16, 1);

        // strip 0 (points 0-2) stays white, strip 1 (points 3-5) blacked
        for (int i = 0; i < 3; i++) {
            Assert.assertNotEquals("strip 0 pixel " + i + " stays lit", 0, colors[i] & 0xffffff);
        }
        for (int i = 3; i < 6; i++) {
            Assert.assertEquals("strip 1 pixel " + i + " blacked", 0, colors[i] & 0xffffff);
        }
    }

    // ---------- universe selector range preservation (.lxp restore) ----------

    @Test
    public void testUniverseSelectorPreservesValueAtConstruction() throws Exception {
        // 96-universe model via the real cuddlefish legacy file
        java.io.File f = new java.io.File("data/cuddlefish-mapping.json");
        DynamicMappingConfig config = DynamicMappingConfig.load(f, cuddlefishOpts());
        Assert.assertEquals(96, config.totalUniverseCount());
        DynamicStripsModel model = DynamicStripsModel.build("cf", config);
        LX lx = newLX(model);

        DynamicUniverseSelector selector = new DynamicUniverseSelector(lx);
        // simulate .lxp project load restoring a high universe value BEFORE first run()
        selector.universe.setValue(42);
        Assert.assertEquals("universe value must not be clamped at construction",
            42, selector.universe.getValuei());

        // pixel param should also accept high values immediately
        selector.pixel.setValue(60);
        Assert.assertEquals(60, selector.pixel.getValuei());
    }
}
