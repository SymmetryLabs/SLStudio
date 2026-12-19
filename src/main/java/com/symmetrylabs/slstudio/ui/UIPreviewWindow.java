package com.symmetrylabs.slstudio.ui;

import com.symmetrylabs.slstudio.SLStudioLX;
import com.symmetrylabs.slstudio.dynamicmapping.ui.UITransformGizmo;
import heronarts.lx.parameter.BoundedParameter;
import heronarts.p3lx.P3LX;
import heronarts.p3lx.ui.UI3dContext;
import heronarts.p3lx.ui.component.UIGLPointCloud;
import processing.core.PConstants;
import processing.event.MouseEvent;

public class UIPreviewWindow extends UI3dContext {
    public final UIGLPointCloud pointCloud;
    public final UITransformGizmo gizmo;
    final BoundedParameter pointSize = new BoundedParameter("Pixel Size", 3, 1, 30)
        .setDescription("Size of LED points in the visualizer only, in pixels");

    // Gesture routing: a press either starts a gizmo manipulation (camera frozen for
    // the whole gesture) or a camera gesture. Plain clicks (press+release with barely
    // any movement) select/deselect strips without disturbing camera drags.
    private boolean gizmoGesture = false;
    private float pressX, pressY;
    private static final float CLICK_SLOP_PX = 4f;

    public UIPreviewWindow(SLStudioLX.UI ui, P3LX lx, int x, int y, int w, int h) {
        super(ui, x, y, w, h);

        addComponent(this.pointCloud = (UIGLPointCloud) new UIGLPointCloud(lx).setPointSize(getPointSize()));
        pointSize.addListener(p -> pointCloud.setPointSize(getPointSize()));
        addComponent(this.gizmo = new UITransformGizmo(ui, this));
        setCenter(lx.model.cx, lx.model.cy, lx.model.cz);
        setRadius(lx.model.rMax * 1.5f);
        setDescription("Preview Window: Displays the main output, or the channels/groups with CUE enabled. Click a strip to edit it with the transform gizmo.");
    }

    public float getPointSize() {
        return pointSize.getValuef();
    }

    public void setPointSize(float size) {
        pointSize.setValue(size);
    }

    @Override
    protected void onResize() {
        this.pointCloud.loadShader();
    }

    @Override
    public void onMousePressed(MouseEvent mouseEvent, float mx, float my) {
        pressX = mx;
        pressY = my;
        gizmoGesture = false;
        boolean cameraModifier = mouseEvent.isMetaDown() || mouseEvent.isControlDown()
            || mouseEvent.isShiftDown() || mouseEvent.isAltDown();
        if (!cameraModifier && mouseEvent.getButton() == PConstants.LEFT && gizmo.isActive() && gizmo.hasSelection()) {
            UITransformGizmo.Handle handle = gizmo.hitHandle(mx, my);
            if (handle != null) {
                gizmo.beginDrag(handle, mx, my);
                if (gizmo.isDragging()) {
                    gizmoGesture = true;
                    return;   // camera never sees this gesture
                }
            }
        }
        super.onMousePressed(mouseEvent, mx, my);
    }

    @Override
    public void onMouseDragged(MouseEvent mouseEvent, float mx, float my, float dx, float dy) {
        if (gizmoGesture) {
            gizmo.dragTo(mx, my);
            return;
        }
        super.onMouseDragged(mouseEvent, mx, my, dx, dy);
    }

    @Override
    public void onMouseReleased(MouseEvent mouseEvent, float mx, float my) {
        if (gizmoGesture) {
            gizmo.endDrag();
            gizmoGesture = false;
            return;
        }
        super.onMouseReleased(mouseEvent, mx, my);
        // Click (not drag) with no camera modifiers: select the strip under the mouse,
        // or clear the selection when empty space was clicked.
        boolean cameraModifier = mouseEvent.isMetaDown() || mouseEvent.isControlDown()
            || mouseEvent.isShiftDown() || mouseEvent.isAltDown();
        if (!cameraModifier && mouseEvent.getButton() == PConstants.LEFT && gizmo.isActive()) {
            float moved = (float) Math.sqrt((mx - pressX) * (mx - pressX) + (my - pressY) * (my - pressY));
            if (moved <= CLICK_SLOP_PX) {
                int hit = gizmo.pickStrip(mx, my);
                if (hit >= 0) {
                    gizmo.selectStrip(hit);
                } else {
                    gizmo.clearSelection();
                }
            }
        }
    }
}
