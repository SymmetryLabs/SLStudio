package com.symmetrylabs.slstudio.dynamicmapping;

import com.symmetrylabs.shows.Show;
import com.symmetrylabs.shows.ShowRegistry;
import com.symmetrylabs.shows.artnetcontroller.ArtNetControllerShow;
import com.symmetrylabs.shows.cuddlefish.CuddlefishShow;
import com.symmetrylabs.shows.flash.FlashShow;
import com.symmetrylabs.shows.mikey.MikeyShow;
import com.symmetrylabs.slstudio.ApplicationState;
import com.symmetrylabs.slstudio.component.GammaExpander;
import heronarts.lx.LX;
import heronarts.lx.LXChannel;
import heronarts.lx.PolyBuffer;
import heronarts.lx.data.LXVersion;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.net.DatagramPacket;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

public class DynamicShowsIntegrationTest {

    private final List<LX> lxToDispose = new ArrayList<>();
    private final List<DynamicMappingController> controllers = new ArrayList<>();

    @Before
    public void setUp() {
        ApplicationState.setProvider(new ApplicationState.DummyProvider());
    }

    @After
    public void tearDown() {
        for (DynamicMappingController c : controllers) {
            try { c.dispose(); } catch (Exception ignored) {}
        }
        controllers.clear();
        for (LX lx : lxToDispose) {
            try { lx.dispose(); } catch (Exception ignored) {}
        }
        lxToDispose.clear();
    }

    private LX newLX(heronarts.lx.model.LXModel model) {
        LX lx = new LX(LXVersion.SLSTUDIO_ORIG, model);
        lxToDispose.add(lx);
        return lx;
    }

    // ---------- 1. artnet controller blank show ----------

    @Test
    public void testArtNetControllerShowBlankStart() {
        Show show = ShowRegistry.getShow(ArtNetControllerShow.SHOW_NAME);
        Assert.assertNotNull(show);
        Assert.assertTrue(show instanceof ArtNetControllerShow);

        heronarts.lx.model.LXModel model = show.buildModel();
        Assert.assertTrue(model instanceof DynamicStripsModel);
        Assert.assertEquals("artnet controller", model.modelId);
        Assert.assertEquals(0, model.points.length);

        DynamicMappingController ctrl = ((ArtNetControllerShow) show).getController();
        controllers.add(ctrl);
        ctrl.useImmediateSwapForTests = true;

        LX lx = newLX(model);
        ctrl.attachLx(lx);
        final List<DatagramPacket> sent = new ArrayList<>();
        ctrl.output.setPacketSender(p -> {
            synchronized (sent) { sent.add(p); }
        });
        GammaExpander.getInstance(lx).enabled.setValue(false);

        // live-add a full hierarchy
        DynamicMappingConfig.ControllerConfig c = ctrl.addController("PixLite 1", "10.0.1.1");
        Assert.assertEquals(60, lx.model.size);  // default strip in default universe
        Assert.assertTrue(lx.model instanceof DynamicStripsModel);

        // add a channel with default universe + strip
        ctrl.addChannel(c.id, null, true);
        Assert.assertEquals(120, lx.model.size);

        // output produces packets addressed to 10.0.1.1
        ctrl.output.framesPerSecond.setValue(0);
        ctrl.output.gammaCorrection.setValue(0);
        PolyBuffer pbuf = new PolyBuffer(lx);
        int[] arr = (int[]) pbuf.getArray(PolyBuffer.Space.RGB8);
        for (int i = 0; i < arr.length; i++) arr[i] = 0xff000000 | 0xffffff;
        pbuf.markModified(PolyBuffer.Space.RGB8);
        ctrl.output.send(pbuf);

        boolean any = false;
        synchronized (sent) {
            for (DatagramPacket p : sent) {
                if (p.getAddress().getHostAddress().equals("10.0.1.1")) any = true;
            }
        }
        Assert.assertTrue("packets should flow to the new controller IP", any);
    }

    // ---------- 2. real shows build + hot-swap + compat patterns ----------

