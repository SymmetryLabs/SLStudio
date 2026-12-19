package com.symmetrylabs.slstudio.pattern.raven;

import com.symmetrylabs.slstudio.component.RequiresProcessing;
import com.symmetrylabs.slstudio.logging.PatternErrorGuard;

import com.symmetrylabs.slstudio.model.SLModel;
import processing.core.PGraphics;
import processing.core.PVector;

import heronarts.lx.model.LXModel;
import heronarts.lx.model.LXPoint;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.transform.LXVector;
import heronarts.p3lx.P3LX;

import com.symmetrylabs.util.DrawHelper;
import com.symmetrylabs.slstudio.pattern.base.SLPattern;

import static processing.core.PConstants.P3D;

@RequiresProcessing
public abstract class P3CubeMapPattern extends SLPattern<SLModel> {
    private PGraphics pg;
    public PGraphics pgF;
    public PGraphics pgB;
    public PGraphics pgL;
    public PGraphics pgR;
    public PGraphics pgU;
    public PGraphics pgD;
    public final PVector origin;
    public final PVector bboxSize;
    protected int faceRes;

    public DiscreteParameter resParam = discreteParameter("Res", 200, 64, 512);
    public DiscreteParameter kernelSize = discreteParameter("Kernel", 3, 1, 6);

    private final String id = "" + Math.random();

    private boolean fitModel;
    private volatile Projection projection;
    private long lastRunAt = System.currentTimeMillis();

    protected P3CubeMapPattern(P3LX lx, int defaultFaceRes) {
        this(lx, new PVector(lx.model.cx, lx.model.cy, lx.model.cz),
            new PVector(lx.model.xRange, lx.model.yRange, lx.model.zRange), defaultFaceRes);
        fitModel = true;
    }

    /**
     * A pattern that projects a cubemap image onto all the LEDs inside a given bounding box in world space.  The cubemap
     * image should have resolution 4k x 3k, where each face of the cube takes up a k x k square, and the six faces are
     * arranged thus (where R/L are +x/-x of the origin, U/D are +y/-y, F/B are -z/+z): +---+ | U | +---+---+---+---+ | L
     * | F | R | B | +---+---+---+---+ | D | +---+ Note that the +z side is the back (B), not the front (F) as you might
     * expect, because Processing, insanely, uses a left-handed coordinate system.
     *
     * @param lx
     *     The global P3LX object.
     * @param origin
     *     The center of the bounding box in world space.
     * @param bboxSize
     *     The length, width, and height of the bounding box in world space.
     * @param defaultFaceRes
     *     The width and height, k, in pixels of one square face of the cubemap image, which will have total width 4k and
     *     total height 3k.
     */
    protected P3CubeMapPattern(P3LX lx, PVector origin, PVector bboxSize, int defaultFaceRes) {
        super(lx);

        resParam.setValue(defaultFaceRes);
        this.faceRes = defaultFaceRes;
        this.updateGraphics();

        this.origin = origin;
        this.bboxSize = bboxSize;
    }

    private void updateGraphics() {
        P3LX lx = (P3LX) this.lx;
        this.pg = lx.applet.createGraphics(faceRes * 4, faceRes * 3, P3D);
        this.pgF = lx.applet.createGraphics(faceRes, faceRes, P3D);
        this.pgB = lx.applet.createGraphics(faceRes, faceRes, P3D);
        this.pgL = lx.applet.createGraphics(faceRes, faceRes, P3D);
        this.pgR = lx.applet.createGraphics(faceRes, faceRes, P3D);
        this.pgU = lx.applet.createGraphics(faceRes, faceRes, P3D);
        this.pgD = lx.applet.createGraphics(faceRes, faceRes, P3D);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        super.onModelGeometryChanged(model);
        projection = null;
        if (fitModel) {
            origin.set(model.cx, model.cy, model.cz);
            bboxSize.set(model.xRange, model.yRange, model.zRange);
        }
    }

    @Override
    public void onInactive() {
        projection = null;
        super.onInactive();
    }

