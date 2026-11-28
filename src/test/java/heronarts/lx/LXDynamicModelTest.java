package heronarts.lx;

import com.symmetrylabs.slstudio.ApplicationState;
import heronarts.lx.color.LXColor;
import heronarts.lx.data.LXVersion;
import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.transform.LXVector;
import heronarts.lx.warp.LXWarp;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public class LXDynamicModelTest {

    @BeforeClass
    public static void setup() {
        ApplicationState.setProvider(new ApplicationState.DummyProvider());
    }

    /** Builds a model with n points spread along the x axis. */
    private static LXModel makeModel(int n) {
        LXPoint.resetIdCounter();
        List<LXPoint> points = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            points.add(new LXPoint(i * 10, i % 7, 0));
        }
        return new LXModel("test-" + n, points);
    }

    private static class TestPattern extends LXPattern {
        int runCount = 0;
        TestPattern(LX lx) {
            super(lx);
        }
        @Override
        public void run(double deltaMs) {
            runCount++;
            for (int i = 0; i < colors.length; i++) {
                colors[i] = LXColor.hsb(120, 50, 50);
            }
        }
    }

    private static class TestEffect extends LXEffect {
        int runCount = 0;
        TestEffect(LX lx) {
            super(lx);
        }
        @Override
        public void run(double deltaMs, double enabledAmount, PolyBuffer.Space preferredSpace) {
            runCount++;
        }
    }

    private static class TestWarp extends LXWarp {
        int runCount = 0;
        TestWarp(LX lx) {
            super(lx);
        }
        @Override
        protected boolean run(double deltaMs, boolean inputVectorsChanged) {
            runCount++;
            boolean changed = false;
            if (inputVectors != null && outputVectors != null) {
                for (int i = 0; i < inputVectors.length; i++) {
                    if (inputVectors[i] != null && outputVectors[i] != null) {
                        outputVectors[i].set(inputVectors[i]);
                    }
                }
                changed = inputVectorsChanged;
            }
            return changed;
        }
    }

    @Test
    public void testGrowShrinkEmptySwaps() {
        LXModel m10 = makeModel(10);
        LX lx = new LX(LXVersion.SLSTUDIO_ORIG, m10);
        Assert.assertEquals(10, lx.total);

        // Grow 10 -> 100
        LXModel m100 = makeModel(100);
        int versionBefore = lx.modelVersion;
        lx.setModelImmediate(m100, null);
        Assert.assertSame(m100, lx.model);
        Assert.assertEquals(100, lx.total);
        Assert.assertEquals(versionBefore + 1, lx.modelVersion);
        lx.engine.run();

        // Shrink 100 -> 5
        LXModel m5 = makeModel(5);
        lx.setModelImmediate(m5, null);
        Assert.assertSame(m5, lx.model);
        Assert.assertEquals(5, lx.total);
        lx.engine.run();

        // Shrink to 0-point empty model
        LXPoint.resetIdCounter();
        LXModel m0 = new LXModel("empty");
        Assert.assertEquals(0, m0.size);
        lx.setModelImmediate(m0, null);
        Assert.assertEquals(0, lx.total);
        lx.engine.run();
        lx.engine.run();

        // Grow back 0 -> 50
        LXModel m50 = makeModel(50);
        lx.setModelImmediate(m50, null);
        Assert.assertEquals(50, lx.total);
        lx.engine.run();

        // Back to 0 again
        LXPoint.resetIdCounter();
        LXModel m0b = new LXModel("empty2");
        lx.setModelImmediate(m0b, null);
        Assert.assertEquals(0, lx.total);
        lx.engine.run();

        // Queued setModel applies on next engine frame
        LXModel m7 = makeModel(7);
        lx.setModel(m7);
        Assert.assertSame(m0b, lx.model);  // not yet applied
        lx.engine.run();
        Assert.assertSame(m7, lx.model);
        Assert.assertEquals(7, lx.total);

        lx.dispose();
    }

    @Test
    public void testSetModelRejectsNull() {
        LXModel m10 = makeModel(10);
        LX lx = new LX(LXVersion.SLSTUDIO_ORIG, m10);
        try {
            lx.setModelImmediate(null, null);
            Assert.fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
        lx.dispose();
    }

    @Test
    public void testBuffersResizeAndZeroOnSameSizeSwap() {
        LXModel m10 = makeModel(10);
        LX lx = new LX(LXVersion.SLSTUDIO_ORIG, m10);

        PolyBuffer pb = new PolyBuffer(lx);
        int[] rgb = (int[]) pb.getArray(PolyBuffer.Space.SRGB8);
        Assert.assertEquals(10, rgb.length);
        for (int i = 0; i < rgb.length; i++) {
            rgb[i] = 0xff112233;
        }
        pb.markModified(PolyBuffer.Space.SRGB8);

        long[] rgb16 = (long[]) pb.getArray(PolyBuffer.Space.RGB16);
        Assert.assertEquals(10, rgb16.length);

        // Swap in a DIFFERENT model object with the SAME point count
        LXModel m10b = makeModel(10);
        lx.setModelImmediate(m10b, null);

        int[] rgbAfter = (int[]) pb.getArray(PolyBuffer.Space.SRGB8);
        Assert.assertEquals(10, rgbAfter.length);
        for (int v : rgbAfter) {
            Assert.assertEquals("stale color must be zeroed after model swap", 0, v);
        }
        long[] rgb16After = (long[]) pb.getArray(PolyBuffer.Space.RGB16);
        for (long v : rgb16After) {
            Assert.assertEquals(0L, v);
        }

        // Now a grow swap reallocs
        LXModel m30 = makeModel(30);
        lx.setModelImmediate(m30, null);
        int[] rgb30 = (int[]) pb.getArray(PolyBuffer.Space.SRGB8);
        Assert.assertEquals(30, rgb30.length);

        // Direct buffers
        ModelBuffer mb = new ModelBuffer(lx);
        Assert.assertEquals(30, mb.getArray().length);
        mb.getArray()[0] = 0xffffffff;
        LXModel m30b = makeModel(30);
        lx.setModelImmediate(m30b, null);
        Assert.assertEquals(30, mb.getArray().length);
        Assert.assertEquals(0, mb.getArray()[0]);

        ModelLongBuffer mlb = new ModelLongBuffer(lx);
        mlb.getArray()[0] = 12345L;
        LXModel m30c = makeModel(30);
        lx.setModelImmediate(m30c, null);
        Assert.assertEquals(0L, mlb.getArray()[0]);

        // And empty model -> zero-length arrays, no exceptions
        LXPoint.resetIdCounter();
        lx.setModelImmediate(new LXModel("empty"), null);
        Assert.assertEquals(0, mb.getArray().length);
        Assert.assertEquals(0, mlb.getArray().length);
        Assert.assertEquals(0, ((int[]) pb.getArray(PolyBuffer.Space.SRGB8)).length);

        lx.dispose();
    }

    @Test
    public void testComponentsReceiveNewModelAndRun() {
        LXModel m10 = makeModel(10);
        LX lx = new LX(LXVersion.SLSTUDIO_ORIG, m10);

        LXLook look = lx.engine.looks.get(0);
        LXChannel channel = look.channels.get(0);
        TestPattern pattern = new TestPattern(lx);
        channel.addPattern(pattern);

        TestEffect channelEffect = new TestEffect(lx);
        channel.addEffect(channelEffect);
        TestEffect masterEffect = new TestEffect(lx);
        lx.engine.masterChannel.addEffect(masterEffect);

        TestWarp channelWarp = new TestWarp(lx);
        channelWarp.enabled.setValue(true);
        channel.addWarp(channelWarp);

        TestEffect patternEffect = new TestEffect(lx);
        channel.addPatternEffect(pattern, patternEffect);
        TestWarp patternWarp = new TestWarp(lx);
        patternWarp.enabled.setValue(true);
        channel.addPatternWarp(pattern, patternWarp);

        // run a frame to get everything going
        lx.engine.run();

        LXModel m40 = makeModel(40);
        lx.setModelImmediate(m40, null);

        Assert.assertSame(m40, pattern.getModel());
        Assert.assertSame(m40, channelEffect.getModel());
        Assert.assertSame(m40, masterEffect.getModel());
        Assert.assertSame(m40, channelWarp.getModel());
        Assert.assertSame(m40, patternEffect.getModel());
        Assert.assertSame(m40, patternWarp.getModel());
        Assert.assertSame(m40, channel.getModel());
        Assert.assertSame(m40, look.getModel());
        Assert.assertSame(m40, lx.engine.masterChannel.getModel());
        Assert.assertSame(m40, lx.palette.getModel());

        // Frames run cleanly post-swap, warps and effects active
        int patRuns = pattern.runCount;
        int warpRuns = channelWarp.runCount;
        lx.engine.run();
        lx.engine.run();
        Assert.assertTrue(pattern.runCount > patRuns);
        Assert.assertTrue(channelWarp.runCount > warpRuns);

        // Warp output vectors must have been resized to the new model
        Assert.assertNotNull(channelWarp.getOutputVectors());
        Assert.assertEquals(40, channelWarp.getOutputVectors().length);

        // Channel vector array matches new model size
        Assert.assertEquals(40, channel.vectorArray.length);

        // Swap to empty, still clean
        LXPoint.resetIdCounter();
        lx.setModelImmediate(new LXModel("empty"), null);
        lx.engine.run();
        lx.engine.run();

        // And back
        lx.setModelImmediate(makeModel(12), null);
        lx.engine.run();

        lx.dispose();
    }

    @Test
    public void testGeometryUpdatesPropagate() {
        LXModel m10 = makeModel(10);
        LX lx = new LX(LXVersion.SLSTUDIO_ORIG, m10);

        LXChannel channel = lx.engine.looks.get(0).channels.get(0);
        TestPattern pattern = new TestPattern(lx);
        channel.addPattern(pattern);
        TestWarp warp = new TestWarp(lx);
        warp.enabled.setValue(true);
        channel.addWarp(warp);

        lx.engine.run();

        int gv = lx.model.geometryVersion;

        // In-place geometry update
        LXPoint p0 = lx.model.points[0];
        p0.update(999, 555, 111);
        lx.model.update(true, false);

        Assert.assertTrue(lx.model.geometryVersion > gv);
        LXVector[] vecs = lx.model.getVectorArray();
        Assert.assertEquals(999f, vecs[0].x, 0.001f);
        Assert.assertEquals(555f, vecs[0].y, 0.001f);

        // Next frame propagates fresh vectors through warps
        lx.engine.run();
        LXVector[] channelVecs = channel.vectorArray;
        boolean found = false;
        for (LXVector v : channelVecs) {
            if (v != null && v.x == 999f && v.y == 555f) {
                found = true;
                break;
            }
        }
        Assert.assertTrue("updated point position must propagate to channel vectors", found);

        lx.dispose();
    }

    @Test
    public void testRemoveListenerActuallyRemoves() {
        LXModel m10 = makeModel(10);
        LX lx = new LX(LXVersion.SLSTUDIO_ORIG, m10);

        final int[] count = {0};
        LX.Listener listener = new LX.Listener() {
            @Override
            public void modelChanged(LX lx, LXModel model) {
                count[0]++;
            }
        };
        lx.addListener(listener);
        lx.setModelImmediate(makeModel(20), null);
        Assert.assertEquals(1, count[0]);

        lx.removeListener(listener);
        lx.setModelImmediate(makeModel(30), null);
        Assert.assertEquals("listener must not fire after removal", 1, count[0]);

        lx.dispose();
    }

    @Test
    public void testAfterSwapHookRunsInsideLock() {
        LXModel m10 = makeModel(10);
        LX lx = new LX(LXVersion.SLSTUDIO_ORIG, m10);

        final boolean[] hookRan = {false};
        final boolean[] heldLock = {false};
        lx.setModelImmediate(makeModel(15), () -> {
            hookRan[0] = true;
            heldLock[0] = Thread.holdsLock(lx.engine.networkOutputLock);
        });
        Assert.assertTrue(hookRan[0]);
        Assert.assertTrue("afterSwap hook must run inside networkOutputLock", heldLock[0]);

        lx.dispose();
    }

    @Test
    public void testConcurrentNetworkThreadStress() throws Exception {
        LXModel m10 = makeModel(10);
        final LX lx = new LX(LXVersion.SLSTUDIO_ORIG, m10);

        lx.engine.isNetworkMultithreaded.setValue(true);

        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final int[] sizes = {0, 5, 100, 3, 250, 1, 60};

        Thread.UncaughtExceptionHandler handler = (t, e) -> failure.compareAndSet(null, e);
        Thread swapper = new Thread(() -> {
            try {
                for (int iter = 0; iter < 60; iter++) {
                    int size = sizes[iter % sizes.length];
                    LXModel m;
                    if (size == 0) {
                        LXPoint.resetIdCounter();
                        m = new LXModel("empty-stress");
                    } else {
                        m = makeModel(size);
                    }
                    lx.setModelImmediate(m, null);
                    Thread.sleep(1);
                }
            } catch (Throwable t) {
                failure.compareAndSet(null, t);
            }
        });
        swapper.setUncaughtExceptionHandler(handler);
        swapper.start();

        for (int frame = 0; frame < 120 && swapper.isAlive(); frame++) {
            try {
                lx.engine.run();
            } catch (Throwable t) {
                failure.compareAndSet(null, t);
                break;
            }
            Thread.sleep(2);
        }
        swapper.join(10000);

        // let the network thread flush a few more frames post final swap
        for (int i = 0; i < 5; i++) {
            lx.engine.run();
        }

        if (failure.get() != null) {
            failure.get().printStackTrace();
            Assert.fail("Exception during concurrent stress: " + failure.get());
        }

        lx.dispose();
    }
}