    private void verifyShowLifecycle(DynamicShowBaseTest show) throws Exception {
        heronarts.lx.model.LXModel model = show.buildModel();
        Assert.assertEquals(show.showName, model.modelId);
        Assert.assertTrue(model instanceof DynamicStripsModel);
        Assert.assertTrue(show.showName + " should have strips", model.size > 0);

        DynamicMappingController ctrl = show.getController();
        controllers.add(ctrl);
        ctrl.useImmediateSwapForTests = true;

        LX lx = newLX(model);
        ctrl.attachLx(lx);
        ctrl.output.setPacketSender(packet -> { }); // Exercise output without sending to live controllers.

        int originalSize = lx.model.size;

        // backward-compatible patterns/effects run before hot-swap
        LXChannel channel = lx.engine.looks.get(0).channels.get(0);
        heronarts.lx.LXPattern selector = show.makeUniverseSelector(lx);
        channel.addPattern(selector);
        heronarts.lx.LXPattern illum = show.makeStripIlluminator(lx);
        channel.addPattern(illum);
        heronarts.lx.LXEffect filter = show.makeGroupStripFilter(lx);
        channel.addEffect(filter);

        lx.engine.run();
        lx.engine.run();

        // hot-swap: grow first strip's px
        DynamicMappingConfig.StripRef firstStrip = ctrl.config.allStrips().get(0);
        int oldPx = firstStrip.strip.px;
        firstStrip.strip.px = oldPx + 5;
        ctrl.applyStructuralRebuildNow();
        Assert.assertEquals(originalSize + 5, lx.model.size);

        // patterns/effects still run cleanly after hot-swap
        lx.engine.run();
        lx.engine.run();

        // add a second controller live
        ctrl.addController("PixLite 2", "10.0.2.2");
        Assert.assertEquals(originalSize + 5 + 60, lx.model.size);
        lx.engine.run();
        lx.engine.run();

        // add a universe to first controller
        DynamicMappingConfig.ControllerConfig c0 = ctrl.config.controllers.get(0);
        DynamicMappingConfig.ChannelConfig ch0 = c0.channels.get(0);
        int beforeU = lx.model.size;
        ctrl.addUniverse(c0.id, ch0.id);
        Assert.assertEquals(beforeU + 60, lx.model.size);
        lx.engine.run();
    }

    /** Small adapter interface so the same lifecycle test covers all three shows. */
    private abstract class DynamicShowBaseTest {
        final DynamicShowBase delegate;
        final String showName;
        DynamicShowBaseTest(DynamicShowBase delegate, String showName) {
            this.delegate = delegate;
            this.showName = showName;
        }
        heronarts.lx.model.LXModel buildModel() { return delegate.buildModel(); }
        DynamicMappingController getController() { return delegate.getController(); }
        abstract heronarts.lx.LXPattern makeUniverseSelector(LX lx);
        abstract heronarts.lx.LXPattern makeStripIlluminator(LX lx);
        abstract heronarts.lx.LXEffect makeGroupStripFilter(LX lx);
    }

    @Test
    public void testCuddlefishShowLifecycle() throws Exception {
        verifyShowLifecycle(new DynamicShowBaseTest(new CuddlefishShow(), "cuddlefish") {
            @Override heronarts.lx.LXPattern makeUniverseSelector(LX lx) {
                return new com.symmetrylabs.shows.cuddlefish.UniverseSelectorCuddlefish(lx);
            }
            @Override heronarts.lx.LXPattern makeStripIlluminator(LX lx) {
                return new com.symmetrylabs.shows.cuddlefish.StripIlluminator(lx);
            }
            @Override heronarts.lx.LXEffect makeGroupStripFilter(LX lx) {
                return new com.symmetrylabs.shows.cuddlefish.GroupStripFilter(lx);
            }
        });
    }

    @Test
    public void testMikeyShowLifecycle() throws Exception {
        verifyShowLifecycle(new DynamicShowBaseTest(new MikeyShow(), "mikey") {
            @Override heronarts.lx.LXPattern makeUniverseSelector(LX lx) {
                return new com.symmetrylabs.shows.mikey.UniverseSelectorMikey(lx);
            }
            @Override heronarts.lx.LXPattern makeStripIlluminator(LX lx) {
                return new com.symmetrylabs.shows.mikey.StripIlluminator(lx);
            }
            @Override heronarts.lx.LXEffect makeGroupStripFilter(LX lx) {
                return new com.symmetrylabs.shows.mikey.GroupStripFilter(lx);
            }
        });
        // also verify the legacy UniverseSelector class name loads
        MikeyShow show = new MikeyShow();
        heronarts.lx.model.LXModel m = show.buildModel();
        controllers.add(show.getController());
        LX lx2 = newLX(m);
        com.symmetrylabs.shows.mikey.UniverseSelector legacy = new com.symmetrylabs.shows.mikey.UniverseSelector(lx2);
        Assert.assertNotNull(legacy);
    }

