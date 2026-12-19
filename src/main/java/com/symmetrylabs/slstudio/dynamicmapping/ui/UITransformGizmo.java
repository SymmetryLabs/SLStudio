package com.symmetrylabs.slstudio.dynamicmapping.ui;

import java.util.List;

import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingConfig;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingController;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicShowBase;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicStripsModel;
import com.symmetrylabs.slstudio.model.Strip;

import heronarts.lx.model.LXPoint;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.UI3dComponent;
import processing.core.PConstants;
import processing.core.PGraphics;

/**
 * Interactive transform gizmo for strips in the 3D preview: click a strip to select
 * it, then drag the axis arrows to translate it or the rings to rotate it. Edits are
 * written straight into the live DynamicMappingConfig (tx/ty/tz/az/rx/ry) through the
 * same instant-update path the numeric modeling tool uses, so output updates live and
 * persists with the normal mapping save.
 *
 * Hit-testing is screen-space: during its own draw (inside the camera-transformed
 * scene) the gizmo caches screen projections of strips and of its own handles, then
 * compares mouse positions against those. The 3D context renders into a sub-buffer
 * whose coordinate space matches the localized mouse coordinates exactly.
 */
public class UITransformGizmo extends UI3dComponent {

    /** Gizmo handle identifiers: axis index 0=X 1=Y 2=Z. */
    public static class Handle {
        public final boolean rotate;   // false = translate arrow, true = rotation ring
        public final int axis;
        public Handle(boolean rotate, int axis) {
            this.rotate = rotate;
            this.axis = axis;
        }
    }

    private static final float GIZMO_PX = 74;          // arrow length in screen pixels
    private static final float RING_SCALE = 0.78f;     // ring radius as fraction of arrow length
    private static final int RING_SEGMENTS = 56;
    private static final float ARROW_GRAB_PX = 9f;
    private static final float RING_GRAB_PX = 11f;
    private static final float STRIP_PICK_PX = 13f;
    private static final int STRIP_PICK_SAMPLES = 5;

    private static final int COL_X = 0xffe05555;
    private static final int COL_Y = 0xff3fc06c;
    private static final int COL_Z = 0xff4f8cff;
    private static final int COL_HOT = 0xffffc040;
    private static final int COL_SELECT = 0xffffffff;

