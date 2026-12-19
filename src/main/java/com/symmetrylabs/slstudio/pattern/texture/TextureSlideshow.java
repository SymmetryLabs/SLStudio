package com.symmetrylabs.slstudio.pattern.texture;

import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.CompletableFuture;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

import com.symmetrylabs.slstudio.model.SLModel;
import org.apache.commons.math3.util.FastMath;

import heronarts.lx.LX;
import heronarts.lx.color.LXColor;
import heronarts.lx.model.LXModel;
import heronarts.lx.modulator.SawLFO;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.transform.LXVector;

import com.symmetrylabs.slstudio.pattern.base.SLPattern;

import static com.symmetrylabs.util.Utils.createInput;

public abstract class TextureSlideshow extends SLPattern<SLModel> {
    public final CompoundParameter rate = new CompoundParameter("Rate", 3000, 10000, 250);
    public final CompoundParameter offsetX = new CompoundParameter("xOffset", 0, -1, 1);
    public final CompoundParameter offsetY = new CompoundParameter("yOffset", 0, -1, 1);
    public final CompoundParameter zoomX = new CompoundParameter("xZoom", 0, 0, 5);
    public final CompoundParameter zoomY = new CompoundParameter("yZoom", 0, 0, 5);
    public final BooleanParameter enableInterp = new BooleanParameter("Interp", true);

    private final SawLFO lerp = (SawLFO) startModulator(new SawLFO(0, 1, rate));

    private static Map<String, WeakReference<BufferedImage>> imageCache = new HashMap<>();

    private int imageIndex = 0;
    private final BufferedImage[] images;
    private int[][] imageLayers;

    private volatile boolean dirty = true;
    private CompletableFuture<Raster> pending;

    public TextureSlideshow(LX lx) {
        super(lx);

        String[] paths = getPaths();
        images = new BufferedImage[paths.length];
        for (int i = 0; i < images.length; ++i) {
            String filePath = paths[i];

            try {
                BufferedImage image = null;
                synchronized (imageCache) {
                    WeakReference<BufferedImage> imageWeakRef = imageCache.get(filePath);
                    if (imageWeakRef != null) {
                        image = imageWeakRef.get();
                    }
                }

                if (image == null) {
                    System.out.println("Loading image: " + filePath);
                    try (InputStream input = createInput(filePath)) {
                        if (input != null) image = ImageIO.read(input);
                    }

                    synchronized (imageCache) {
                        imageCache.put(filePath, new WeakReference(image));
                    }
                }

                images[i] = image;
            }
            catch (IOException e) {
                System.err.println("Error loading image from '" + filePath + "': " + e.getMessage());
            }
        }

        addParameter(rate);
        addParameter(offsetX);
        addParameter(offsetY);
        addParameter(zoomX);
        addParameter(zoomY);
        addParameter(enableInterp);

        zoomX.addListener(p -> dirty = true);
        zoomY.addListener(p -> dirty = true);
        offsetX.addListener(p -> dirty = true);
        offsetY.addListener(p -> dirty = true);
        enableInterp.addListener(p -> dirty = true);
    }

    @Override
    protected void onModelGeometryChanged(LXModel model) {
        super.onModelGeometryChanged(model);
        imageLayers = null;
        dirty = true;
    }

    @Override
    public void onVectorsChanged() {
        super.onVectorsChanged();
        dirty = true;
    }

    abstract String[] getPaths();

    // Copy the current coordinates here: a worker must never populate or read the channel's live vector cache.
    private final class Raster {
        final SLModel source = model;
        final int version = source.geometryVersion;
        final double xOffset = offsetX.getValue(), yOffset = offsetY.getValue();
        final double xZoom = zoomX.getValue() + 1, yZoom = zoomY.getValue() + 1;
        final boolean interpolate = enableInterp.isOn();
        final float[] u = new float[source.size], v = new float[source.size];
        final int[][] layers = new int[images.length][source.size];

        Raster() {
            for (LXVector p : getVectors()) {
                u[p.index] = source.xRange < 1e-3f ? .5f : (p.x - source.xMin) / source.xRange;
                v[p.index] = source.yRange < 1e-3f ? .5f : (p.y - source.yMin) / source.yRange;
            }
        }

        Raster render() {
            for (int i = 0; i < images.length; i++) {
                if (images[i] == null) continue;
                for (int j = 0; j < u.length; j++) layers[i][j] = bilinearInterp(images[i], u[j], v[j]);
            }
            return this;
        }

        private int bilinearInterp(BufferedImage image, double px, double py) {
            int imageWidth = image.getWidth();
            int imageHeight = image.getHeight();

            int imgOffsX = (int)(xOffset * (imageWidth - 1) + imageWidth);
            int imgOffsY = (int)(yOffset * (imageHeight - 1) + imageHeight);

            double imgX = px * (imageWidth - 1) / xZoom + imgOffsX;
            double imgY = py * (imageHeight - 1) / yZoom + imgOffsY;

            int imgXFloor = (int)FastMath.floor(imgX);
            int imgYFloor = (int)FastMath.floor(imgY);

            double xRem = imgX - imgXFloor;
            double yRem = imgY - imgYFloor;

            imgXFloor = Math.floorMod(imgXFloor, imageWidth);
            imgYFloor = Math.floorMod(imgYFloor, imageHeight);

            if (!interpolate)
                return image.getRGB(imgXFloor, imgYFloor);

            int imgXCeil = Math.floorMod((int)FastMath.ceil(imgX), imageWidth);
            int imgYCeil = Math.floorMod((int)FastMath.ceil(imgY), imageHeight);

            int q11 = image.getRGB(imgXFloor, imgYFloor);
            int q12 = image.getRGB(imgXFloor, imgYCeil);
            int q21 = image.getRGB(imgXCeil, imgYFloor);
            int q22 = image.getRGB(imgXCeil, imgYCeil);

            int q1 = LXColor.lerp(q11, q21, xRem);
            int q2 = LXColor.lerp(q12, q22, xRem);

            return LXColor.lerp(q1, q2, yRem);
        }
    }

    private void updateRasters() {
        if (pending != null && pending.isDone()) {
            CompletableFuture<Raster> ready = pending;
            pending = null;
            Raster raster = ready.join();
            if (raster.source == model && raster.version == model.geometryVersion) imageLayers = raster.layers;
        }
        if (pending == null && dirty && model.size > 0) {
            dirty = false;
            Raster raster = new Raster();
            pending = CompletableFuture.supplyAsync(raster::render);
        }
    }

    public void run(double deltaMs) {
        if (images.length == 0)
            return;
        updateRasters();
        final int[][] layers = imageLayers;
        if (layers == null) return;

        double lerpValue = lerp.getValue();
        if (lerp.loop()) {
            imageIndex = (imageIndex + 1) % images.length;
        }

        int image1Index = imageIndex;
        int image2Index = (imageIndex + 1) % images.length;

        getVectorList().parallelStream().forEach(p -> {
            if (p.index < 0 || p.index >= colors.length) {
                return;
            }
            if (p.index >= layers[image1Index].length || p.index >= layers[image2Index].length) {
                return;
            }
            int c1 = layers[image1Index][p.index];
            int c2 = layers[image2Index][p.index];

            colors[p.index] = c1 == c2 ? c1 : LXColor.lerp(c1, c2, lerpValue);
        });
    }
}
