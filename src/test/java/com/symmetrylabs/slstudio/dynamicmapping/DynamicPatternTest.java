package com.symmetrylabs.slstudio.dynamicmapping;

import com.symmetrylabs.LXClassLoader;
import com.symmetrylabs.shows.empirewall.EmpireWallStripLength;
import com.symmetrylabs.shows.empirewall.EmpireWallStripSelect;
import com.symmetrylabs.shows.empirewall.EmpireWallTextureLoop;
import com.symmetrylabs.shows.empirewall.EmpireWallVineModeler;
import com.symmetrylabs.shows.gospel.BarMask;
import com.symmetrylabs.shows.gospel.GospelModel;
import com.symmetrylabs.shows.gospel.StairsMask;
import com.symmetrylabs.shows.magicleap.PongGame;
import com.symmetrylabs.shows.magicleap.Snake;
import com.symmetrylabs.shows.penfoldswine.TriggerableCircle;
import com.symmetrylabs.shows.pilots.AllVerticals;
import com.symmetrylabs.shows.pilots.OneBigAngledPlane;
import com.symmetrylabs.shows.pilots.Peaks;
import com.symmetrylabs.shows.pilots.PilotsCartMacro;
import com.symmetrylabs.shows.pilots.PilotsLines;
import com.symmetrylabs.shows.pilots.PilotsModel;
import com.symmetrylabs.shows.pilots.PilotsPinwheels;
import com.symmetrylabs.shows.pilots.PilotsPrisms;
import com.symmetrylabs.shows.pilots.PilotsRoots;
import com.symmetrylabs.shows.pilots.PilotsTestCartSelector;
import com.symmetrylabs.shows.pilots.PilotsTestDatalineSelector;
import com.symmetrylabs.shows.pilots.PilotsTestDatalineStripSelector;
import com.symmetrylabs.shows.pilots.PulseCheck;
import com.symmetrylabs.shows.pilots.SplitColor;
import com.symmetrylabs.shows.pilots.Strobe;
import com.symmetrylabs.shows.pilots.StripStarfield;
import com.symmetrylabs.shows.streetlamp.SWave;
import com.symmetrylabs.shows.streetlamp.SquareSelector;
import com.symmetrylabs.shows.streetlamp.Twinkle;
import com.symmetrylabs.shows.streetlamp.Unichevron;
import com.symmetrylabs.shows.treeV2.TreeModel_v2;
import com.symmetrylabs.shows.vines.TestVinePattern;
import com.symmetrylabs.slstudio.ApplicationState;
import com.symmetrylabs.slstudio.effect.BoxBlur;
import com.symmetrylabs.slstudio.effect.CircleWipe;
import com.symmetrylabs.slstudio.effect.ColorGradient;
import com.symmetrylabs.slstudio.effect.MidiTrigger;
import com.symmetrylabs.slstudio.logging.PatternErrorGuard;
import com.symmetrylabs.slstudio.model.Strip;
import com.symmetrylabs.slstudio.pattern.Awaken;
import com.symmetrylabs.slstudio.pattern.Balance;
import com.symmetrylabs.slstudio.pattern.BassPod;
import com.symmetrylabs.slstudio.pattern.BouncyBalls;
import com.symmetrylabs.slstudio.pattern.CrossSections;
import com.symmetrylabs.slstudio.pattern.CubeEQ;
import com.symmetrylabs.slstudio.pattern.Diamonds;
import com.symmetrylabs.slstudio.pattern.Fourier;
import com.symmetrylabs.slstudio.pattern.HDWorms;
import com.symmetrylabs.slstudio.pattern.ImageProject;
import com.symmetrylabs.slstudio.pattern.Infect;
import com.symmetrylabs.slstudio.pattern.Lattice;
import com.symmetrylabs.slstudio.pattern.Lightning;
import com.symmetrylabs.slstudio.pattern.Metaballs;
import com.symmetrylabs.slstudio.pattern.MidiBoard;
import com.symmetrylabs.slstudio.pattern.MidiMusic;
import com.symmetrylabs.slstudio.pattern.Play;
import com.symmetrylabs.slstudio.pattern.PointIndex;
import com.symmetrylabs.slstudio.pattern.Pulley;
import com.symmetrylabs.slstudio.pattern.Raindrops;
import com.symmetrylabs.slstudio.pattern.Ripple;
import com.symmetrylabs.slstudio.pattern.SineSphere;
import com.symmetrylabs.slstudio.pattern.SoundRain;
import com.symmetrylabs.slstudio.pattern.SoundSpikes;
import com.symmetrylabs.slstudio.pattern.Sparkle;
import com.symmetrylabs.slstudio.pattern.Spiral;
import com.symmetrylabs.slstudio.pattern.SquareBinEQ;
import com.symmetrylabs.slstudio.pattern.Starlings;
import com.symmetrylabs.slstudio.pattern.StripBounce;
import com.symmetrylabs.slstudio.pattern.StripSelector;
import com.symmetrylabs.slstudio.pattern.Swim;
import com.symmetrylabs.slstudio.pattern.TimMetronome;
import com.symmetrylabs.slstudio.pattern.TimPinwheels;
import com.symmetrylabs.slstudio.pattern.TimPlanes;
import com.symmetrylabs.slstudio.pattern.TimeCodedSlideshow;
import com.symmetrylabs.slstudio.pattern.TopoTestPattern;
import com.symmetrylabs.slstudio.pattern.Traktor;
import com.symmetrylabs.slstudio.pattern.TraktorPlay;
import com.symmetrylabs.slstudio.pattern.TraktorPlayNeue;
import com.symmetrylabs.slstudio.pattern.Vortex;
import com.symmetrylabs.slstudio.pattern.Wasps;
import com.symmetrylabs.slstudio.pattern.explosions.Explosions;
import com.symmetrylabs.slstudio.pattern.raven.P3CubeMapPattern;
import com.symmetrylabs.slstudio.pattern.texture.TextureClouds;
import com.symmetrylabs.slstudio.pattern.tree.mapping.BranchSelectah;
import com.symmetrylabs.slstudio.pattern.tree.mapping.LimbSelectah;
import com.symmetrylabs.slstudio.ping.BlobViewer;
import com.symmetrylabs.slstudio.ping.FlockWave;
import com.symmetrylabs.slstudio.warp.BoxMask;
import com.symmetrylabs.slstudio.warp.BundleDirMask;
import com.symmetrylabs.slstudio.warp.Inversion;
import com.symmetrylabs.slstudio.warp.Kaleidoscope;
import com.symmetrylabs.slstudio.warp.Mirror;
import com.symmetrylabs.slstudio.warp.Noise;
import com.symmetrylabs.slstudio.warp.Radiant;
import com.symmetrylabs.slstudio.warp.Rotate;
import com.symmetrylabs.slstudio.warp.SwapAxis;
import com.symmetrylabs.util.DrawHelper;
import com.symmetrylabs.util.Utils;
import heronarts.lx.LX;
import heronarts.lx.LXChannel;
import heronarts.lx.LXPattern;
import heronarts.lx.PolyBuffer;
import heronarts.lx.audio.GraphicMeter;
import heronarts.lx.data.LXVersion;
import heronarts.lx.midi.MidiNoteOn;
import heronarts.lx.model.GridModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.modulator.LXModulator;
import heronarts.lx.modulator.SinLFO;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.parameter.NormalizedParameter;
import heronarts.lx.parameter.StringParameter;
import heronarts.lx.pattern.BouncingPattern;
import heronarts.lx.pattern.GraphicEqualizerPattern;
import heronarts.lx.pattern.IteratorTestPattern;
import heronarts.lx.pattern.LifePattern;
import heronarts.lx.pattern.SolidColorPattern;
import heronarts.lx.transform.LXVector;
import heronarts.lx.warp.LXWarp;
import heronarts.p3lx.P3LX;
import heronarts.p3lx.ui.UI;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import processing.core.PApplet;
import processing.core.PGraphics;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicIntegerArray;
import javax.imageio.ImageIO;