    @Test
    public void testFlashShowLifecycle() throws Exception {
        verifyShowLifecycle(new DynamicShowBaseTest(new FlashShow(), "flash") {
            @Override heronarts.lx.LXPattern makeUniverseSelector(LX lx) {
                return new com.symmetrylabs.shows.flash.UniverseSelectorFlash(lx);
            }
            @Override heronarts.lx.LXPattern makeStripIlluminator(LX lx) {
                return new com.symmetrylabs.shows.flash.StripIlluminator(lx);
            }
            @Override heronarts.lx.LXEffect makeGroupStripFilter(LX lx) {
                return new com.symmetrylabs.shows.flash.GroupStripFilter(lx);
            }
        });
    }

    // ---------- 3. configLock stress test ----------

    @Test
    public void testConcurrentMutationStress() throws Exception {
        java.io.File dir = new java.io.File(System.getProperty("java.io.tmpdir"), "dmstress-" + System.nanoTime());
        dir.mkdirs();
        DynamicMappingConfig.LegacyOptions opts = new DynamicMappingConfig.LegacyOptions();
        opts.startBlank = true;
        // NOTE: default debounce (small) so the debounce thread actually fires during mutation
        final DynamicMappingController ctrl = new DynamicMappingController(
            "stress", new java.io.File(dir, "m.json"), new java.io.File(dir, "g.json"), 12, opts, 5);
        controllers.add(ctrl);
        ctrl.buildInitialModel();
        LX lx = newLX(ctrl.currentModel);
        ctrl.attachLx(lx);

        final Exception[] failure = new Exception[1];
        Thread mutator = new Thread(() -> {
            try {
                for (int i = 0; i < 30; i++) {
                    DynamicMappingConfig.ControllerConfig c;
                    synchronized (ctrl.config) { /* no-op, just yield */ }
                    c = ctrl.addEmptyController("T" + i, "10.0.0." + (i + 1));
                    DynamicMappingConfig.ChannelConfig ch = ctrl.addChannel(c.id, null, true);
                    ctrl.addUniverse(c.id, ch.id);
                    if (i % 3 == 0) {
                        ctrl.removeController(c.id);
                    }
                }
            } catch (Exception e) {
                failure[0] = e;
            }
        });
        mutator.start();
        mutator.join(20000);
        Assert.assertFalse("mutator thread timed out", mutator.isAlive());
        if (failure[0] != null) {
            throw new AssertionError("concurrent mutation failed: " + failure[0], failure[0]);
        }
    }

    // ---------- 4. auto-spanned universe muting ----------

    @Test
    public void testAutoSpanMuteAllChunks() {
        DynamicMappingConfig config = DynamicMappingConfig.createBlank();
        DynamicMappingConfig.ControllerConfig c = DynamicMappingConfig.createDefaultController("T", "10.0.0.5");
        c.packetGapMicros = 0;
        c.fullDmxFrame = false;
        DynamicMappingConfig.ChannelConfig ch = DynamicMappingConfig.createDefaultChannel(1);
        DynamicMappingConfig.UniverseConfig u = DynamicMappingConfig.createDefaultUniverse(1);
        DynamicMappingConfig.StripConfig s = DynamicMappingConfig.createDefaultStrip(0);
        s.px = 250;  // auto-spans onto U2
        u.strips.add(s);
        ch.universes.add(u);
        c.channels.add(ch);
        config.controllers.add(c);

        DynamicStripsModel model = DynamicStripsModel.build("t", config);
        LX lx = newLX(model);
        GammaExpander.getInstance(lx).enabled.setValue(false);
        DynamicArtNetOutput output = new DynamicArtNetOutput(lx);
        final List<DatagramPacket> sent = new ArrayList<>();
        output.setPacketSender(p -> sent.add(p));
        output.rebuildFromModel(model);
        output.framesPerSecond.setValue(0);
        output.gammaCorrection.setValue(0);

        PolyBuffer pbuf = new PolyBuffer(lx);
        int[] arr = (int[]) pbuf.getArray(PolyBuffer.Space.RGB8);
        for (int i = 0; i < arr.length; i++) arr[i] = 0xff000000 | 0xffffff;
        pbuf.markModified(PolyBuffer.Space.RGB8);

        output.send(pbuf);
        Assert.assertEquals("U1 + overflow U2", 2, sent.size());

        // mute the universe — ALL chunks must stop
        output.setUniverseEnabled(u.id, false);
        sent.clear();
        output.send(pbuf);
        Assert.assertEquals("muted universe must not send any chunk", 0, sent.size());

        // re-enable
        output.setUniverseEnabled(u.id, true);
        sent.clear();
        output.send(pbuf);
        Assert.assertEquals(2, sent.size());
        output.dispose();
    }

