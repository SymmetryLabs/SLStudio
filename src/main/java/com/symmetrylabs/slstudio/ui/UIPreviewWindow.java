package com.symmetrylabs.slstudio.ui;

import com.symmetrylabs.slstudio.SLStudioLX;
import heronarts.lx.parameter.BoundedParameter;
import heronarts.p3lx.P3LX;
import heronarts.p3lx.ui.UI3dContext;
import heronarts.p3lx.ui.component.UIGLPointCloud;

public class UIPreviewWindow extends UI3dContext {
    public final UIGLPointCloud pointCloud;
    final BoundedParameter pointSize = new BoundedParameter("Pixel Size", 3, 1, 30)
        .setDescription("Size of LED points in the visualizer only, in pixels");

    public UIPreviewWindow(SLStudioLX.UI ui, P3LX lx, int x, int y, int w, int h) {
        super(ui, x, y, w, h);

        addComponent(this.pointCloud = (UIGLPointCloud) new UIGLPointCloud(lx).setPointSize(getPointSize()));
        pointSize.addListener(p -> pointCloud.setPointSize(getPointSize()));
        setCenter(lx.model.cx, lx.model.cy, lx.model.cz);
        setRadius(lx.model.rMax * 1.5f);
        setDescription("Preview Window: Displays the main output, or the channels/groups with CUE enabled");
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
}