    @Override
    protected final void run(double deltaMs) {
        if (model.size == 0) return;
        Projection current = projection;
        if (current == null || current.resolution != resParam.getValuei() || current.kernel != kernelSize.getValuei()) {
            projection = current = new Projection();
        }
        current.copyTo(colors, getVectorArray());
        DrawHelper.queueJob(id, current);
    }

    // Implement this method; it should paint the cubemap image onto pg.
    public abstract void run(double deltaMs, PGraphics pg);

    // Compute sample locations on the engine thread. A queued draw can finish after a
    // remap, but it can only publish to its own layout, never the live LX buffer.
    private final class Projection implements Runnable {
        final int resolution = resParam.getValuei();
        final int kernel = kernelSize.getValuei();
        private final int[][] samples = new int[model.size][];
        private int[] ready = new int[samples.length];
        private int[] drawing = new int[samples.length];

        Projection() {
            for (LXPoint point : model.points) {
                if (point.index < 0 || point.index >= samples.length) continue;
                PVector v = new PVector(point.x, point.y, point.z).sub(origin);
                float ax = Math.abs(v.x), ay = Math.abs(v.y), az = Math.abs(v.z);
                if (!fitModel && (ax > bboxSize.x / 2 || ay > bboxSize.y / 2 || az > bboxSize.z / 2)) continue;
                if (ax == 0 && ay == 0 && az == 0) {
                    samples[point.index] = face(1, 1, 0, 0);
                } else if (ax >= ay && ax >= az) {
                    samples[point.index] = v.x > 0 ? face(2, 1, v.z / ax, -v.y / ax) : face(0, 1, -v.z / ax, -v.y / ax);
                } else if (ay >= az) {
                    samples[point.index] = v.y > 0 ? face(1, 0, v.x / ay, -v.z / ay) : face(1, 2, v.x / ay, v.z / ay);
                } else {
                    samples[point.index] = v.z > 0 ? face(3, 1, -v.x / az, -v.y / az) : face(1, 1, v.x / az, -v.y / az);
                }
            }
        }

        private int[] face(int column, int row, float u, float v) {
            int x0 = (int) ((u + 1) * resolution / 2) - kernel / 2;
            int y0 = (int) ((v + 1) * resolution / 2) - kernel / 2;
            int[] result = new int[kernel * kernel];
            for (int dy = 0; dy < kernel; dy++) {
                int y = row * resolution + Math.max(0, Math.min(resolution - 1, y0 + dy));
                for (int dx = 0; dx < kernel; dx++) {
                    int x = column * resolution + Math.max(0, Math.min(resolution - 1, x0 + dx));
                    result[dy * kernel + dx] = x + y * 4 * resolution;
                }
            }
            return result;
        }

        synchronized void copyTo(int[] target, LXVector[] vectors) {
            for (int i = 0; i < ready.length; i++) target[i] = vectors[i] == null ? 0 : ready[i];
        }

        @Override
        public void run() {
            if (this != projection) return;
            PatternErrorGuard.run(P3CubeMapPattern.this, "cubemap " + getLabel(), this::draw);
        }

        private void draw() {
            if (faceRes != resolution) {
                faceRes = resolution;
                updateGraphics();
            }
            long now = System.currentTimeMillis();
            P3CubeMapPattern.this.run(now - lastRunAt, pg);
            lastRunAt = now;
            pg.loadPixels();
            for (int i = 0; i < samples.length; i++) {
                if (samples[i] == null) continue;
                int r = 0, g = 0, b = 0, a = 0;
                for (int index : samples[i]) {
                    int color = pg.pixels[index];
                    r += (color >>> 16) & 0xff;
                    g += (color >>> 8) & 0xff;
                    b += color & 0xff;
                    a += color >>> 24;
                }
                int n = samples[i].length;
                drawing[i] = ((a / n) << 24) | ((r / n) << 16) | ((g / n) << 8) | (b / n);
            }
            synchronized (this) {
                int[] previous = ready;
                ready = drawing;
                drawing = previous;
            }
        }
    }
}