import static org.junit.Assert.*;

public class DynamicPatternTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private LX lx;

    @Before
    public void setUp() {
        ApplicationState.setProvider(new ApplicationState.DummyProvider());
        lx = new LX(LXVersion.SLSTUDIO_ORIG, layout());
    }

    @After
    public void dispose() {
        lx.dispose();
    }

    private static DynamicStripsModel layout(int... lengths) {
        DynamicMappingConfig config = DynamicMappingConfig.createBlank();
        DynamicMappingConfig.ControllerConfig controller = DynamicMappingConfig.createDefaultController("Test", "127.0.0.1");
        DynamicMappingConfig.ChannelConfig channel = DynamicMappingConfig.createDefaultChannel(1);
        DynamicMappingConfig.UniverseConfig universe = DynamicMappingConfig.createDefaultUniverse(1);
        for (int i = 0; i < lengths.length; i++) {
            DynamicMappingConfig.StripConfig strip = DynamicMappingConfig.createDefaultStrip(i);
            strip.px = lengths[i];
            strip.ty = 64;
            strip.tz = 10 * (i % 2);
            universe.strips.add(strip);
        }
        channel.universes.add(universe);
        controller.channels.add(channel);
        config.controllers.add(controller);
        return DynamicStripsModel.build("dynamic", config);
    }

    private void attach(LXPattern... patterns) {
        for (LXPattern pattern : patterns) {
            LXChannel channel = lx.engine.addChannel();
            channel.fader.setValue(1);
            channel.addPattern(pattern);
        }
    }

    private void frame(LXPattern... patterns) {
        lx.tempo.loop(50);
        for (LXPattern pattern : patterns) {
            pattern.getChannel().loop(50);
            assertSame(lx.model, pattern.getModel());
            assertEquals(lx.model.size, pattern.getColors().length);
            assertFalse(pattern.getLabel(), PatternErrorGuard.isQuarantined(pattern));
        }
    }

    private static boolean lit(int color) {
        return (color & 0xffffff) != 0 && (color >>> 24) != 0;
    }

    @Test
    public void selectorsClampAndReachNewPixels() {
        PointIndex point = new PointIndex(lx);
        StripSelector strip = new StripSelector(lx);
        SquareSelector square = new SquareSelector(lx);
        IteratorTestPattern iterator = new IteratorTestPattern(lx);
        attach(point, strip, square, iterator);
        CompoundParameter index = (CompoundParameter) point.getParameter("index");
        DiscreteParameter selected = (DiscreteParameter) strip.getParameter("strip");
        for (int[] lengths : new int[][] {{}, {32,32,32}, {13}, {49,64,32,52}, {60,24,50,63}, {1}, {}, {32,32,32}}) {
            lx.setModelImmediate(layout(lengths), null);
            for (int i = 0; i < 4; i++) frame(point, strip, square, iterator);
            assertTrue(Double.isFinite(selected.getNormalized()));
            assertEquals(Math.max(1, lengths.length), selected.getRange());
            assertEquals(Math.max(0, lx.model.size - 1), index.range.max, 0);
            if (lengths.length == 0) continue;
            assertTrue(lit(point.getColors()[(int) index.getValue()]));
            int last = lx.model.size - 1;
            index.setValue(last);
            selected.setValue(lengths.length - 1);
            square.getParameter(String.format("S%02d", last)).setValue(1);
            frame(point, strip, square, iterator);
            assertTrue(lit(point.getColors()[last]));
            assertTrue(lit(square.getColors()[last]));
            assertEquals(lengths[lengths.length - 1], Arrays.stream(strip.getColors()).filter(DynamicPatternTest::lit).count());
            if (last > 1) {
                int[] before = iterator.getColors().clone();
                for (int i = 0; i < 3; i++) frame(iterator);
                assertFalse(Arrays.equals(before, iterator.getColors()));
            }
        }
    }

    @Test
    public void animationsRecoverAfterEmptyAndRepartitionedMappings() {
        SineSphere spheres = new SineSphere(lx);
        TimPinwheels tim = new TimPinwheels(lx);
        PilotsPinwheels pilots = new PilotsPinwheels(lx);
        Twinkle twinkle = new Twinkle(lx);
        twinkle.getParameter("reup").setValue(50);
        tim.getParameter("Drez").setValue(0);
        pilots.getParameter("Drez").setValue(0);
        LXPattern[] patterns = {spheres, tim, pilots, twinkle, new SWave(lx), new StripStarfield<>(lx), new Unichevron(lx)};
        int modulators = spheres.modulators.size();
        attach(patterns);
        for (int[] lengths : new int[][] {{32,32,32}, {13}, {49,64,32,52}, {60,24,50,63}, {1}, {}, {32,32,32}}) {
            lx.setModelImmediate(layout(lengths), null);
            boolean[] seen = new boolean[patterns.length];
            for (int i = 0; i < 8; i++) {
                frame(patterns);
                for (int j = 0; j < patterns.length; j++) {
                    seen[j] |= Arrays.stream(patterns[j].getColors()).anyMatch(DynamicPatternTest::lit);
                }
            }
            assertEquals(modulators, spheres.modulators.size());
            if (lengths.length > 1) assertEquals(20, spheres.vibration_magnitude.getValue(), 1e-6);
            if (lengths.length > 1) {
                for (int j = 0; j < patterns.length; j++) assertTrue(patterns[j].getLabel(), seen[j]);
            }
        }
    }

    @Test
    public void starfieldUsesEachStripsCurrentLength() {
        StripStarfield<?> field = new StripStarfield<>(lx);
        attach(field);
        field.getParameter("release").setValue(50);
        field.getParameter("period").setValue(100);
        for (int[] lengths : new int[][] {{3, 7}, {8, 2}, {1}, {}, {4, 6}}) {
            DynamicStripsModel next = layout(lengths);
            lx.setModelImmediate(next, null);
            for (int i = 0; i < 8; i++) {
                field.getChannel().loop(105);
                for (Strip strip : next.getStrips()) {
                    assertEquals(1, Arrays.stream(strip.points).filter(p -> lit(field.getColors()[p.index])).count());
                }
            }
        }
    }

    @Test(timeout = 20000)
    public void topologyAndHeldTriggersFollowTheCurrentStrips() {
        AllVerticals<?> verticals = new AllVerticals<>(lx);
        PilotsLines<?> lines = new PilotsLines<>(lx);
        PilotsRoots<?> roots = new PilotsRoots<>(lx);
        PilotsPrisms<?> prisms = new PilotsPrisms<>(lx);
        Strobe<?> strobe = new Strobe<>(lx);
        TopoTestPattern<?> topo = new TopoTestPattern<>(lx);
        Lightning<?> lightning = new Lightning<>(lx);
        Lattice lattice = new Lattice(lx);
        Infect infect = new Infect(lx);
        LXPattern[] patterns = {verticals, lines, roots, prisms, strobe, topo, lightning, lattice, infect};
        attach(patterns);
        topo.getParameter("mode").setValue(3);
        DiscreteParameter bundle = (DiscreteParameter) topo.getParameter("bundle");
        lattice.getParameter("Trigger").setValue(1);
        infect.getParameter("Trigger").setValue(1);
        lightning.getParameter("trigger").setValue(1);
        for (int[] lengths : new int[][] {{}, {32,32,32}, {13}, {49,64,32,52}, {60,24,50,63}, {1}, {}, {32,32,32}}) {
            lx.setModelImmediate(layout(lengths), null);
            assertSame(bundle, topo.getParameter("bundle"));
            assertEquals(Math.max(1, lengths.length), bundle.getRange());
            topo.getCaption();
            bundle.setValue(Math.max(0, lengths.length - 1));
            // Neither a missing axis nor a missing graph may block the trigger handler.
            lines.getParameter("vert").setValue(0);
            lines.getParameter("ws").setValue(1);
            lines.getParameter("ws").setValue(0);
            lines.getParameter("vert").setValue(1);
            lines.getParameter("ws").setValue(1);
            roots.getParameter("trig1").setValue(1);
            roots.getParameter("trig1").setValue(0);
            prisms.getParameter("trigger").setValue(1);
            strobe.getParameter("trigger").setValue(1);
            for (int i = 0; i < 8; i++) frame(patterns);
            if (lx.model.size > 1) {
                assertTrue(Arrays.stream(verticals.getColors()).allMatch(DynamicPatternTest::lit));
                assertTrue(Arrays.stream(lines.getColors()).anyMatch(DynamicPatternTest::lit));
                assertTrue(Arrays.stream(lattice.getColors()).anyMatch(DynamicPatternTest::lit));
                assertTrue(Arrays.stream(infect.getColors()).anyMatch(DynamicPatternTest::lit));
                assertEquals(lengths[lengths.length - 1], Arrays.stream(topo.getColors()).filter(DynamicPatternTest::lit).count());
            }
            lines.getParameter("ws").setValue(0);
            prisms.getParameter("trigger").setValue(0);
            strobe.getParameter("trigger").setValue(0);
        }
    }

    @Test
    public void bundleMaskTracksDeletedAndReaddedStrips() {
        lx.setModelImmediate(layout(32, 32), null);
        AllVerticals<?> pattern = new AllVerticals<>(lx);
        attach(pattern);
        BundleDirMask<?> mask = new BundleDirMask<>(lx);
        mask.enabled.setValue(true);
        mask.getParameter("y").setValue(1);
        pattern.getChannel().addWarp(mask);
        for (int[] lengths : new int[][] {{8}, {}, {32, 48}}) {
            lx.setModelImmediate(layout(lengths), null);
            frame(pattern);
            assertFalse(Arrays.stream(pattern.getColors()).anyMatch(DynamicPatternTest::lit));
        }
        mask.getParameter("y").setValue(0);
        frame(pattern);
        assertTrue(Arrays.stream(pattern.getColors()).allMatch(DynamicPatternTest::lit));
    }

    @Test
    public void pointSpawnersHandleEmptySingletonAndFullyMaskedModels() {
        Awaken awaken = new Awaken(lx);
        Diamonds diamonds = new Diamonds(lx);
        Metaballs balls = new Metaballs(lx);
        Starlings birds = new Starlings(lx);
        Explosions explosions = new Explosions(lx);
        LXPattern[] patterns = {awaken, diamonds, balls, birds, explosions};
        diamonds.getParameter("reup").setValue(80);
        attach(patterns);
        for (int[] lengths : new int[][] {{}, {1}, {32,32,32}, {13}, {49,64,32,52}, {1}, {}, {32,32,32}}) {
            lx.setModelImmediate(layout(lengths), null);
            awaken.getParameter("trigger").setValue(0);
            awaken.getParameter("trigger").setValue(1);
            diamonds.getParameter("trigger").setValue(0);
            diamonds.getParameter("trigger").setValue(1);
            boolean[] seen = new boolean[patterns.length];
            for (int i = 0; i < 8; i++) {
                frame(patterns);
                for (int j = 0; j < patterns.length; j++) {
                    seen[j] |= Arrays.stream(patterns[j].getColors()).anyMatch(DynamicPatternTest::lit);
                }
            }
            if (lx.model.size > 0) {
                for (int j = 0; j < patterns.length; j++) assertTrue(patterns[j].getLabel(), seen[j]);
            }
        }
        int modCount = explosions.modulators.size();
        BundleDirMask<?> mask = new BundleDirMask<>(lx);
        mask.enabled.setValue(true);
        mask.getParameter("y").setValue(1);
        diamonds.getChannel().addWarp(mask);
        frame(diamonds);
        diamonds.getParameter("trigger").setValue(0);
        diamonds.getParameter("trigger").setValue(1);
        mask.enabled.setValue(false);
        lx.setModelImmediate(layout(32,32,32), null);
        for (int i = 0; i < 4; i++) frame(patterns);
        assertTrue(Arrays.stream(diamonds.getColors()).anyMatch(DynamicPatternTest::lit));
        assertEquals(modCount, explosions.modulators.size());
    }

    @Test
    public void starlingQueriesDoNotConsumeModelPointIndices() {
        lx.setModelImmediate(layout(32), null);
        Starlings birds = new Starlings(lx);
        attach(birds);
        int before = new LXPoint(0, 0).index;
        frame(birds);
        assertEquals(before + 1, new LXPoint(0, 0).index);
    }

    @Test
    public void controlRangesAndMotionSurviveAFlatOrEmptyLayout() {
        OneBigAngledPlane plane = new OneBigAngledPlane(lx);
        SplitColor split = new SplitColor(lx);
        Ripple ripple = new Ripple(lx);
        CrossSections sections = new CrossSections(lx);
        Balance balance = new Balance(lx);
        StripBounce bounce = new StripBounce(lx);
        Vortex vortex = new Vortex(lx);
        Play play = new Play(lx);
        play.getParameter("Wave").setValue(.35);
        bounce.getParameter("size").setValue(100);
        LXPattern[] patterns = {plane, split, ripple, sections, balance, bounce, vortex, play};
        attach(patterns);
        CompoundParameter center = (CompoundParameter) plane.getParameter("cx");
        CompoundParameter wavelength = (CompoundParameter) ripple.getParameter("wavel");
        lx.setModelImmediate(layout(32,32,32), null);
        assertEquals(lx.model.cx, center.getValue(), 1e-5);
        assertEquals(12, plane.getParameter("thick").getValue(), 0);
        center.setNormalized(.75);
        wavelength.setValue(19);
        for (LXModulator modulator : bounce.modulators) {
            if (modulator instanceof SinLFO) {
                ((SinLFO) modulator).setPeriod(1000);
            }
        }
        for (int[] lengths : new int[][] {{13}, {1}, {}, {49,64,32,52}, {32,32,32}}) {
            lx.setModelImmediate(layout(lengths), null);
            assertSame(center, plane.getParameter("cx"));
            assertEquals(lx.model.xMin + .75 * lx.model.xRange, center.getValue(), 1e-4);
            assertEquals(Math.min(19, lx.model.rRange), wavelength.getValue(), 1e-5);
            assertEquals(lx.model.yRange / 3, vortex.getParameter("v").getValue(), 1e-4);
            boolean moving = false;
            boolean balanceLit = false;
            boolean bounceLit = false;
            frame(patterns);
            int[] initial = sections.getColors().clone();
            for (int i = 0; i < 32; i++) {
                frame(patterns);
                moving |= !Arrays.equals(initial, sections.getColors());
                balanceLit |= Arrays.stream(balance.getColors()).anyMatch(DynamicPatternTest::lit);
                bounceLit |= Arrays.stream(bounce.getColors()).anyMatch(DynamicPatternTest::lit);
            }
            if (lengths.length > 1) {
                assertTrue(moving);
                assertTrue(balanceLit);
                assertTrue(bounceLit);
                assertTrue(Arrays.stream(split.getColors()).anyMatch(DynamicPatternTest::lit));
                assertTrue(Arrays.stream(ripple.getColors()).anyMatch(DynamicPatternTest::lit));
            }
        }
    }

    @Test(timeout = 20000)
    public void backgroundPatternsDiscardSupersededLayouts() throws Exception {
        String oldPath = Utils.sketchPath();
        try {
            Utils.setSketchPath(System.getProperty("user.dir"));
            HDWorms a = new HDWorms(lx);
            HDWorms b = new HDWorms(lx);
            b.getParameter("Spawn").setValue(.6);
            TextureClouds clouds = new TextureClouds(lx);
            LXPattern[] patterns = {a, b, clouds};
            attach(patterns);
            for (int[] lengths : new int[][] {{}, {1}, {13}, {32,32,32}, {2,55,39}, {49,64,32,52}, {}, {13}}) {
                lx.setModelImmediate(layout(48, 64, 31), null);
                frame(patterns);
                lx.setModelImmediate(layout(lengths), null);
                frame(patterns);
                if (lengths.length == 0) continue;
                for (LXPattern p : patterns) {
                    for (int retry = 0; retry < 1000 && !Arrays.stream(p.getColors()).anyMatch(DynamicPatternTest::lit); retry++) {
                        Thread.sleep(1);
                        frame(p);
                    }
                    assertTrue(p.getLabel(), Arrays.stream(p.getColors()).anyMatch(DynamicPatternTest::lit));
                }
                for (int i = 0; i < 6; i++) frame(patterns);
                for (Strip s : ((DynamicStripsModel) lx.model).getStrips()) {
                    assertNull(s.obj1);
                    assertNull(s.obj2);
                }
            }
        } finally {
            Utils.setSketchPath(oldPath);
        }
    }

    @Test
    public void queuedCubemapsOnlyPublishToTheirOriginalLayout() {
        PApplet applet = new PApplet() {
            @Override public String sketchPath() { return System.getProperty("user.dir"); }
            @Override public void colorMode(int mode, float x, float y, float z, float a) { }
            @Override public void registerMethod(String name, Object target) { }
            @Override public PGraphics createGraphics(int w, int h, String renderer) {
                PGraphics pg = new PGraphics();
                pg.setSize(w, h);
                pg.loadPixels();
                return pg;
            }
        };
        lx.dispose();
        lx = new P3LX(applet, layout()) {
            @Override protected UI buildUI() { return null; }
        };
        P3CubeMapPattern map = new P3CubeMapPattern((P3LX) lx, 64) {
            @Override public void run(double ms, PGraphics image) {
                Arrays.fill(image.pixels, 0xffff0000);
                Arrays.fill(image.pixels, 0, image.width * faceRes, 0xff00ff00);
            }
        };
        attach(map);
        frame(map);
        for (int size : new int[] {15, 5, 1, 0, 19}) {
            DynamicStripsModel next = size == 0 ? layout() : layout(size);
            lx.setModelImmediate(next, null);
            DrawHelper.runAll(); // leftover job from the previous layout
            frame(map);
            assertFalse(outputLit(map));
            if (size == 0) continue;
            DrawHelper.runAll();
            frame(map);
            assertEquals(size == 1 ? 0xffff0000 : 0xff00ff00, map.getColors()[0]);
            assertEquals(0xffff0000, map.getColors()[size - 1]);
            position(next, 0);
            map.resParam.setValue(64 + size);
            map.kernelSize.setValue(1);
            frame(map);
            DrawHelper.runAll();
            frame(map);
            assertEquals(next.cx, map.origin.x, 1e-4);
            assertEquals(next.xRange, map.bboxSize.x, 1e-4);
            assertTrue(Arrays.stream(map.getColors()).allMatch(c -> c == 0xffff0000));
        }
        map.getChannel().removePattern(map);
        DrawHelper.runAll();
    }

    @Test
    public void bakedFramesOnlyAddressTheirSourcePixels() throws Exception {
        BufferedImage frame = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        frame.setRGB(0, 0, 0xffff0000);
        frame.setRGB(1, 0, 0xff00ff00);
        File baked = temp.newFile("frame.png");
        ImageIO.write(frame, "png", baked);
        TimeCodedSlideshow slides = new TimeCodedSlideshow(lx);
        ((StringParameter) slides.getParameter("dir")).setValue(baked.getAbsolutePath());
        attach(slides);
        for (int count : new int[] {1, 5, 0, 2}) {
            lx.setModelImmediate(count == 0 ? layout() : layout(count), null);
            for (int i = 0; i < 4; i++) frame(slides);
            assertEquals(Math.min(count, 2), Arrays.stream(slides.getColors()).filter(DynamicPatternTest::lit).count());
            if (count > 0) assertEquals(0xffff0000, slides.getColors()[0]);
            if (count > 1) assertEquals(0xff00ff00, slides.getColors()[1]);
        }
    }

    @Test
    public void pickerOnlyOffersPatternsCompatibleWithTheCurrentShow() {
        List<Class<LXPattern>> dynamic = LXClassLoader.findPatterns(DynamicStripsModel.class);
        assertTrue(dynamic.contains(AllVerticals.class));
        assertTrue(dynamic.contains(Sparkle.class));
        for (Class<?> specialized : Arrays.asList(EmpireWallStripLength.class, EmpireWallStripSelect.class,
            EmpireWallTextureLoop.class, EmpireWallVineModeler.class, TestVinePattern.class,
            PilotsCartMacro.class, PilotsTestCartSelector.class, PilotsTestDatalineSelector.class,
            PilotsTestDatalineStripSelector.class, PulseCheck.class, BranchSelectah.class, LimbSelectah.class,
            BouncingPattern.class, GraphicEqualizerPattern.class, LifePattern.class, MidiBoard.class, SoundRain.class,
            SoundSpikes.class)) {
            assertFalse(specialized.getName(), dynamic.contains(specialized));
        }
        assertTrue(LXClassLoader.findPatterns(PilotsModel.class).contains(PilotsCartMacro.class));
        assertTrue(LXClassLoader.findPatterns(com.symmetrylabs.shows.empirewall.VineModel.class).contains(EmpireWallTextureLoop.class));
        assertTrue(LXClassLoader.findPatterns(com.symmetrylabs.shows.vines.VineModel.class).contains(TestVinePattern.class));
        assertTrue(LXClassLoader.findPatterns(TreeModel_v2.class).contains(LimbSelectah.class));
        List<Class<LXPattern>> grid = LXClassLoader.findPatterns(GridModel.class);
        assertTrue(grid.contains(BouncingPattern.class));
        assertTrue(grid.contains(GraphicEqualizerPattern.class));
        for (Class<?> mask : Arrays.asList(BarMask.class, StairsMask.class)) {
            assertFalse(LXClassLoader.findEffects(DynamicStripsModel.class).contains(mask));
            assertTrue(LXClassLoader.findEffects(GospelModel.class).contains(mask));
        }
    }

    @Test
    public void pointBatchesCoverSmallAndUnevenModelsExactlyOnce() {
        for (int count : new int[] {0, 1, 13, 63, 64, 65, 96, 128, 197}) {
            DynamicStripsModel next = count == 0 ? layout() : layout(count);
            AtomicIntegerArray visits = new AtomicIntegerArray(count);
            next.forEachPoint((start, end) -> {
                for (int i = start; i < end; i++) visits.incrementAndGet(i);
            });
            for (int i = 0; i < count; i++) assertEquals("LED " + i + " of " + count, 1, visits.get(i));
        }
    }

    @Test
    public void projectionsAndEqRecoverFromCollapsedAxes() throws Exception {
        BufferedImage image = new BufferedImage(3, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xffff0000);
        image.setRGB(1, 0, 0xff00ff00);
        image.setRGB(2, 0, 0xff0000ff);
        File file = temp.newFile("gradient.png");
        ImageIO.write(image, "png", file);
        ImageProject projection = new ImageProject(lx);
        ((StringParameter) projection.getParameter("file")).setValue(file.getAbsolutePath());
        SquareBinEQ bins = new SquareBinEQ(lx);
        CubeEQ eq = new CubeEQ(lx);
        Swim swim = new Swim(lx);
        swim.getParameter("Crazy").setValue(0);
        attach(projection, bins, eq, swim);
        for (int[] lengths : new int[][] {{}, {13}, {1}, {10,10}, {}, {13}, {33,33}}) {
            lx.setModelImmediate(layout(lengths), null);
            boolean swimLit = false;
            for (int i = 0; i < 8; i++) {
                frame(projection, bins, eq, swim);
                swimLit |= Arrays.stream(swim.getColors()).anyMatch(DynamicPatternTest::lit);
            }
            if (lengths.length == 1) {
                assertTrue(Arrays.stream(projection.getColors()).allMatch(color -> color == 0xff00ff00));
                if (lengths[0] > 1) assertTrue(swimLit);
            } else if (lengths.length == 2) {
                int last = lx.model.size - 1;
                assertEquals(0xff0000ff, projection.getColors()[last]);
                assertTrue(lit(bins.getColors()[last]));
                assertTrue(Arrays.stream(bins.getColors(), lengths[0], lx.model.size).distinct().count() > 1);
            }
        }
    }

    @Test(timeout = 20000)
    public void geometryEditsRefreshBoundsAndRebuildHeldLinesWithoutReplacingTheModel() {
        DynamicStripsModel next = layout(16);
        lx.setModelImmediate(next, null);
        AllVerticals<?> verticals = new AllVerticals<>(lx);
        PilotsLines<?> lines = new PilotsLines<>(lx);
        OneBigAngledPlane plane = new OneBigAngledPlane(lx);
        attach(verticals, lines, plane);
        lines.getParameter("vert").setValue(0);
        lines.getParameter("ws").setValue(1);
        frame(verticals, lines, plane);
        assertTrue(Arrays.stream(verticals.getColors()).allMatch(DynamicPatternTest::lit));
        DynamicMappingConfig.StripConfig strip = next.getStripEntry(0).ref.strip;
        for (int az : new int[] {0, 45, 90, 0}) {
            strip.tx += 100;
            strip.az = az;
            next.updateStripGeometry(0, strip);
            for (int i = 0; i < 8; i++) frame(verticals, lines, plane);
            assertSame(next, lx.model);
            assertEquals(next.cx, next.getStripByIndex(0).cx, 1e-4);
            assertEquals(next.points[15].x, next.pointsXYZ[45], 1e-4);
            assertEquals(next.cx, plane.getParameter("cx").getValue(), 1e-4);
            assertEquals(az == 45, next.getTopology() == null);
            assertEquals(az == 90 ? 16 : 0, Arrays.stream(verticals.getColors()).filter(DynamicPatternTest::lit).count());
            assertEquals(az == 0, Arrays.stream(lines.getColors()).anyMatch(DynamicPatternTest::lit));
        }
    }

    @Test
    public void overlappingControllerDefaultsKeepAllVerticalPixels() {
        AllVerticals<?> verticals = new AllVerticals<>(lx);
        attach(verticals);
        for (int[] lengths : new int[][] {{60,60,60,60,60,24}, {60,31}, {15}, {32,32,32,32,32}}) {
            DynamicStripsModel next = layout(lengths);
            for (int i = 0; i < lengths.length; i++) {
                DynamicMappingConfig.StripConfig strip = next.getStripEntry(i).ref.strip;
                strip.tx = strip.tz = 0;
                next.updateStripGeometry(i, strip);
            }
            lx.setModelImmediate(next, null);
            frame(verticals);
            assertNotNull(next.getTopology());
            assertTrue(Arrays.stream(verticals.getColors()).allMatch(DynamicPatternTest::lit));
        }
    }

    @Test
    public void warpCentersFollowMovedStripsThroughAPatternMask() {
        for (LXWarp warp : new LXWarp[] {new Rotate(lx), new Mirror(lx), new Inversion(lx),
                new Radiant(lx), new Kaleidoscope(lx)}) {
            lx.setModelImmediate(layout(), null);
            SolidColorPattern solid = new SolidColorPattern(lx);
            attach(solid);
            LXChannel channel = solid.getChannel();
            channel.addWarp(warp);
            if (warp instanceof Rotate) warp.getParameter("angle").setValue(Math.PI);
            if (warp instanceof Mirror) warp.getParameter("y").setValue(1);
            BoxMask mask = new BoxMask(lx);
            channel.addPatternWarp(solid, mask);
            warp.enabled.setValue(true);
            mask.enabled.setValue(true);
            frame(solid);
            for (int count : new int[] {13, 1, 0, 25}) {
                DynamicStripsModel next = count == 0 ? layout() : layout(count);
                lx.setModelImmediate(next, null);
                frame(solid);
                int[] before = ((int[]) channel.getPolyBuffer().getArray(PolyBuffer.Space.SRGB8)).clone();
                assertEquals(warp.getLabel(), count > 0, outputLit(solid));
                if (count == 0) continue;
                position(next, 90);
                frame(solid);
                assertEquals(next.cy, warp.getParameter("cy").getValue(), 1e-4);
                assertEquals(next.cz, warp.getParameter("cz").getValue(), 1e-4);
                if (warp instanceof Inversion || warp instanceof Radiant) {
                    assertEquals(Math.max(1, (count - 1) * .25), warp.getParameter("Radius").getValue(), 1e-4);
                }
                assertArrayEquals(warp.getLabel(), before, (int[]) channel.getPolyBuffer().getArray(PolyBuffer.Space.SRGB8));
                assertFalse(PatternErrorGuard.isQuarantined(mask));
            }
        }
    }

    @Test
    public void zeroNoisePassesThroughRestoredPoints() {
        SolidColorPattern solid = new SolidColorPattern(lx);
        attach(solid);
        BoxMask box = new BoxMask(lx);
        Noise noise = new Noise(lx);
        solid.getChannel().addWarp(box);
        solid.getChannel().addPatternWarp(solid, noise);
        box.enabled.setValue(true);
        noise.enabled.setValue(true);
        noise.getParameter("range").setValue(0);
        lx.setModelImmediate(layout(13), null);
        box.getParameter("invert").setValue(1);
        frame(solid);
        assertFalse(outputLit(solid));
        box.getParameter("invert").setValue(0);
        frame(solid);
        assertTrue(outputLit(solid));
    }

    @Test
    public void descendingLinesAndPaletteFollowNegativeCoordinates() {
        DynamicStripsModel next = layout(33);
        lx.setModelImmediate(next, null);
        PilotsLines<?> lines = new PilotsLines<>(lx);
        attach(lines);
        lines.getParameter("vert").setValue(1);
        lines.getParameter("wd").setValue(1);
        frame(lines);
        assertTrue(outputLit(lines));
        int[] before = lines.getColors().clone();
        position(next, 90);
        frame(lines);
        assertArrayEquals(before, lines.getColors());

        lx.palette.spread.setValue(120);
        lx.palette.spreadY.setValue(1);
        lx.palette.mirror.setValue(false);
        DynamicMappingConfig.StripConfig strip = next.getStripEntry(0).ref.strip;
        for (int spacing : new int[] {1, 4, 1}) {
            strip.d = spacing;
            next.updateStripGeometry(0, strip);
            lx.palette.loop(50);
            assertEquals(120, Math.abs(lx.palette.getHue(next.points[0]) - lx.palette.getHue(next.points[32])), 1e-3);
        }
    }

    @Test
    public void stackedMasksRestorePixelsWithoutReplacingTheirInputArray() {
        SolidColorPattern solid = new SolidColorPattern(lx);
        attach(solid);
        LXChannel channel = solid.getChannel();
        BoxMask box = new BoxMask(lx);
        SwapAxis axes = new SwapAxis(lx);
        BoxBlur blur = new BoxBlur(lx);
        channel.addWarp(box);
        channel.addPatternWarp(solid, axes);
        channel.addPatternEffect(solid, blur);
        box.enabled.setValue(true);
        axes.enabled.setValue(true);
        blur.enable();
        for (int count : new int[] {17, 1, 0, 9}) {
            DynamicStripsModel next = count == 0 ? layout() : layout(count);
            lx.setModelImmediate(next, null);
            for (int az : new int[] {90, 0}) {
                if (count > 0) position(next, az);
                for (boolean narrow : new boolean[] {false, true, false}) {
                    String axis = az == 90 ? "ySize" : "xSize";
                    float span = az == 90 ? next.yRange : next.xRange;
                    box.getParameter(axis).setValue(narrow ? .1 : span / 2);
                    frame(solid);
                    int[] output = (int[]) channel.getPolyBuffer().getArray(PolyBuffer.Space.SRGB8);
                    assertEquals(count, output.length);
                    for (int i = 0; i < count; i++) {
                        boolean visible = !narrow || i == count / 2;
                        assertEquals("pixel " + i, visible, lit(output[i]));
                        LXVector v = axes.getOutputVectors()[i];
                        assertEquals(visible, v != null);
                        if (v != null) assertTrue(Float.isFinite(v.x) && Float.isFinite(v.y) && Float.isFinite(v.z));
                    }
                    assertFalse(PatternErrorGuard.isQuarantined(axes));
                    assertFalse(PatternErrorGuard.isQuarantined(blur));
                }
            }
        }
    }

    @Test
    public void lookBlurFollowsSpacingWithoutALedCountChange() {
        PointIndex point = new PointIndex(lx);
        attach(point);
        LXChannel channel = point.getChannel();
        BoxBlur blur = new BoxBlur(lx);
        blur.getParameter("radius").setValue(1.25);
        channel.looks.get(0).addEffect(blur);
        blur.enable();
        DynamicStripsModel next = layout(9);
        lx.setModelImmediate(next, null);
        DynamicMappingConfig.StripConfig strip = next.getStripEntry(0).ref.strip;
        for (int spacing : new int[] {1, 10, 1}) {
            strip.d = spacing;
            next.updateStripGeometry(0, strip);
            frame(point);
            int[] output = (int[]) channel.getPolyBuffer().getArray(PolyBuffer.Space.SRGB8);
            assertEquals(spacing == 1 ? 2 : 1, Arrays.stream(output).filter(DynamicPatternTest::lit).count());
        }
    }

    @Test
    public void spatialEffectsFollowBlankStartupTranslationAndFlatAxes() {
        SolidColorPattern solid = new SolidColorPattern(lx);
        attach(solid);
        LXChannel channel = solid.getChannel();
        MidiTrigger gate = new MidiTrigger(lx);
        CircleWipe wipe = new CircleWipe(lx);
        ColorGradient gradient = new ColorGradient(lx);
        channel.addPatternEffect(solid, gate);
        channel.banks.get(0).addBankEffect(wipe);
        channel.addEffect(gradient);
        gate.getParameter("Hold").setValue(1);
        gradient.spread.setValue(120);
        gradient.spreadX.setValue(1);
        gate.enable();
        wipe.enable();
        gradient.enable();
        for (int count : new int[] {5, 1, 0, 9}) {
            DynamicStripsModel next = count == 0 ? layout() : layout(count);
            lx.setModelImmediate(next, null);
            if (count == 5) wipe.getParameter("rad").setValue(2.25);
            for (int az : new int[] {90, 0}) {
                if (count > 0) position(next, az);
                for (MidiTrigger.Shape shape : MidiTrigger.Shape.values()) {
                    gate.getParameter("Shape").setValue(shape.ordinal());
                    channel.loop(1500);
                    int[] output = (int[]) channel.getPolyBuffer().getArray(PolyBuffer.Space.SRGB8);
                    assertEquals(shape.name(), Math.min(count, 5), Arrays.stream(output).filter(DynamicPatternTest::lit).count());
                    if (count > 1) assertEquals(az == 0, (output[count / 2 - 2] & 0xff00) != 0);
                }
                assertEquals(next.cx, wipe.getParameter("cx").getValue(), 1e-4);
                assertEquals(next.cy, wipe.getParameter("cy").getValue(), 1e-4);
            }
        }
    }

    @Test
    public void patternScopedMaskFollowsRotationAndReturnsUnalignedPixels() {
        SolidColorPattern solid = new SolidColorPattern(lx);
        attach(solid);
        BundleDirMask<?> mask = new BundleDirMask<>(lx);
        mask.enabled.setValue(true);
        mask.getParameter("y").setValue(1);
        LXChannel channel = solid.getChannel();
        channel.addPatternWarp(solid, mask);
        for (int count : new int[] {12, 24, 9}) {
            DynamicStripsModel next = layout(count, 17);
            lx.setModelImmediate(next, null);
            DynamicMappingConfig.StripConfig strip = next.getStripEntry(0).ref.strip;
            for (int az : new int[] {90, 45, 0, 90}) {
                strip.az = az;
                next.updateStripGeometry(0, strip);
                frame(solid);
                int[] output = (int[]) channel.getPolyBuffer().getArray(PolyBuffer.Space.SRGB8);
                assertEquals(az == 90 ? 0 : count, Arrays.stream(output).filter(DynamicPatternTest::lit).count());
            }
        }
    }

    @Test(timeout = 20000)
    public void heldMidiNotesFollowRemapsAndReleaseWhileEmpty() throws Exception {
        PilotsLines<?> lines = new PilotsLines<>(lx);
        lines.getParameter("vert").setValue(1);
        PilotsRoots<?> roots = new PilotsRoots<>(lx);
        roots.getParameter("bright").setValue(0);
        LXPattern[] voices = {new Infect(lx), new Lattice(lx), lines, new MidiMusic(lx), roots};
        attach(voices);
        for (LXPattern p : voices) p.getChannel().midiDispatch(new MidiNoteOn(0, p == roots ? 64 : 60, 127));
        for (int[] sizes : new int[][] {{17, 25}, {13}, {}, {32, 17}}) {
            DynamicStripsModel next = layout(sizes);
            for (int i = 0; i < sizes.length; i++) {
                DynamicMappingConfig.StripConfig strip = next.getStripEntry(i).ref.strip;
                strip.ty += 1500;
                next.updateStripGeometry(i, strip);
            }
            lx.setModelImmediate(next, null);
            for (int f = 0; f < 8; f++) frame(voices);
            if (next.size > 0) {
                for (LXPattern p : voices) assertTrue(p.getLabel(), Arrays.stream(p.getColors()).anyMatch(DynamicPatternTest::lit));
            }
        }
        lx.setModelImmediate(layout(), null);
        for (LXPattern p : voices) p.getChannel().midiDispatch(new MidiNoteOn(0, p == roots ? 64 : 60, 0));
        lx.setModelImmediate(layout(17, 25), null);
        for (int f = 0; f < 24; f++) frame(voices);
        for (LXPattern p : voices) assertFalse(p.getLabel(), Arrays.stream(p.getColors()).anyMatch(DynamicPatternTest::lit));
    }

    private static DynamicStripsModel cube(int edge) {
        int[] sizes = new int[12];
        Arrays.fill(sizes, edge + 1);
        DynamicStripsModel next = layout(sizes);
        for (int i = 0; i < sizes.length; i++) {
            int axis = i / 4;
            int a = (i & 1) * edge, b = ((i >> 1) & 1) * edge;
            DynamicMappingConfig.StripConfig s = next.getStripEntry(i).ref.strip;
            s.tx = axis == 0 ? 0 : a;
            s.ty = axis == 1 ? 0 : axis == 0 ? a : b;
            s.tz = axis == 2 ? 0 : b;
            s.az = axis == 1 ? 270 : 0;
            s.ry = axis == 2 ? 90 : 0;
            next.updateStripGeometry(i, s);
        }
        return next;
    }

    @Test(timeout = 20000)
    public void prismsAndStrobeResumeWhenThreeAxesReturn() throws Exception {
        PilotsPrisms<?> prisms = new PilotsPrisms<>(lx);
        Strobe<?> strobe = new Strobe<>(lx);
        attach(prisms, strobe);
        prisms.getChannel().midiDispatch(new MidiNoteOn(0, 60, 127));
        strobe.getParameter("trigger").setValue(1);
        for (int edge : new int[] {16, 0, 10}) {
            lx.setModelImmediate(edge == 0 ? layout() : cube(edge), null);
            for (int i = 0; i < 4; i++) frame(prisms, strobe);
            assertEquals(lx.model.size, Arrays.stream(prisms.getColors()).filter(DynamicPatternTest::lit).count());
            assertEquals(lx.model.size / 3, Arrays.stream(strobe.getColors()).filter(DynamicPatternTest::lit).count());
        }
        lx.setModelImmediate(layout(), null);
        prisms.getChannel().midiDispatch(new MidiNoteOn(0, 60, 0));
        lx.setModelImmediate(cube(12), null);
        for (int i = 0; i < 4; i++) frame(prisms);
        assertFalse(Arrays.stream(prisms.getColors()).anyMatch(DynamicPatternTest::lit));
    }

    @Test(timeout = 20000)
    public void interactivePatternsCanStartBlankAndRecoverFromMissingGeometry() {
        PongGame<?> pong = new PongGame<>(lx);
        Snake<?> snake = new Snake<>(lx);
        attach(pong, snake);
        pong.getChannel().enabled.setValue(false);
        pong.getChannel().enabled.setValue(true);
        for (int length : new int[] {32, 13, 0, 17}) {
            DynamicStripsModel next = length == 0 ? layout() : layout(length, length);
            lx.setModelImmediate(next, null);
            snake.getParameter("reset").setValue(1);
            snake.getParameter("reset").setValue(0);
            frame(snake, pong);
            assertTrue(snake.getCaption(), snake.getCaption().startsWith(length == 0 ? "NO_TOPOLOGY" : "PLAYING"));
            if (length == 0) continue;
            assertTrue(Arrays.stream(snake.getColors()).anyMatch(DynamicPatternTest::lit));
            assertTrue(Arrays.stream(pong.getColors()).anyMatch(DynamicPatternTest::lit));
            assertEquals(.15 * (length - 1), pong.getParameter("padHght").getValue(), 1e-4);
            snake.onKeyPressed(null, 'w', 0);
            for (int f = 0; f < 5; f++) frame(snake, pong);
            for (int i = 0; i < 2; i++) {
                DynamicMappingConfig.StripConfig strip = next.getStripEntry(i).ref.strip;
                strip.az = 45;
                next.updateStripGeometry(i, strip);
            }
            frame(snake, pong);
            assertTrue(snake.getCaption().startsWith("NO_TOPOLOGY"));
        }
    }

    private static void position(DynamicStripsModel model, int az) {
        DynamicMappingConfig.StripConfig strip = model.getStripEntry(0).ref.strip;
        strip.tx = az == 90 ? 0 : 1200;
        strip.ty = -1500;
        strip.tz = 900;
        strip.az = az;
        model.updateStripGeometry(0, strip);
    }

    private static boolean outputLit(LXPattern pattern) {
        int[] colors = (int[]) pattern.getChannel().getPolyBuffer().getArray(PolyBuffer.Space.SRGB8);
        return Arrays.stream(colors).anyMatch(DynamicPatternTest::lit);
    }

    @Test
    public void audioLevelsRecoverAcrossFlatTranslatedAndEmptyMappings() {
        LXPattern[] patterns = {new BassPod(lx), new CubeEQ(lx), new SquareBinEQ(lx),
            new Traktor(lx), new TraktorPlay(lx), new TraktorPlayNeue(lx)};
        attach(patterns);
        for (LXPattern p : patterns) {
            if (p instanceof TraktorPlay || p instanceof TraktorPlayNeue) {
                for (String axis : new String[]{"xRot", "yRot", "zRot"}) p.getParameter(axis).setValue(0);
            }
        }
        DynamicStripsModel strip = layout(17);
        position(strip, 90);
        lx.setModelImmediate(strip, null);
        frame(patterns);
        for (LXPattern p : patterns) {
            assertFalse(p.getLabel(), outputLit(p));
            // Freeze a known input at the meter so this also works without audio hardware.
            GraphicMeter eq = (GraphicMeter) p.modulators.stream().filter(GraphicMeter.class::isInstance).findFirst().get();
            eq.stop();
            for (NormalizedParameter band : eq.bands) band.setValue(1);
        }
        for (int count : new int[]{17, 1, 0, 33}) {
            if (count != 17) {
                strip = count == 0 ? layout() : layout(count);
                lx.setModelImmediate(strip, null);
            }
            for (int az : new int[]{90, 0}) {
                if (count != 0) position(strip, az);
                for (int f = 0; f < 5; f++) frame(patterns);
                for (LXPattern p : patterns) assertEquals(p.getLabel() + " count=" + count + " az=" + az, count > 0, outputLit(p));
            }
        }
    }

    @Test
    public void pinwheelsKeepRenderingOnOneVerticalStrip() {
        LXPattern[] wheels = {new TimPinwheels(lx), new PilotsPinwheels(lx)};
        attach(wheels);
        for (LXPattern wheel : wheels) wheel.getParameter("Drez").setValue(0);
        for (int[] lengths : new int[][] {{32,32}, {13}, {1}, {}, {33}}) {
            lx.setModelImmediate(layout(lengths), null);
            boolean[] seen = new boolean[wheels.length];
            for (int f = 0; f < 48; f++) {
                frame(wheels);
                for (int i = 0; i < wheels.length; i++) seen[i] |= outputLit(wheels[i]);
            }
            for (int i = 0; i < wheels.length; i++) {
                assertEquals(wheels[i].getLabel() + " size=" + lx.model.size, lx.model.size > 0, seen[i]);
            }
        }
    }

    @Test
    public void pointFieldsFollowInPlaceStripMoves() {
        Explosions bursts = new Explosions(lx);
        bursts.getParameter("Blur").setValue(0);
        LXPattern[] fields = {new Metaballs(lx), new Starlings(lx), bursts, new Peaks(lx), new Fourier<>(lx)};
        attach(fields);
        DynamicStripsModel next = layout(33);
        lx.setModelImmediate(next, null);
        frame(fields);
        int modulators = bursts.modulators.size();
        DynamicMappingConfig.StripConfig strip = next.getStripEntry(0).ref.strip;
        for (int az : new int[] {90, 0, 90}) {
            strip.tx += 1800;
            strip.ty -= 1500;
            strip.tz += 900;
            strip.az = az;
            next.updateStripGeometry(0, strip);
            frame(fields);
            assertEquals(modulators, bursts.modulators.size());
            for (LXPattern p : fields) assertTrue(p.getLabel() + " az=" + az, outputLit(p));
        }
    }

    @Test
    public void motionTracksTranslatedAndRotatedStripsWhileActive() {
        TimMetronome metronome = new TimMetronome(lx);
        metronome.getParameter("DREZ").setValue(0);
        TimPlanes planes = new TimPlanes(lx);
        planes.getParameter("Drez").setValue(0);
        TriggerableCircle circle = new TriggerableCircle(lx);
        circle.getParameter("rate").setValue(500);
        Raindrops rain = new Raindrops(lx);
        rain.size.setValue(1);
        rain.speedVar.setValue(0);
        LXPattern[] patterns = {metronome, planes, circle, rain, new BouncyBalls(lx), new Pulley(lx), new SineSphere(lx), new Spiral(lx)};
        attach(patterns);
        for (int count : new int[]{17, 1, 0, 33}) {
            DynamicStripsModel next = count == 0 ? layout() : layout(count);
            lx.setModelImmediate(next, null);
            for (int az : new int[]{90, 0}) {
                if (count != 0) position(next, az);
                frame(patterns);
                circle.getParameter("trigger").setValue(0);
                circle.getParameter("trigger").setValue(1);
                boolean[] seen = new boolean[patterns.length];
                for (int f = 0; f < 12; ++f) {
                    frame(patterns);
                    for (int i = 0; i < patterns.length; ++i) seen[i] |= outputLit(patterns[i]);
                }
                if (count == 0) continue;
                for (int i = 0; i < patterns.length; ++i) assertTrue(patterns[i].getLabel() + " count=" + count + " az=" + az, seen[i]);
                assertEquals(next.cx, circle.getParameter("xPos").getValue(), 1e-4);
                assertEquals(next.cy, circle.getParameter("yPos").getValue(), 1e-4);
            }
        }
    }

    @Test
    public void trackingPatternsFollowRemapsAndCollapsedAxes() {
        // These patterns share one tracker per LX instance, as they do during a show.
        FlockWave flock = new FlockWave(lx);
        BlobViewer blobs = new BlobViewer(lx);
        Wasps wasps = new Wasps(lx, 1) {
            @Override protected void initParticle(Particle p) { } // start exactly at the focus
            @Override protected void simulate(double deltaMs) {
                visibleBlobCount = 1;
                avgBlobPos[0] = model.cx;
                avgBlobPos[1] = model.cy;
                avgBlobPos[2] = model.cz;
                super.simulate(deltaMs);
            }
        };
        wasps.accel.setValue(0);
        wasps.particleCount.setValue(1);
        wasps.kernelSize.setValue(100);
        attach(wasps, flock, blobs);
        for (int[] lengths : new int[][]{{}, {1}, {17}, {}, {17, 25}}) {
            lx.setModelImmediate(layout(lengths), null);
            for (int f = 0; f < 4; f++) frame(wasps, flock, blobs);
            assertEquals(lengths.length > 0, outputLit(wasps));
        }
        DynamicStripsModel next = layout(33);
        lx.setModelImmediate(next, null);
        DynamicMappingConfig.StripConfig strip = next.getStripEntry(0).ref.strip;
        for (int az : new int[] {90, 0, 45, 90}) {
            strip.tx += 1800;
            strip.ty -= 1500;
            strip.tz += 900;
            strip.az = az;
            next.updateStripGeometry(0, strip);
            frame(flock, blobs);
            assertEquals(next.cy, flock.getParameter("y").getValuef(), 0f);
            assertEquals(next.cy, blobs.getParameter("y").getValuef(), 0f);
        }
    }
}