    private static final float[][] AXES = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};

    private final DynamicMappingController controller;
    private final com.symmetrylabs.slstudio.ui.UIPreviewWindow preview;

    // ---- selection ------------------------------------------------------------------
    private String selectedStripId = null;
    private int selectedStripIndex = -1;   // resolved each frame by id

    // ---- per-frame screen-projection cache -------------------------------------------
    // strips: for each strip entry, up to STRIP_PICK_SAMPLES projected sample points
    private float[][] stripProjX = new float[0][];
    private float[][] stripProjY = new float[0][];
    private int stripProjCount = 0;
    // gizmo handles
    private final float[] originSX = new float[1];
    private final float[] originSY = new float[1];
    private final float[][] arrowTipSX = new float[3][1];
    private final float[][] arrowTipSY = new float[3][1];
    private final float[][] ringSX = new float[3][RING_SEGMENTS + 1];
    private final float[][] ringSY = new float[3][RING_SEGMENTS + 1];
    private boolean handlesCached = false;

    // scale: world units corresponding to GIZMO_PX screen pixels at the strip origin
    private float gizmoWorldScale = 1f;

    // ---- active drag ------------------------------------------------------------------
    private Handle dragHandle = null;
    private float dragStartMouseX, dragStartMouseY;
    // translate-drag snapshot
    private float dragStartTx, dragStartTy, dragStartTz;
    private float dragAxisScreenX, dragAxisScreenY;      // unit screen vector of the axis
    private float dragWorldPerPixel;
    // rotate-drag snapshot
    private double dragStartAngle;
    private double[][] dragStartRot;
    private float dragCenterSX, dragCenterSY;
    private int dragRotSign = 1;
    private double dragRotAccum = 0;

    public UITransformGizmo(UI ui, com.symmetrylabs.slstudio.ui.UIPreviewWindow preview) {
        this.controller = DynamicShowBase.activeController;
        this.preview = preview;
        setVisible(true);
    }

    public boolean isActive() {
        return controller != null && controller.currentModel != null;
    }

    public int getSelectedStripIndex() {
        return selectedStripIndex;
    }

    public void clearSelection() {
        selectedStripId = null;
        selectedStripIndex = -1;
    }

    public boolean hasSelection() {
        return selectedStripIndex >= 0;
    }

    public void selectStrip(int globalStripIndex) {
        DynamicStripsModel.StripEntry entry = entryAt(globalStripIndex);
        if (entry != null) {
            selectedStripId = entry.ref.strip.id;
            selectedStripIndex = globalStripIndex;
        }
    }

    private DynamicStripsModel.StripEntry entryAt(int index) {
        if (!isActive() || index < 0) return null;
        return controller.currentModel.getStripEntry(index);
    }

    /**
     * The live, canonical strip config for a model entry. NOTE: entry.ref.strip is the model's
     * snapshot copy — writes to it are overwritten by the controller's snapshot-to-live sync.
     * All transform edits must go through the live config found here (the same objects the
     * numeric modeling tool edits), which is also what updateStripGeometry reads back.
     */
    private DynamicMappingConfig.StripConfig liveStrip(DynamicStripsModel.StripEntry entry) {
        if (entry == null) {
            return null;
        }
        String id = entry.ref.strip.id;
        for (DynamicMappingConfig.StripRef ref : controller.config.allStrips()) {
            if (ref.strip.id.equals(id)) {
                return ref.strip;
            }
        }
        return null;
    }

    /** Re-resolves the selection by strip id; drops it if the strip no longer exists. */
    private void validateSelection() {
        if (selectedStripId == null) {
            selectedStripIndex = -1;
            return;
        }
        if (!isActive()) {
            selectedStripIndex = -1;
            return;
        }
        selectedStripIndex = controller.currentModel.findStripIndexById(selectedStripId);
        if (selectedStripIndex < 0) {
            selectedStripId = null;
        }
    }

    // ---- drawing ----------------------------------------------------------------------

    @Override
    protected void onDraw(UI ui, PGraphics pg) {
        cacheStripProjections(pg);
        validateSelection();
        handlesCached = false;
        if (selectedStripIndex < 0) {
            return;
        }
        DynamicStripsModel.StripEntry entry = entryAt(selectedStripIndex);
        if (entry == null) {
            return;
        }
        DynamicMappingConfig.StripConfig cfg = entry.ref.strip;

        // highlight the selected strip itself
        pg.hint(PConstants.DISABLE_DEPTH_TEST);
        pg.pushMatrix();
        pg.stroke(COL_SELECT);
        pg.strokeWeight(4);
        List<LXPoint> pts = entry.strip.getPoints();
        int n = pts.size();
        pg.noFill();
        pg.beginShape();
        for (int i = 0; i < n; i++) {
            LXPoint p = pts.get(i);
            pg.vertex(p.x, p.y, p.z);
        }
        pg.endShape();

        // calibrate world-per-pixel scale at the strip origin so the gizmo is constant-size
        float osx = pg.screenX(cfg.tx, cfg.ty, cfg.tz);
        float osy = pg.screenY(cfg.tx, cfg.ty, cfg.tz);
        float xsx = pg.screenX(cfg.tx + 1, cfg.ty, cfg.tz);
        float xsy = pg.screenY(cfg.tx + 1, cfg.ty, cfg.tz);
        float ppu = (float) Math.sqrt((xsx - osx) * (xsx - osx) + (xsy - osy) * (xsy - osy));
        if (ppu < 1e-5f) {
            pg.popMatrix();
            pg.hint(PConstants.ENABLE_DEPTH_TEST);
            return;
        }
        gizmoWorldScale = GIZMO_PX / ppu;

        originSX[0] = osx;
        originSY[0] = osy;

        pg.pushMatrix();
        pg.translate(cfg.tx, cfg.ty, cfg.tz);

        // center dot
        pg.fill(0xffffffff);
        pg.noStroke();
        pg.sphereDetail(6);
        pg.pushMatrix();
        pg.sphere(gizmoWorldScale * 0.055f);
        pg.popMatrix();
        pg.noFill();

        float arrowLen = gizmoWorldScale;
        float ringRadius = gizmoWorldScale * RING_SCALE;

        for (int axis = 0; axis < 3; axis++) {
            float ax = AXES[axis][0], ay = AXES[axis][1], az = AXES[axis][2];
            int col = axisColor(axis);
            boolean hotArrow = isHot(false, axis);
            boolean hotRing = isHot(true, axis);

            // arrow shaft
            pg.stroke(hotArrow ? COL_HOT : col);
            pg.strokeWeight(hotArrow ? 4 : 3);
            pg.line(0, 0, 0, ax * arrowLen, ay * arrowLen, az * arrowLen);
            // arrowhead cone
            drawCone(pg, ax, ay, az, arrowLen, col, hotArrow);
            arrowTipSX[axis][0] = pg.screenX(ax * arrowLen, ay * arrowLen, az * arrowLen);
            arrowTipSY[axis][0] = pg.screenY(ax * arrowLen, ay * arrowLen, az * arrowLen);

            // rotation ring: circle in plane perpendicular to the axis
            pg.stroke(hotRing ? COL_HOT : col);
            pg.strokeWeight(hotRing ? 3 : 2);
            pg.noFill();
            pg.beginShape();
            for (int s = 0; s <= RING_SEGMENTS; s++) {
                double t = 2 * Math.PI * s / RING_SEGMENTS;
                float[] p = ringPoint(axis, Math.cos(t) * ringRadius, Math.sin(t) * ringRadius);
                pg.vertex(p[0], p[1], p[2]);
                ringSX[axis][s] = pg.screenX(p[0], p[1], p[2]);
                ringSY[axis][s] = pg.screenY(p[0], p[1], p[2]);
            }
            pg.endShape();
        }

        pg.popMatrix();
        pg.popMatrix();
        pg.hint(PConstants.ENABLE_DEPTH_TEST);
        handlesCached = true;
    }

    private void drawCone(PGraphics pg, float ax, float ay, float az, float tipDist, int col, boolean hot) {
        float coneLen = gizmoWorldScale * 0.22f;
        float coneR = gizmoWorldScale * 0.075f;
        float baseDist = tipDist - coneLen;
        // orthonormal basis around the axis
        float[] u = ortho(ax, ay, az);
        float[] v = cross(ax, ay, az, u[0], u[1], u[2]);
        pg.fill(hot ? COL_HOT : col);
        pg.noStroke();
        pg.beginShape(PConstants.TRIANGLE_FAN);
        pg.vertex(ax * tipDist, ay * tipDist, az * tipDist);
        for (int s = 0; s <= 10; s++) {
            double t = 2 * Math.PI * s / 10;
            float cx = (float) (Math.cos(t) * coneR), sx = (float) (Math.sin(t) * coneR);
            pg.vertex(
                ax * baseDist + u[0] * cx + v[0] * sx,
                ay * baseDist + u[1] * cx + v[1] * sx,
                az * baseDist + u[2] * cx + v[2] * sx);
        }
        pg.endShape();
        pg.noFill();
    }

    /** Point on the ring for the given axis: circle in the plane perpendicular to that axis. */
    private static float[] ringPoint(int axis, double c, double s) {
        switch (axis) {
        case 0: return new float[] {0, (float) c, (float) s};    // X ring in YZ plane
        case 1: return new float[] {(float) c, 0, (float) s};    // Y ring in XZ plane
        default: return new float[] {(float) c, (float) s, 0};   // Z ring in XY plane
        }
    }

    private static int axisColor(int axis) {
        return axis == 0 ? COL_X : axis == 1 ? COL_Y : COL_Z;
    }

    private boolean isHot(boolean rotate, int axis) {
        return dragHandle != null && dragHandle.rotate == rotate && dragHandle.axis == axis;
    }

    private static float[] ortho(float x, float y, float z) {
        // unit vector perpendicular to (x,y,z): cross with whichever reference is less parallel
        float[] c = Math.abs(x) < 0.9f ? cross(x, y, z, 1, 0, 0) : cross(x, y, z, 0, 1, 0);
        return norm(c[0], c[1], c[2]);
    }

    private static float[] norm(float x, float y, float z) {
        float len = (float) Math.sqrt(x * x + y * y + z * z);
        if (len < 1e-9f) {
            return new float[] {0, 1, 0};
        }
        return new float[] {x / len, y / len, z / len};
    }

    private static float[] cross(float ax, float ay, float az, float bx, float by, float bz) {
        return new float[] {ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
    }

    /** Projects sample points of every strip into the screen cache for picking. */
    private void cacheStripProjections(PGraphics pg) {
        if (!isActive()) {
            stripProjCount = 0;
            return;
        }
        List<DynamicStripsModel.StripEntry> entries = controller.currentModel.stripEntries;
        int count = entries.size();
        if (stripProjX.length < count) {
            stripProjX = new float[count][STRIP_PICK_SAMPLES];
            stripProjY = new float[count][STRIP_PICK_SAMPLES];
        }
        stripProjCount = count;
        for (int i = 0; i < count; i++) {
            List<LXPoint> pts = entries.get(i).strip.getPoints();
            int n = pts.size();
            if (n == 0) {
                for (int s = 0; s < STRIP_PICK_SAMPLES; s++) {
                    stripProjX[i][s] = Float.NaN;
                    stripProjY[i][s] = Float.NaN;
                }
                continue;
            }
            for (int s = 0; s < STRIP_PICK_SAMPLES; s++) {
                LXPoint p = pts.get(s * (n - 1) / (STRIP_PICK_SAMPLES - 1));
                stripProjX[i][s] = pg.screenX(p.x, p.y, p.z);
                stripProjY[i][s] = pg.screenY(p.x, p.y, p.z);
            }
        }
    }

    // ---- picking / hit-testing ----------------------------------------------------------

    /**
     * Returns the global strip index whose projected samples pass closest to (mx, my),
     * or -1 when nothing is within the pick threshold.
     */
    public int pickStrip(float mx, float my) {
        int best = -1;
        float bestDist = STRIP_PICK_PX;
        for (int i = 0; i < stripProjCount; i++) {
            for (int s = 0; s < STRIP_PICK_SAMPLES; s++) {
                float dx = stripProjX[i][s] - mx;
                float dy = stripProjY[i][s] - my;
                if (Float.isNaN(dx)) {
                    continue;
                }
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d < bestDist) {
                    bestDist = d;
                    best = i;
                }
            }
        }
        return best;
    }

    /**
     * Hit-tests the gizmo handles. Rings win over arrows when overlapping. Returns null
     * when no handle is within grab range.
     */
    public Handle hitHandle(float mx, float my) {
        if (!handlesCached || selectedStripIndex < 0) {
            return null;
        }
        // rings first
        for (int axis = 0; axis < 3; axis++) {
            for (int s = 0; s < RING_SEGMENTS; s++) {
                float d = distToSegment(mx, my,
                    ringSX[axis][s], ringSY[axis][s], ringSX[axis][s + 1], ringSY[axis][s + 1]);
                if (d < RING_GRAB_PX) {
                    return new Handle(true, axis);
                }
            }
        }
        for (int axis = 0; axis < 3; axis++) {
            float d = distToSegment(mx, my, originSX[0], originSY[0], arrowTipSX[axis][0], arrowTipSY[axis][0]);
            if (d < ARROW_GRAB_PX) {
                return new Handle(false, axis);
            }
        }
        return null;
    }

    private static float distToSegment(float px, float py, float x1, float y1, float x2, float y2) {
        float dx = x2 - x1, dy = y2 - y1;
        float len2 = dx * dx + dy * dy;
        float t = len2 < 1e-9f ? 0 : Math.max(0, Math.min(1, ((px - x1) * dx + (py - y1) * dy) / len2));
        float cx = x1 + t * dx - px;
        float cy = y1 + t * dy - py;
        return (float) Math.sqrt(cx * cx + cy * cy);
    }

    // ---- dragging ------------------------------------------------------------------------

    public boolean isDragging() {
        return dragHandle != null;
    }

    public void beginDrag(Handle handle, float mx, float my) {
        DynamicStripsModel.StripEntry entry = entryAt(selectedStripIndex);
        DynamicMappingConfig.StripConfig cfg = liveStrip(entry);
        if (cfg == null) {
            return;
        }
        this.dragHandle = handle;
        this.dragStartMouseX = mx;
        this.dragStartMouseY = my;
        this.dragRotAccum = 0;
        if (!handle.rotate) {
            dragStartTx = cfg.tx;
            dragStartTy = cfg.ty;
            dragStartTz = cfg.tz;
            // unit screen vector along the axis + world-per-pixel at drag start
            float tx = arrowTipSX[handle.axis][0] - originSX[0];
            float ty = arrowTipSY[handle.axis][0] - originSY[0];
            float len = (float) Math.sqrt(tx * tx + ty * ty);
            if (len < 1e-4f) {
                dragHandle = null;
                return;
            }
            dragAxisScreenX = tx / len;
            dragAxisScreenY = ty / len;
            dragWorldPerPixel = gizmoWorldScale / len;
        } else {
            dragCenterSX = originSX[0];
            dragCenterSY = originSY[0];
            dragStartAngle = Math.atan2(my - dragCenterSY, mx - dragCenterSX);
            dragStartRot = composeRot(cfg.rx, cfg.ry, cfg.az);
            // Positive rotation about an axis appears counter-clockwise when the axis points
            // toward the viewer (right-hand rule). Screen atan2 angles increase clockwise,
            // so the world-space angle is the mouse angle scaled by the facing sign.
            dragRotSign = 1;
            if (preview != null) {
                processing.core.PVector eye = preview.getEye();
                processing.core.PVector center = preview.getCenter();
                float vx = center.x - eye.x, vy = center.y - eye.y, vz = center.z - eye.z;
                float[] a = AXES[handle.axis];
                float facing = a[0] * vx + a[1] * vy + a[2] * vz;
                dragRotSign = facing >= 0 ? 1 : -1;
            }
        }
    }

    public void dragTo(float mx, float my) {
        if (dragHandle == null) {
            return;
        }
        DynamicStripsModel.StripEntry entry = entryAt(selectedStripIndex);
        DynamicMappingConfig.StripConfig cfg = liveStrip(entry);
        if (cfg == null) {
            endDrag();
            return;
        }
        if (!dragHandle.rotate) {
            float dx = mx - dragStartMouseX;
            float dy = my - dragStartMouseY;
            float along = dx * dragAxisScreenX + dy * dragAxisScreenY;
            float world = along * dragWorldPerPixel;
            float[] axis = AXES[dragHandle.axis];
            cfg.tx = dragStartTx + axis[0] * world;
            cfg.ty = dragStartTy + axis[1] * world;
            cfg.tz = dragStartTz + axis[2] * world;
        } else {
            double angle = Math.atan2(my - dragCenterSY, mx - dragCenterSX);
            double delta = angle - dragStartAngle;
            // wrap into +-PI
            while (delta > Math.PI) delta -= 2 * Math.PI;
            while (delta < -Math.PI) delta += 2 * Math.PI;
            dragRotAccum = delta;
            double theta = Math.toDegrees(delta) * dragRotSign;
            double[][] rotated = mulRot(rotAxisMatrix(dragHandle.axis, theta), dragStartRot);
            float[] euler = decomposeRot(rotated);
            cfg.rx = euler[0];
            cfg.ry = euler[1];
            cfg.az = euler[2];
        }
        controller.updateStripGeometry(selectedStripIndex);
    }

    public void endDrag() {
        if (dragHandle != null) {
            DynamicMappingConfig.StripConfig cfg = liveStrip(entryAt(selectedStripIndex));
            if (cfg != null) {
            }
        }
        dragHandle = null;
    }

    // ---- rotation matrix helpers (verified numerically against LXTransform conventions) ---
    // R = Rx(-rx) * Ry(-ry) * Rz(-az), angles in degrees — same composition as DynamicStripsModel.

    static double[][] composeRot(double rxDeg, double ryDeg, double azDeg) {
        double a = Math.toRadians(-rxDeg), b = Math.toRadians(-ryDeg), c = Math.toRadians(-azDeg);
        double ca = Math.cos(a), sa = Math.sin(a);
        double cb = Math.cos(b), sb = Math.sin(b);
        double cc = Math.cos(c), sc = Math.sin(c);
        return new double[][] {
            { cb * cc,               -cb * sc,               sb     },
            { ca * sc + sa * sb * cc, ca * cc - sa * sb * sc, -sa * cb },
            { sa * sc - ca * sb * cc, sa * cc + ca * sb * sc,  ca * cb },
        };
    }

    /** Returns {rx, ry, az} in degrees, normalized to +-180. */
    static float[] decomposeRot(double[][] R) {
        double sb = Math.max(-1, Math.min(1, R[0][2]));
        double b = Math.asin(sb);
        double cb = Math.cos(b);
        double a, c;
        if (Math.abs(cb) > 1e-6) {
            a = Math.atan2(-R[1][2], R[2][2]);
            c = Math.atan2(-R[0][1], R[0][0]);
        } else {
            a = 0;
            c = Math.atan2(R[1][0], R[1][1]);
        }
        return new float[] {
            norm180((float) -Math.toDegrees(a)),
            norm180((float) -Math.toDegrees(b)),
            norm180((float) -Math.toDegrees(c)),
        };
    }

    private static float norm180(float deg) {
        float d = deg % 360f;
        if (d > 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    static double[][] rotAxisMatrix(int axis, double thetaDeg) {
        double t = Math.toRadians(thetaDeg), ct = Math.cos(t), st = Math.sin(t);
        switch (axis) {
        case 0: return new double[][] {{1, 0, 0}, {0, ct, -st}, {0, st, ct}};
        case 1: return new double[][] {{ct, 0, st}, {0, 1, 0}, {-st, 0, ct}};
        default: return new double[][] {{ct, -st, 0}, {st, ct, 0}, {0, 0, 1}};
        }
    }

    static double[][] mulRot(double[][] A, double[][] B) {
        double[][] out = new double[3][3];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                for (int k = 0; k < 3; k++) {
                    out[i][j] += A[i][k] * B[k][j];
                }
            }
        }
        return out;
    }
}
