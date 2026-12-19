package heronarts.p3lx.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

import processing.core.PConstants;
import processing.core.PGraphics;

public final class UIGlass {

    public enum Material { AURORA, PANEL, LENS, WELL }

    private static final float[] POOL_STOPS = { 0, .55f, 1 };
    private static final float[] LENS_STOPS = { 0, .42f, 1 };
    private static final Color[] LENS_COLORS = {
        new Color(255, 255, 255, 52), new Color(220, 242, 255, 10), new Color(1, 9, 28, 28)
    };
    private static final BasicStroke RIM = new BasicStroke(1);

    private UIGlass() {}

    public static void paint(PGraphics pg, Material material, float x, float y, float w, float h, float r, int base) {
        paint(pg, material, x, y, w, h, r, base, null, null);
    }

    static void paint(PGraphics pg, Material material, float x, float y, float w, float h, float r, int base,
        Surface surface, Rectangle2D clip) {
        if (w <= 0 || h <= 0) {
            return;
        }
        Object target = pg.getNative();
        if (!(target instanceof Graphics2D)) {
            pg.pushStyle();
            pg.rectMode(PConstants.CORNER);
            pg.noStroke();
            pg.fill(base);
            pg.rect(x, y, w, h, r);
            pg.popStyle();
            return;
        }
        Graphics2D g = (Graphics2D) ((Graphics2D) target).create();
        try {
            if (clip != null) {
                g.clip(clip);
            }
            if (surface == null) {
                paint(g, material, x, y, w, h, r, base);
            } else {
                int density = pg.pixelDensity;
                BufferedImage image = surface.raster(material, w, h, r, base, density);
                AffineTransform placement = AffineTransform.getTranslateInstance(x, y);
                placement.scale(1. / density, 1. / density);
                g.drawImage(image, placement, null);
            }
        } finally {
            g.dispose();
        }
    }

    private static void paint(Graphics2D g, Material material, float x, float y, float w, float h, float r, int base) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float d = Math.min(Math.min(w, h), r * 2);
        Shape shape = new RoundRectangle2D.Float(x, y, w, h, d, d);
        g.setPaint(new Color(base, true));
        g.fill(shape);
        float span = Math.max(w, h);
        switch (material) {
        case AURORA:
            pool(g, shape, x + .12f*w, y - .08f*h, .48f*span, 0x20cfe1, 54);
            pool(g, shape, x + .62f*w, y + .92f*h, .54f*span, 0x6578ff, 62);
            pool(g, shape, x + .95f*w, y + .08f*h, .42f*span, 0x1c9df6, 43);
            return;
        case PANEL:
            g.setPaint(new GradientPaint(x, y, new Color(197, 229, 255, 27),
                x + Math.min(w, h), y + h, new Color(4, 10, 26, 28)));
            g.fill(shape);
            pool(g, shape, x, y, .65f*span, 0x99dbff, 22);
            break;
        case LENS:
            g.setPaint(new LinearGradientPaint(x, y, x, y + h, LENS_STOPS, LENS_COLORS));
            g.fill(shape);
            break;
        case WELL:
            g.setPaint(new GradientPaint(x, y, new Color(0, 0, 0, 52), x, y + h, new Color(255, 255, 255, 10)));
            g.fill(shape);
            break;
        }
        if (w >= 3 && h >= 3) {
            g.setStroke(RIM);
            g.setPaint(new GradientPaint(x, y, new Color(235, 248, 255, material == Material.WELL ? 24 : 94),
                x + w*.2f, y + h, new Color(196, 230, 255, 22)));
            g.draw(new RoundRectangle2D.Float(x+.5f, y+.5f, w-1, h-1, d, d));
        }
    }

    private static void pool(Graphics2D g, Shape shape, float x, float y, float radius, int rgb, int alpha) {
        g.setPaint(new RadialGradientPaint(x, y, radius, POOL_STOPS, new Color[] {
            new Color(rgb | (alpha << 24), true),
            new Color(rgb | ((alpha / 3) << 24), true),
            new Color(rgb, true)
        }));
        g.fill(shape);
    }

    static final class Surface {
        private BufferedImage image;
        private Material material;
        private float width, height, radius;
        private int base, density;

        private BufferedImage raster(Material material, float w, float h, float r, int base, int density) {
            if (this.image == null || this.material != material || this.width != w || this.height != h ||
                this.radius != r || this.base != base || this.density != density) {
                this.material = material;
                this.width = w;
                this.height = h;
                this.radius = r;
                this.base = base;
                this.density = density;
                this.image = new BufferedImage((int) Math.ceil(w*density), (int) Math.ceil(h*density),
                    BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D g = this.image.createGraphics();
                try {
                    g.scale(density, density);
                    paint(g, material, 0, 0, w, h, r, base);
                } finally {
                    g.dispose();
                }
            }
            return this.image;
        }
    }
}
