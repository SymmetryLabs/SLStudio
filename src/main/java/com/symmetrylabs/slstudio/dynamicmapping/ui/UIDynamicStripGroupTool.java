package com.symmetrylabs.slstudio.dynamicmapping.ui;

import com.symmetrylabs.slstudio.SLStudioLX;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingConfig;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingController;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicStripGroups;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.UI2dComponent;
import heronarts.p3lx.ui.UI2dContainer;
import heronarts.p3lx.ui.UIObject;
import heronarts.p3lx.ui.component.UIButton;
import heronarts.p3lx.ui.component.UILabel;

import java.util.ArrayList;

/**
 * Live GROUPS tab: assign strips to groups, organized by Controller > Channel > Universe > Strip.
 */
public class UIDynamicStripGroupTool extends UI2dContainer {

    private final UI ui;
    private final DynamicMappingController controller;
    private final float panelW;

    private boolean rebuilding = false;

    public UIDynamicStripGroupTool(UI ui, DynamicMappingController controller, float x, float y, float w) {
        super(x, y, w, 1000);
        this.ui = ui;
        this.controller = controller;
        this.panelW = w;
        setLayout(UI2dContainer.Layout.NONE);

        rebuildRows();

        controller.addStructureListener(() -> {
            if (rebuilding) return;
            if (ui instanceof SLStudioLX.UI) {
                ((SLStudioLX.UI) ui).runAfterDraw(() -> {
                    if (!rebuilding) rebuildRows();
                });
            }
        });
    }

    private void rebuildRows() {
        rebuilding = true;
        try {
            for (UIObject child : new ArrayList<>(getChildren())) {
                ((UI2dComponent) child).removeFromContainer();
            }

            int numGroups = controller.stripGroups.numGroups;
            float curY = 0;

            new UILabel(0, curY, panelW - 100, 16)
                .setLabel("STRIP GROUPS (" + numGroups + " groups)")
                .setFont(ui.theme.getLabelFont())
                .setFontColor(ui.theme.getControlTextColor())
                .addToContainer(this);

            UIButton saveBtn = new UIButton(panelW - 96, curY, 92, 16) {
                @Override protected void onToggle(boolean active) {
                    if (rebuilding) return;
                    if (active) controller.saveGroupsToDisk();
                }
            };
            saveBtn.setMomentary(true).setLabel("Save Groups").addToContainer(this);
            curY += 20;

            final float rowH = 15f;
            final float btnW = Math.min(20f, (panelW - 150f) / Math.max(1, numGroups) - 2f);
            final float gap = 2f;

            int globalStrip = 0;
            DynamicStripGroups groups = controller.stripGroups;
            for (DynamicMappingConfig.ControllerConfig ctrl : controller.config.controllers) {
                // controller header
                new UILabel(0, curY, panelW - 4, 13)
                    .setLabel(ctrl.name + " (" + ctrl.ip + ")")
                    .setFontColor(0xFF77CCCC)
                    .addToContainer(this);
                curY += rowH;
                for (DynamicMappingConfig.ChannelConfig ch : ctrl.channels) {
                    new UILabel(6, curY, panelW - 10, 13)
                        .setLabel(ch.name)
                        .setFontColor(0xFFAAAAAA)
                        .addToContainer(this);
                    curY += rowH;
                    for (DynamicMappingConfig.UniverseConfig u : ch.universes) {
                        String uLabel = (u.label != null && !u.label.isEmpty()) ? " — " + u.label : "";
                        new UILabel(12, curY, panelW - 16, 13)
                            .setLabel("U" + u.universeNumber + uLabel)
                            .setFontColor(0xFF999999)
                            .addToContainer(this);
                        curY += rowH;
                        for (int si = 0; si < u.strips.size(); si++) {
                            final int stripIndex = globalStrip;
                            new UILabel(18, curY, 60, 12)
                                .setLabel("str " + (stripIndex + 1))
                                .setFontColor(0xFF888888)
                                .addToContainer(this);
                            float bx = 80;
                            for (int g = 0; g < numGroups; g++) {
                                final int group = g;
                                UIButton gBtn = new UIButton(bx, curY, btnW, 12) {
                                    @Override protected void onToggle(boolean active) {
                                        if (rebuilding) return;
                                        groups.setInGroup(stripIndex, group, active);
                                    }
                                };
                                gBtn.setMomentary(false)
                                    .setLabel("g" + (g + 1))
                                    .setActive(groups.isInGroup(stripIndex, g))
                                    .addToContainer(this);
                                bx += btnW + gap;
                            }
                            curY += rowH;
                            globalStrip++;
                        }
                    }
                }
            }

            if (globalStrip == 0) {
                new UILabel(4, curY, panelW - 8, 20)
                    .setLabel("No strips yet. Add controllers/strips in the MODEL tab.")
                    .setFontColor(0xFFAAAAAA)
                    .addToContainer(this);
                curY += 22;
            }

            setSize(panelW, curY + 8);
        } finally {
            rebuilding = false;
        }
    }
}