    // ---------- 5. universeWireOffset wire-universe verification ----------

    private static int wireUniverseOf(DatagramPacket p) {
        byte[] d = p.getData();
        int off = p.getOffset();
        return (d[off + 14] & 0xff) | ((d[off + 15] & 0xff) << 8);
    }

    private void sendWhite(LX lx, DynamicArtNetOutput output) {
        output.framesPerSecond.setValue(0);
        output.gammaCorrection.setValue(0);
        PolyBuffer pbuf = new PolyBuffer(lx);
        int[] arr = (int[]) pbuf.getArray(PolyBuffer.Space.RGB8);
        for (int i = 0; i < arr.length; i++) arr[i] = 0xff000000 | 0xffffff;
        pbuf.markModified(PolyBuffer.Space.RGB8);
        output.send(pbuf);
    }

    @Test
    public void testArtNetControllerShowZeroBasedWireUniverses() {
        ArtNetControllerShow show = new ArtNetControllerShow();
        heronarts.lx.model.LXModel model = show.buildModel();
        DynamicMappingController ctrl = show.getController();
        controllers.add(ctrl);
        ctrl.useImmediateSwapForTests = true;
        LX lx = newLX(model);
        ctrl.attachLx(lx);
        final List<DatagramPacket> sent = new ArrayList<>();
        ctrl.output.setPacketSender(p -> {
            synchronized (sent) { sent.add(p); }
        });
        GammaExpander.getInstance(lx).enabled.setValue(false);

        DynamicMappingConfig.ControllerConfig c = ctrl.addController("PixLite 1", "10.0.5.5");
        // new controllers must inherit the show's wire offset, frame size, and pacing defaults
        Assert.assertEquals(-1, c.universeWireOffset);
        // controller comes with 1 channel, 1 universe (U1), 1 strip
        Assert.assertEquals(1, c.channels.get(0).universes.get(0).universeNumber);

        synchronized (sent) { sent.clear(); }
        sendWhite(lx, ctrl.output);
        boolean foundWire0 = false;
        synchronized (sent) {
            Assert.assertTrue(sent.size() > 0);
            for (DatagramPacket p : sent) {
                if (wireUniverseOf(p) == 0) foundWire0 = true;
            }
        }
        Assert.assertTrue("U1 must emit wire universe 0 (buf[14]==0, buf[15]==0)", foundWire0);

        // add a second universe — U2 → wire 1
        DynamicMappingConfig.UniverseConfig u2 = ctrl.addUniverse(c.id, c.channels.get(0).id);
        Assert.assertEquals(2, u2.universeNumber);
        synchronized (sent) { sent.clear(); }
        sendWhite(lx, ctrl.output);
        boolean foundWire0again = false, foundWire1 = false;
        synchronized (sent) {
            for (DatagramPacket p : sent) {
                int w = wireUniverseOf(p);
                if (w == 0) foundWire0again = true;
                if (w == 1) foundWire1 = true;
            }
        }
        Assert.assertTrue(foundWire0again);
        Assert.assertTrue("U2 must emit wire universe 1 (buf[14]==1, buf[15]==0)", foundWire1);
    }

    @Test
    public void testCuddlefishKeepsOneBasedWireUniverses() {
        CuddlefishShow show = new CuddlefishShow();
        heronarts.lx.model.LXModel model = show.buildModel();
        DynamicMappingController ctrl = show.getController();
        controllers.add(ctrl);
        ctrl.useImmediateSwapForTests = true;
        LX lx = newLX(model);
        ctrl.attachLx(lx);
        final List<DatagramPacket> sent = new ArrayList<>();
        ctrl.output.setPacketSender(p -> {
            synchronized (sent) { sent.add(p); }
        });
        GammaExpander.getInstance(lx).enabled.setValue(false);

        // cuddlefish controllers must use offset 0 — U1 stays wire universe 1
        Assert.assertEquals(0, ctrl.config.controllers.get(0).universeWireOffset);
        Assert.assertEquals(1, ctrl.config.allUniverses().get(0).universe.universeNumber);

        sendWhite(lx, ctrl.output);
        boolean foundWire1 = false, foundWire0 = false;
        synchronized (sent) {
            Assert.assertTrue(sent.size() > 0);
            for (DatagramPacket p : sent) {
                int w = wireUniverseOf(p);
                if (w == 1) foundWire1 = true;
                if (w == 0) foundWire0 = true;
            }
        }
        Assert.assertTrue("cuddlefish U1 must emit wire universe 1", foundWire1);
        Assert.assertFalse("cuddlefish must never emit wire universe 0", foundWire0);
    }
}
