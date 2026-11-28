package com.symmetrylabs.slstudio.dynamicmapping;

import com.symmetrylabs.shows.Show;
import com.symmetrylabs.slstudio.SLStudioLX;
import com.symmetrylabs.slstudio.dynamicmapping.ui.UIDynamicModelingTool;
import com.symmetrylabs.slstudio.dynamicmapping.ui.UIDynamicStripGroupTool;
import com.symmetrylabs.slstudio.model.SLModel;
import heronarts.lx.LX;
import heronarts.lx.LXChannel;

import java.io.File;

/**
 * Base class for fully-dynamic ArtNet/PixLite shows: live modeling, live output,
 * zero restarts. Subclasses provide file paths, group count, and legacy import options.
 */
public abstract class DynamicShowBase implements Show {

    /** The most recently constructed dynamic show's controller — lets legacy
     *  pattern/effect wrappers bind to the active show's live state. */
    public static volatile DynamicMappingController activeController;

    protected final DynamicMappingController controller;

    public DynamicStripIlluminator illuminator;
    public LXChannel illumChannel;

    private boolean cameraAutoFramedOnce = false;

    public DynamicShowBase(String showName, String mappingFilePath, String groupsFilePath,
                           int numGroups, DynamicMappingConfig.LegacyOptions legacyOptions) {
        this.controller = new DynamicMappingController(
            showName, new File(mappingFilePath), new File(groupsFilePath), numGroups, legacyOptions);
        activeController = this.controller;
    }

    public DynamicMappingController getController() {
        return controller;
    }

    @Override
    public SLModel buildModel() {
        controller.buildInitialModel();
        activeController = controller;
        return controller.currentModel;
    }

    /** Allows subclasses to instantiate their show-specific illuminator class for .lxp compat. */
    protected DynamicStripIlluminator createIlluminator(LX lx) {
        return new DynamicStripIlluminator(lx);
    }

    @Override
    public void setupLx(LX lx) {
        activeController = controller;
        controller.attachLx(lx);

        illumChannel = lx.engine.addChannel();
        illumChannel.label.setValue("StripIllum");
        illumChannel.fader.setValue(1.0);
        illumChannel.blendMode.setValue(0);  // index 0 = AddBlend
        illuminator = createIlluminator(lx);
        illumChannel.addPattern(illuminator);
        illumChannel.goPattern(illuminator);
    }

    @Override
    public void setupUi(SLStudioLX lx, SLStudioLX.UI ui) {
        UIDynamicModelingTool tool = new UIDynamicModelingTool(
            ui, lx, controller, 0, 0, ui.rightPane.model.getContentWidth());
        tool.addToContainer(ui.rightPane.model);

        UIDynamicStripGroupTool groupTool = new UIDynamicStripGroupTool(
            ui, controller, 0, 0, ui.rightPane.groups.getContentWidth());
        groupTool.addToContainer(ui.rightPane.groups);

        frameCamera(ui);
        // non-blank shows already have LEDs framed — never reset the user's camera later
        cameraAutoFramedOnce = (controller.currentModel != null && controller.currentModel.size > 0);

        // when starting blank, auto-frame the camera once the first strip appears
        controller.addStructureListener(() -> {
            ((SLStudioLX.UI) ui).runAfterDraw(() -> {
                if (!cameraAutoFramedOnce && lx.model != null && lx.model.size > 0) {
                    cameraAutoFramedOnce = true;
                    frameCamera(ui);
                }
            });
        });
    }

    protected void frameCamera(SLStudioLX.UI ui) {
        if (controller.currentModel == null) return;
        heronarts.lx.model.LXModel model = controller.currentModel;
        float cx = model.cx, cy = model.cy, cz = model.cz;
        float viewRadius = Math.max(model.xRange, Math.max(model.yRange, model.zRange)) * 0.75f;
        if (viewRadius < 100) viewRadius = 100;
        ui.preview.setRadiusBounds(1, Float.MAX_VALUE);
        ui.preview.setCenter(cx, cy, cz);
        ui.preview.setRadius(viewRadius);
        ui.preview.depth.setValue(2);
    }
}
