package com.symmetrylabs.slstudio.pattern.texture;

import com.symmetrylabs.LXClassLoader;
import com.symmetrylabs.shows.tree.TextureCrawl;
import com.symmetrylabs.shows.tree.TextureInOut;
import com.symmetrylabs.shows.tree.TreeModel;
import com.symmetrylabs.shows.twigtest.TwigTestShow;
import com.symmetrylabs.slstudio.ApplicationState;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicStripsModel;
import com.symmetrylabs.slstudio.logging.PatternErrorGuard;
import com.symmetrylabs.slstudio.pattern.tree.TextureLoop;
import com.symmetrylabs.slstudio.pattern.tree.TextureNone;
import com.symmetrylabs.slstudio.pattern.tree.TexturePoisson;
import com.symmetrylabs.slstudio.pattern.tree.TextureSparkle;
import com.symmetrylabs.slstudio.pattern.tree.TextureWave;
import com.symmetrylabs.slstudio.pattern.tree.TreeSnakes;
import com.symmetrylabs.slstudio.pattern.tree.TreeSwarm;
import com.symmetrylabs.slstudio.ui.WEPGrouping;
import heronarts.lx.LX;
import heronarts.lx.LXChannel;
import heronarts.lx.LXPattern;
import heronarts.lx.color.LXColor;
import heronarts.lx.data.LXVersion;
import heronarts.lx.model.GridModel;
import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.modulator.LXModulator;
import heronarts.lx.modulator.LXPeriodicModulator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class PixelTextureTest {
    private static final List<Class<? extends PixelTexture>> TEXTURES = Arrays.asList(
        CrawlTexture.class, InOutTexture.class, LoopTexture.class, NoneTexture.class,
        PoissonTexture.class, SnakesTexture.class, SparkleTexture.class, SwarmTexture.class, WaveTexture.class);
    private LX lx;

    @Before
    public void setUp() {
        ApplicationState.setProvider(new ApplicationState.DummyProvider());
        lx = new LX(LXVersion.SLSTUDIO_ORIG, new LXModel("empty"));
    }

    @After
    public void tearDown() {
        lx.dispose();
    }

    @Test
    public void pickerOffersTexturesOnAllModelsWithoutShadowingTreeProjects() {
        for (Class<? extends LXModel> type : Arrays.asList(LXModel.class, GridModel.class,
                DynamicStripsModel.class, TreeModel.class)) {
            List<Class<LXPattern>> available = LXClassLoader.findPatterns(type);
            assertTrue(type.getName(), available.containsAll(TEXTURES));
            for (Class<? extends LXPattern> old : Arrays.asList(TextureCrawl.class, TextureInOut.class,
                    TextureLoop.class, TextureNone.class, TexturePoisson.class, TextureSparkle.class, TextureWave.class,
                    TreeSnakes.class, TreeSwarm.class)) {
                assertEquals(old.getName(), type == TreeModel.class, available.contains(old));
                assertEquals("tree", LXPattern.getGroupName(old));
            }
        }
        LXClassLoader.findPatterns(LXModel.class).forEach(lx::registerPattern);
        List<WEPGrouping.PatternItem> items = new WEPGrouping(lx, null).groups.get("textures");
        assertNotNull(items);
        for (Class<?> texture : TEXTURES) assertTrue(items.stream().anyMatch(item -> item.pattern == texture));
        assertEquals(TexturePoisson.class.getName(), LXClassLoader.guessExistingPatternClassName(
            "com.symmetrylabs.slstudio.pattern.tree.TexturePoisson"));
        assertEquals(TexturePoisson.class.getName(), LXClassLoader.guessExistingPatternClassName(
            "com.symmetrylabs.shows.tree.TexturePoisson"));
    }

    @Test
    public void liveRemapsCoverPartialRepeatsAndRecoverFromEmptyModels() throws Exception {
        List<PixelTexture> patterns = new ArrayList<>();
        for (Class<? extends PixelTexture> type : TEXTURES) {
            PixelTexture pattern = type.getConstructor(LX.class).newInstance(lx);
            LXChannel channel = lx.engine.addChannel();
            channel.fader.setValue(1);
            channel.addPattern(pattern);
            patterns.add(pattern);
        }
        for (int size : new int[] {0, 253, 1, 9, 151, 0, 313}) {
            LXPoint.resetIdCounter();
            List<LXPoint> points = new ArrayList<>();
            for (int i = 0; i < size; ++i) points.add(new LXPoint(i, 0));
            lx.setModelImmediate(new LXModel("plain", points), null);
            for (PixelTexture pattern : patterns) {
                pattern.getChannel().loop(53);
                int[] first = pattern.getColors().clone();
                pattern.getChannel().loop(97);
                int[] next = pattern.getColors();
                assertFalse(pattern.getLabel(), PatternErrorGuard.isQuarantined(pattern));
                assertEquals(size, next.length);
                assertTrue(pattern.getLabel(), Arrays.stream(next).allMatch(c -> (c >>> 24) == 255));
                if (pattern instanceof NoneTexture) {
                    assertTrue(Arrays.stream(next).allMatch(c -> c == LXColor.WHITE));
                } else if (size > 240 || (size == 9 && pattern instanceof PoissonTexture)) {
                    assertFalse(pattern.getLabel(), Arrays.equals(first, next));
                }
            }
        }
    }

    private static void alignPhases(LXPattern pattern, double basis) {
        for (LXModulator modulator : pattern.modulators) {
            ((LXPeriodicModulator) modulator).setBasis(basis);
        }
    }

    @Test
    public void chasesMatchTreeMotionWhenPhasesAreAligned() {
        LXPoint.resetIdCounter();
        lx.setModelImmediate(new TwigTestShow().buildModel(), null);
        LXPattern[][] pairs = {
            {new TreeSnakes(lx), new SnakesTexture(lx)},
            {new TreeSwarm(lx), new SwarmTexture(lx)}
        };
        for (LXPattern[] pair : pairs) {
            for (LXPattern pattern : pair) {
                alignPhases(pattern, .375);
                pattern.loop(173);
            }
            assertArrayEquals(pair[1].getLabel(), pair[0].getColors(), pair[1].getColors());
            for (LXPattern pattern : pair) {
                pattern.getParameter("speed").setValue(3700);
                if (pattern.getParameter("modSpeed") != null) {
                    pattern.getParameter("modSpeed").setValue(3000);
                    pattern.getParameter("size").setValue(47);
                } else {
                    pattern.getParameter("base").setValue(6);
                    pattern.getParameter("floor").setValue(7);
                }
                pattern.loop(931);
            }
            assertArrayEquals(pair[1].getLabel(), pair[0].getColors(), pair[1].getColors());
            for (LXPattern pattern : pair) pattern.dispose();
        }
    }

    @Test
    public void shortChasesReachThePartialLastSegment() {
        LXPoint.resetIdCounter();
        List<LXPoint> points = new ArrayList<>();
        for (int i = 0; i < 21; ++i) points.add(new LXPoint(i, 0));
        lx.setModelImmediate(new LXModel("short", points), null);
        for (PixelTexture pattern : new PixelTexture[] {new SnakesTexture(lx), new SwarmTexture(lx)}) {
            alignPhases(pattern, 2. / 3);
            pattern.loop(0);
            int[] colors = pattern.getColors();
            assertEquals(pattern.getLabel(), LXColor.WHITE, colors[20]);
            assertNotEquals(LXColor.WHITE, colors[0]);
            assertEquals(colors[0], colors[9]);
            pattern.dispose();
        }
    }

    @Test
    public void deterministicMasksMatchTheTreeVersions() {
        LXPoint.resetIdCounter();
        lx.setModelImmediate(new TwigTestShow().buildModel(), null);
        LXPattern[][] pairs = {
            {new TextureLoop(lx), new LoopTexture(lx)},
            {new TextureWave(lx), new WaveTexture(lx)},
            {new TexturePoisson(lx), new PoissonTexture(lx)}
        };
        for (LXPattern[] pair : pairs) {
            for (int frame = 0; frame < 3; ++frame) {
                for (LXPattern pattern : pair) {
                    if (frame == 1) {
                        if (pattern.getParameter("Rotate") != null) pattern.getParameter("Rotate").setValue(1);
                        else pattern.getParameter("rewind").setValue(1);
                    }
                    pattern.loop(73);
                }
                assertArrayEquals(pair[1].getLabel(), pair[0].getColors(), pair[1].getColors());
            }
            for (LXPattern pattern : pair) pattern.dispose();
        }
    }
}
