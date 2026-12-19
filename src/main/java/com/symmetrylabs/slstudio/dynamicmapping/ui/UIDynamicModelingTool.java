package com.symmetrylabs.slstudio.dynamicmapping.ui;

import com.symmetrylabs.slstudio.SLStudioLX;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingConfig;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicMappingController;
import com.symmetrylabs.slstudio.dynamicmapping.DynamicStripIlluminator;
import heronarts.lx.LXChannel;
import heronarts.lx.LXPattern;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.UI2dComponent;
import heronarts.p3lx.ui.UI2dContainer;
import heronarts.p3lx.ui.UIObject;
import heronarts.p3lx.ui.UITabFocus;
import heronarts.p3lx.ui.component.UIButton;
import heronarts.p3lx.ui.component.UIDoubleBox;
import heronarts.p3lx.ui.component.UILabel;
import heronarts.p3lx.ui.component.UITextBox;
import processing.core.PConstants;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Real-time hierarchical modeling UI: PixLite / Controller > Channel > Universe > Strip.
 * All edits apply live — no restarts.
 */
public class UIDynamicModelingTool extends UI2dContainer {

    public static final String[] COLUMN_LABELS = { "tx", "ty", "tz", "az", "rx", "ry", "px", "d", "cv", "grb", "cir", "dia", "+/-", "lit", "grp", "blk" };

    private final UI ui;
    private final SLStudioLX lx;
    private final DynamicMappingController controller;
    private final float panelW;

    private UILabel statsLabel;
    private UILabel saveStatusLabel;
    private UIButton gridBtn;
    private UI2dContainer contentContainer;
    private UI2dContainer gridOverview;
    private boolean gridVisible = true;
    private boolean gridToggledByUser = false;

    /** strip indices (global) selected for grouped dragging */
    private final Set<Integer> groupedStrips = new HashSet<>();
    private boolean propagatingGroup = false;

    /** currently illuminated strip (-1 = none) */
    private int illuminatedStrip = -1;
    private UIButton activeLitButton = null;

    private boolean rebuildingUi = false;
    private long saveStatusMillis = 0;

    /** globalStripIndex → per-column visible input boxes; rebuilt by rebuildContent() */
    private final java.util.Map<Integer, UIDoubleBox[]> visibleStripBoxes = new java.util.HashMap<>();

    /** true while refreshVisibleBoxes() pushes config values into boxes — their onValueChange must not treat those as user edits */
    private boolean syncingBoxes = false;

    /**
     * Pushes live config values into the visible numeric boxes that have drifted — e.g. after
     * the preview transform gizmo moved a strip. Boxes whose value already matches are untouched
     * (so a user's in-progress box edit is never disturbed: box-driven edits write the same values
     * into the config, meaning anything the user is actively editing already matches and is skipped).
     */
    private void refreshVisibleBoxes() {
        if (rebuildingUi || syncingBoxes) return;
        syncingBoxes = true;
        try {
            for (java.util.Map.Entry<Integer, UIDoubleBox[]> e : visibleStripBoxes.entrySet()) {
                DynamicMappingConfig.StripConfig s = stripByGlobalIndex(e.getKey());
                if (s == null) continue;
                UIDoubleBox[] boxes = e.getValue();
                for (int col = 0; col < boxes.length; col++) {
                    UIDoubleBox box = boxes[col];
                    if (box == null) continue;
                    double v = stripColValue(s, col);
                    if (Math.abs(box.getValue() - v) > 1e-9) {
                        box.setValue(v);
                    }
                }
            }
        } finally {
            syncingBoxes = false;
        }
    }

    public UIDynamicModelingTool(UI ui, SLStudioLX lx, DynamicMappingController controller, float x, float y, float w) {
        super(x, y, w, 2000);
        this.ui = ui;
        this.lx = lx;
        this.controller = controller;
        this.panelW = w;
        setLayout(UI2dContainer.Layout.NONE);

        buildHeader();
        rebuildContent();

        controller.addStructureListener(() -> scheduleUiRebuild());
        // NOTE: no geometry-driven UI rebuild — rebuilding the UI mid-drag would destroy the
        // UIDoubleBox being dragged. Visible boxes are updated in-place instead, both for
        // edits through this panel and for external geometry edits (the preview gizmo).
        controller.addGeometryListener(() -> refreshVisibleBoxes());
    }

    private void scheduleUiRebuild() {
        if (rebuildingUi) return;
        if (ui instanceof SLStudioLX.UI) {
            ((SLStudioLX.UI) ui).runAfterDraw(() -> {
                if (!rebuildingUi) {
                    rebuildContent();
                }
            });
        }
    }

    // ── Header ────────────────────────────────────────────────────────────────

    private float headerBottom;

    private void buildHeader() {
        rebuildingUi = true;
        try {
        float curY = 0f;
        new UILabel(0, curY, panelW - 10, 16)
            .setLabel(controller.showName.toUpperCase() + " MAPPER")
            .setFont(ui.theme.getLabelFont())
            .setFontColor(ui.theme.getControlTextColor())
            .addToContainer(this);
        curY += 17;

        statsLabel = new UILabel(0, curY, panelW - 10, 13);
        statsLabel.setLabel("").setFontColor(0xFFAAAAAA);
        statsLabel.addToContainer(this);
        curY += 15;

        // action bar
        final float btnH = 17f;
        float bx = 0;
        UIButton addCtrl = new UIButton(bx, curY, 76, btnH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) {
                    controller.addController("PixLite " + (controller.config.controllers.size() + 1),
                        controller.config.nextDefaultIp());
                }
            }
        };
        addCtrl.setMomentary(true).setLabel("+ Controller").addToContainer(this);
        bx += 78;

        gridBtn = new UIButton(bx, curY, 44, btnH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                gridToggledByUser = true;
                gridVisible = active;
                rebuildContent();
            }
        };
        gridBtn.setMomentary(false).setLabel("Grid").setActive(gridVisible).addToContainer(this);
        bx += 46;

        UIButton expandBtn = new UIButton(bx, curY, 58, btnH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) {
                    for (DynamicMappingConfig.ControllerConfig c : controller.config.controllers) {
                        c.collapsed = false;
                        for (DynamicMappingConfig.ChannelConfig ch : c.channels) {
                            ch.collapsed = false;
                            for (DynamicMappingConfig.UniverseConfig u : ch.universes) {
                                u.collapsed = false;
                            }
                        }
                    }
                    rebuildContent();
                }
            }
        };
        expandBtn.setMomentary(true).setLabel("Expand").addToContainer(this);
        bx += 60;

        UIButton collapseBtn = new UIButton(bx, curY, 62, btnH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) {
                    for (DynamicMappingConfig.ControllerConfig c : controller.config.controllers) {
                        c.collapsed = true;
                    }
                    rebuildContent();
                }
            }
        };
        collapseBtn.setMomentary(true).setLabel("Collapse").addToContainer(this);
        bx += 64;

        UIButton saveBtn = new UIButton(bx, curY, 44, btnH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) {
                    controller.saveMappingToDisk();
                    controller.saveGroupsToDisk();
                    saveStatusLabel.setLabel("Saved");
                    saveStatusMillis = System.currentTimeMillis();
                }
            }
        };
        saveBtn.setMomentary(true).setLabel("Save").addToContainer(this);
        bx += 48;

        saveStatusLabel = new UILabel(bx, curY + 2, 60, 13);
        saveStatusLabel.setLabel("").setFontColor(0xFF88CC88);
        saveStatusLabel.addToContainer(this);
        curY += btnH + 4;

        // quick overview grid container (rebuilt in rebuildContent)
        gridOverview = new UI2dContainer(0, curY, panelW, 10);
        gridOverview.setLayout(UI2dContainer.Layout.NONE);
        gridOverview.addToContainer(this);

        headerBottom = curY;
        } finally {
            rebuildingUi = false;
        }
    }

    // ── Content rebuild ───────────────────────────────────────────────────────

    private void rebuildContent() {
        rebuildingUi = true;
        try {
            visibleStripBoxes.clear();
            activeLitButton = null;
            // clear "Saved" status after 2s
            if (saveStatusMillis > 0 && System.currentTimeMillis() - saveStatusMillis > 2000) {
                saveStatusLabel.setLabel("");
                saveStatusMillis = 0;
            }

            // stats
            DynamicMappingConfig config = controller.config;
            int nCh = 0;
            for (DynamicMappingConfig.ControllerConfig c : config.controllers) nCh += c.channels.size();
            statsLabel.setLabel(config.controllers.size() + " ctrl | " + nCh + " ch | "
                + config.totalUniverseCount() + " U | " + config.totalStripCount() + " str | "
                + config.totalPixelCount() + " LEDs");

            // remove old content container
            if (contentContainer != null) {
                contentContainer.removeFromContainer();
                contentContainer = null;
            }
            if (gridOverview != null) {
                for (UIObject child : new ArrayList<>(gridOverview.getChildren())) {
                    ((UI2dComponent) child).removeFromContainer();
                }
            }

            // default grid visibility: hidden when 0 or > 96 universes
            if (!gridToggledByUser) {
                gridVisible = config.totalUniverseCount() > 0 && config.totalUniverseCount() <= 96;
                if (gridBtn != null) {
                    gridBtn.setActive(gridVisible);
                }
            }

            float gridH = 0;
            if (gridVisible) {
                gridH = buildOverviewGrid(headerBottom);
            }
            gridOverview.setY(headerBottom);
            gridOverview.setSize(panelW, Math.max(1, gridH));
            float curY = headerBottom + gridH;

            contentContainer = new UI2dContainer(0, curY + 2, panelW, 10);
            contentContainer.setLayout(UI2dContainer.Layout.NONE);
            contentContainer.addToContainer(this);

            float contentHeight = buildHierarchy(contentContainer);
            contentContainer.setSize(panelW, Math.max(1, contentHeight));

            float totalHeight = curY + 2 + contentHeight + 10;
            setSize(panelW, totalHeight);
        } finally {
            rebuildingUi = false;
        }
    }

    /** Quick per-universe overview grid: mute toggle + strip-count box.
     *  Children are laid out in gridOverview-local coordinates; returns the local grid height. */
    private float buildOverviewGrid(float startY) {
        List<DynamicMappingConfig.UniverseRef> universes = controller.config.allUniverses();
        if (universes.isEmpty()) return 0;

        final float cellW = 24f, gap = 2f, muteH = 13f, boxH = 14f;
        final float cellH = muteH + boxH + gap;
        int cols = (int) Math.max(1, (panelW + gap) / (cellW + gap));
        float gridH = 0;
        for (int i = 0; i < universes.size(); i++) {
            DynamicMappingConfig.UniverseRef uref = universes.get(i);
            int col = i % cols;
            int row = i / cols;
            float cx = col * (cellW + gap);
            float cy = row * cellH;

            final DynamicMappingConfig.UniverseConfig u = uref.universe;
            UIButton muteBtn = new UIButton(cx, cy, cellW, muteH) {
                @Override protected void onToggle(boolean active) {
                    if (rebuildingUi) return;
                    u.enabled = active;
                    controller.applyOutputAttributesNow();
                }
            };
            muteBtn.setMomentary(false).setLabel("U" + u.universeNumber).setActive(u.enabled).addToContainer(gridOverview);

            TabbableTextBox countBox = new TabbableTextBox(cx, cy + muteH, cellW, boxH) {
                @Override protected void onValueChange(String value) {
                    if (rebuildingUi) return;
                    try {
                        int count = Math.max(0, Integer.parseInt(value.trim()));
                        controller.setUniverseStripCount(u.id, count);
                    } catch (NumberFormatException ignored) { }
                }
            };
            countBox.setValue(String.valueOf(u.strips.size()));
            countBox.addToContainer(gridOverview);
            gridH = Math.max(gridH, cy + cellH);
        }
        return gridH + 2;
    }

    /** Builds controller/channel/universe/strip hierarchy. Returns content height. */
    private float buildHierarchy(UI2dContainer parent) {
        DynamicMappingConfig config = controller.config;
        if (config.controllers.isEmpty()) {
            new UILabel(4, 4, panelW - 8, 30)
                .setLabel("No controllers configured. Click '+ Controller' to add a PixLite / ArtNet controller.")
                .setFontColor(0xFFAAAAAA)
                .addToContainer(parent);
            return 40;
        }

        float curY = 2;
        for (int ci = 0; ci < config.controllers.size(); ci++) {
            DynamicMappingConfig.ControllerConfig ctrl = config.controllers.get(ci);
            curY = buildController(parent, ctrl, curY);
        }
        return curY + 4;
    }

    private float buildController(UI2dContainer parent, DynamicMappingConfig.ControllerConfig ctrl, float curY) {
        final float barH = 18f;
        // controller header bar (accent tint via label color)
        float x = 0;
        UIButton collapseBtn = new UIButton(x, curY, 14, barH) {
            @Override protected void onToggle(boolean active) {
                if (!active || rebuildingUi) return;
                ctrl.collapsed = !ctrl.collapsed;
                rebuildContent();
            }
        };
        collapseBtn.setMomentary(true).setLabel(ctrl.collapsed ? ">" : "v").addToContainer(parent);
        x += 15;

        UIButton enableBtn = new UIButton(x, curY, 30, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                ctrl.enabled = active;
                setLabel(active ? "ON" : "OFF");
                controller.applyOutputAttributesNow();
            }
        };
        enableBtn.setMomentary(false).setLabel(ctrl.enabled ? "ON" : "OFF").setActive(ctrl.enabled).addToContainer(parent);
        x += 31;

        TabbableTextBox nameBox = new TabbableTextBox(x, curY, 78, barH) {
            @Override protected void onValueChange(String value) {
                if (rebuildingUi) return;
                ctrl.name = value;
            }
        };
        nameBox.setValue(ctrl.name);
        nameBox.addToContainer(parent);
        x += 79;

        new UILabel(x, curY + 2, 14, 13).setLabel("IP:").setFontColor(0xFFAAAAAA).addToContainer(parent);
        x += 15;

        TabbableTextBox ipBox = new TabbableTextBox(x, curY, 84, barH) {
            @Override protected void onValueChange(String value) {
                if (rebuildingUi) return;
                ctrl.ip = value;
                controller.applyOutputAttributesNow();
            }
        };
        ipBox.setValue(ctrl.ip);
        ipBox.addToContainer(parent);
        x += 85;

        UIButton addChBtn = new UIButton(x, curY, 32, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) controller.addChannel(ctrl.id, null, true);
            }
        };
        addChBtn.setMomentary(true).setLabel("+Ch").addToContainer(parent);
        x += 33;

        UIButton removeBtn = new UIButton(x, curY, 20, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) controller.removeController(ctrl.id);
            }
        };
        removeBtn.setMomentary(true).setLabel("X").addToContainer(parent);

        curY += barH + 1;

        if (!ctrl.collapsed) {
            for (DynamicMappingConfig.ChannelConfig ch : ctrl.channels) {
                curY = buildChannel(parent, ctrl, ch, curY);
            }
        }
        return curY + 2;
    }

    private float buildChannel(UI2dContainer parent, DynamicMappingConfig.ControllerConfig ctrl,
                               DynamicMappingConfig.ChannelConfig ch, float curY) {
        final float barH = 18f;
        final float indent = 6f;
        float x = indent;

        UIButton collapseBtn = new UIButton(x, curY, 14, barH) {
            @Override protected void onToggle(boolean active) {
                if (!active || rebuildingUi) return;
                ch.collapsed = !ch.collapsed;
                rebuildContent();
            }
        };
        collapseBtn.setMomentary(true).setLabel(ch.collapsed ? ">" : "v").addToContainer(parent);
        x += 15;

        UIButton enableBtn = new UIButton(x, curY, 30, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                ch.enabled = active;
                setLabel(active ? "ON" : "OFF");
                controller.applyOutputAttributesNow();
            }
        };
        enableBtn.setMomentary(false).setLabel(ch.enabled ? "ON" : "OFF").setActive(ch.enabled).addToContainer(parent);
        x += 31;

        TabbableTextBox nameBox = new TabbableTextBox(x, curY, 70, barH) {
            @Override protected void onValueChange(String value) {
                if (rebuildingUi) return;
                ch.name = value;
            }
        };
        nameBox.setValue(ch.name);
        nameBox.addToContainer(parent);
        x += 71;

        new UILabel(x, curY + 2, 18, 13).setLabel("Ch#").setFontColor(0xFFAAAAAA).addToContainer(parent);
        x += 19;

        TabbableTextBox numBox = new TabbableTextBox(x, curY, 28, barH) {
            @Override protected void onValueChange(String value) {
                if (rebuildingUi) return;
                try {
                    ch.channelNumber = Integer.parseInt(value.trim());
                } catch (NumberFormatException ignored) { }
            }
        };
        numBox.setValue(String.valueOf(ch.channelNumber));
        numBox.addToContainer(parent);
        x += 29;

        UIButton addUBtn = new UIButton(x, curY, 30, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) controller.addUniverse(ctrl.id, ch.id);
            }
        };
        addUBtn.setMomentary(true).setLabel("+U").addToContainer(parent);
        x += 31;

        UIButton removeBtn = new UIButton(x, curY, 20, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) controller.removeChannel(ctrl.id, ch.id);
            }
        };
        removeBtn.setMomentary(true).setLabel("X").addToContainer(parent);

        curY += barH + 1;

        if (!ch.collapsed) {
            for (DynamicMappingConfig.UniverseConfig u : ch.universes) {
                curY = buildUniverse(parent, ctrl, ch, u, curY);
            }
        }
        return curY;
    }

    private float buildUniverse(UI2dContainer parent, DynamicMappingConfig.ControllerConfig ctrl,
                                DynamicMappingConfig.ChannelConfig ch, DynamicMappingConfig.UniverseConfig u, float curY) {
        final float barH = 18f;
        final float indent = 12f;
        float x = indent;

        UIButton collapseBtn = new UIButton(x, curY, 14, barH) {
            @Override protected void onToggle(boolean active) {
                if (!active || rebuildingUi) return;
                u.collapsed = !u.collapsed;
                rebuildContent();
            }
        };
        collapseBtn.setMomentary(true).setLabel(u.collapsed ? ">" : "v").addToContainer(parent);
        x += 15;

        UIButton enableBtn = new UIButton(x, curY, 30, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                u.enabled = active;
                setLabel(active ? "ON" : "OFF");
                controller.applyOutputAttributesNow();
            }
        };
        enableBtn.setMomentary(false).setLabel(u.enabled ? "ON" : "OFF").setActive(u.enabled).addToContainer(parent);
        x += 31;

        new UILabel(x, curY + 2, 10, 13).setLabel("U").setFontColor(0xFFAAAAAA).addToContainer(parent);
        x += 11;

        TabbableTextBox numBox = new TabbableTextBox(x, curY, 30, barH) {
            @Override protected void onValueChange(String value) {
                if (rebuildingUi) return;
                try {
                    u.universeNumber = Integer.parseInt(value.trim());
                    controller.applyOutputAttributesNow();
                } catch (NumberFormatException ignored) { }
            }
        };
        numBox.setValue(String.valueOf(u.universeNumber));
        numBox.addToContainer(parent);
        x += 31;

        // stats badge: strips + px/maxPx
        int pxCount = 0;
        for (DynamicMappingConfig.StripConfig s : u.strips) pxCount += Math.max(1, s.px);
        int maxPx = u.rgbw ? 128 : 170;
        int badgeColor = (pxCount > maxPx && !u.autoSpan) || pxCount > maxPx ? 0xFFFF6644 : 0xFFAAAAAA;
        if (pxCount <= maxPx) badgeColor = 0xFFAAAAAA;
        new UILabel(x, curY + 2, 66, 13)
            .setLabel(u.strips.size() + "s " + pxCount + "/" + maxPx)
            .setFontColor(badgeColor)
            .addToContainer(parent);
        x += 67;

        TabbableTextBox labelBox = new TabbableTextBox(x, curY, 80, barH) {
            @Override protected void onValueChange(String value) {
                if (rebuildingUi) return;
                u.label = value;
            }
        };
        labelBox.setValue(u.label != null ? u.label : "");
        labelBox.addToContainer(parent);
        x += 81;

        UIButton rgbwBtn = new UIButton(x, curY, 42, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                u.rgbw = active;
                controller.applyOutputAttributesNow();
                rebuildContent();
            }
        };
        rgbwBtn.setMomentary(false).setLabel(u.rgbw ? "RGBW" : "RGB").setActive(u.rgbw).addToContainer(parent);
        x += 43;

        UIButton addStrBtn = new UIButton(x, curY, 32, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) controller.insertStripAfter(u.id, u.strips.size() - 1);
            }
        };
        addStrBtn.setMomentary(true).setLabel("+Str").addToContainer(parent);
        x += 33;

        UIButton removeBtn = new UIButton(x, curY, 20, barH) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) controller.removeUniverse(ctrl.id, ch.id, u.id);
            }
        };
        removeBtn.setMomentary(true).setLabel("X").addToContainer(parent);

        curY += barH + 1;

        if (!u.collapsed) {
            curY = buildStripRows(parent, u, curY, indent);
        }
        return curY;
    }

    // column layout constants for strip rows
    private static final float ROW_LABEL_W = 14f;
    private static final float ROW_GAP = 2f;
    private static final float BOX_H = 15f;
    private static final float ROW_H = BOX_H + 2f;
    private static final float BUMP_W = 10f;
    private static final float XY_BOX_W = 25f;
    private static final float SMALL_BTN_W = 16f;

    private float buildStripRows(UI2dContainer parent, DynamicMappingConfig.UniverseConfig u, float curY, float indent) {
        // compute column widths: fixed columns + flexible columns share remaining width
        final float gridLeft = indent + ROW_LABEL_W + ROW_GAP;
        final float xyCell = BUMP_W + ROW_GAP + XY_BOX_W + ROW_GAP + BUMP_W;  // [-] box [+]
        final float azW = 24f;   // az fixed width
        final float pxW = 28f;   // px: fits 3-digit counts (170, 300) comfortably
        final float diaW = 26f;  // dia fixed width
        final float btnColW = 18f;    // grb, cir toggles
        final float pmW = 13f;        // + / - buttons
        final float litW = 17f, grpW = 17f, blkW = 17f;

        int flexCols = 5; // tz, rx, ry, d, cv share remaining width
        float fixedUsed = gridLeft + 2 * (xyCell + ROW_GAP)
            + (azW + ROW_GAP) + (pxW + ROW_GAP) + (diaW + ROW_GAP)
            + (btnColW + ROW_GAP) * 2
            + (pmW + ROW_GAP) * 2 + litW + ROW_GAP + grpW + ROW_GAP + blkW
            + flexCols * ROW_GAP;
        float colWFinal = Math.max(18f, (panelW - fixedUsed) / flexCols);

        // column headers
        float hx = gridLeft;
        String[] hdrs = COLUMN_LABELS;
        float[] widths = columnWidths(xyCell, colWFinal, azW, pxW, diaW, btnColW, pmW, litW, grpW, blkW);
        for (int c = 0; c < hdrs.length; c++) {
            new UILabel(hx, curY, widths[c], 10)
                .setLabel(hdrs[c])
                .setTextAlignment(PConstants.CENTER, PConstants.CENTER)
                .setFontColor(0xFF666666)
                .addToContainer(parent);
            hx += widths[c] + ROW_GAP;
        }
        curY += 11;

        int stripCount = u.strips.size();
        for (int si = 0; si < stripCount; si++) {
            curY = buildStripRow(parent, u, si, curY, gridLeft, xyCell, colWFinal, azW, pxW, diaW, btnColW, pmW, litW, grpW, blkW);
        }
        return curY + 2;
    }

    private float[] columnWidths(float xyCell, float flexW, float azW, float pxW, float diaW, float btnColW, float pmW, float litW, float grpW, float blkW) {
        // tx, ty, tz, az, rx, ry, px, d, cv, grb, cir, dia, +/-, lit, grp, blk
        return new float[] {
            xyCell, xyCell, flexW, azW, flexW, flexW, pxW, flexW, flexW,
            btnColW, btnColW, diaW, pmW * 2 + ROW_GAP, litW, grpW, blkW
        };
    }

    private float buildStripRow(UI2dContainer parent, DynamicMappingConfig.UniverseConfig u, int stripIdxInU,
                                float curY, float gridLeft, float xyCell, float flexW, float azW, float pxW, float diaW,
                                float btnColW, float pmW, float litW, float grpW, float blkW) {
        DynamicMappingConfig.StripConfig s = u.strips.get(stripIdxInU);
        int globalStripIdx = globalStripIndex(u, stripIdxInU);

        new UILabel(12, curY + 2, ROW_LABEL_W, 12)
            .setLabel(String.valueOf(stripIdxInU + 1))
            .setFontColor(0xFFAAAAAA)
            .addToContainer(parent);

        float x = gridLeft;

        // tx with bumpers
        x = buildBumpedBox(parent, s, globalStripIdx, x, curY, xyCell, 0);
        x += ROW_GAP;
        // ty with bumpers
        x = buildBumpedBox(parent, s, globalStripIdx, x, curY, xyCell, 1);
        x += ROW_GAP;
        // tz
        x = buildPlainBox(parent, s, globalStripIdx, x, curY, flexW, 2);
        x += ROW_GAP;
        // az
        x = buildPlainBox(parent, s, globalStripIdx, x, curY, azW, 3);
        x += ROW_GAP;
        // rx
        x = buildPlainBox(parent, s, globalStripIdx, x, curY, flexW, 4);
        x += ROW_GAP;
        // ry
        x = buildPlainBox(parent, s, globalStripIdx, x, curY, flexW, 5);
        x += ROW_GAP;
        // px
        x = buildPlainBox(parent, s, globalStripIdx, x, curY, pxW, 6);
        x += ROW_GAP;
        // d
        x = buildPlainBox(parent, s, globalStripIdx, x, curY, flexW, 7);
        x += ROW_GAP;
        // cv
        x = buildPlainBox(parent, s, globalStripIdx, x, curY, flexW, 8);
        x += ROW_GAP;

        // grb toggle (truthful wire label)
        UIButton grbBtn = new UIButton(x, curY, btnColW, BOX_H) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                s.grb = active;
                controller.applyOutputAttributesNow();
                setLabel(s.grb ? "grb" : "rgb");
            }
        };
        grbBtn.setMomentary(false).setLabel(s.grb ? "grb" : "rgb").setActive(s.grb).addToContainer(parent);
        x += btnColW + ROW_GAP;

        // circle toggle
        UIButton cirBtn = new UIButton(x, curY, btnColW, BOX_H) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                s.circle = active;
                controller.updateStripGeometry(globalStripIdx);
                setLabel(s.circle ? "cir" : "str");
            }
        };
        cirBtn.setMomentary(false).setLabel(s.circle ? "cir" : "str").setActive(s.circle).addToContainer(parent);
        x += btnColW + ROW_GAP;

        // dia
        x = buildPlainBox(parent, s, globalStripIdx, x, curY, diaW, 11);
        x += ROW_GAP;

        // [+] insert after
        UIButton plusBtn = new UIButton(x, curY, pmW, BOX_H) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) controller.insertStripAfter(u.id, stripIdxInU);
            }
        };
        plusBtn.setMomentary(true).setLabel("+").addToContainer(parent);
        x += pmW + ROW_GAP;

        // [-] remove
        UIButton minusBtn = new UIButton(x, curY, pmW, BOX_H) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) controller.removeStrip(u.id, stripIdxInU);
            }
        };
        minusBtn.setMomentary(true).setLabel("-").addToContainer(parent);
        x += pmW + ROW_GAP;

        // [lit] radio toggle
        UIButton litBtn = new UIButton(x, curY, litW, BOX_H) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) {
                    if (activeLitButton != null && activeLitButton != this) {
                        activeLitButton.setActive(false);
                    }
                    activeLitButton = this;
                    illuminateStrip(globalStripIdx);
                } else {
                    if (activeLitButton == this) activeLitButton = null;
                    illuminateStrip(-1);
                }
            }
        };
        litBtn.setMomentary(false).setLabel("lit").addToContainer(parent);
        if (globalStripIdx == illuminatedStrip) {
            // restore radio state after rebuild; rebuildingUi==true so no re-trigger
            litBtn.setActive(true);
            activeLitButton = litBtn;
        }
        x += litW + ROW_GAP;

        // [grp] group-select toggle
        UIButton grpBtn = new UIButton(x, curY, grpW, BOX_H) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) groupedStrips.add(globalStripIdx);
                else groupedStrips.remove(Integer.valueOf(globalStripIdx));
            }
        };
        grpBtn.setMomentary(false).setLabel("grp").setActive(groupedStrips.contains(globalStripIdx)).addToContainer(parent);
        x += grpW + ROW_GAP;

        // [blk] blackout toggle
        UIButton blkBtn = new UIButton(x, curY, blkW, BOX_H) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                s.blackout = active;
                controller.applyOutputAttributesNow();
            }
        };
        blkBtn.setMomentary(false).setLabel("blk").setActive(s.blackout).addToContainer(parent);

        return curY + ROW_H;
    }

    /** col: 0=tx 1=ty — builds [-] box [+] cell, returns right edge x. */
    private float buildBumpedBox(UI2dContainer parent, DynamicMappingConfig.StripConfig s, int globalStripIdx,
                                 float x, float curY, float cellW, int col) {
        UIButton minus = new UIButton(x, curY, BUMP_W, BOX_H) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) bumpStripParam(s, globalStripIdx, col, -5);
            }
        };
        minus.setMomentary(true).setLabel("-").addToContainer(parent);

        UIDoubleBox box = makeStripBox(parent, s, globalStripIdx, x + BUMP_W + ROW_GAP, curY, XY_BOX_W, col);

        UIButton plus = new UIButton(x + BUMP_W + ROW_GAP + XY_BOX_W + ROW_GAP, curY, BUMP_W, BOX_H) {
            @Override protected void onToggle(boolean active) {
                if (rebuildingUi) return;
                if (active) bumpStripParam(s, globalStripIdx, col, 5);
            }
        };
        plus.setMomentary(true).setLabel("+").addToContainer(parent);
        return x + cellW;
    }

    private float buildPlainBox(UI2dContainer parent, DynamicMappingConfig.StripConfig s, int globalStripIdx,
                                float x, float curY, float w, int col) {
        makeStripBox(parent, s, globalStripIdx, x, curY, w, col);
        return x + w;
    }

    private UIDoubleBox makeStripBox(UI2dContainer parent, DynamicMappingConfig.StripConfig s, int globalStripIdx,
                                     float x, float y, float w, int col) {
        final double v0 = stripColValue(s, col);
        UIDoubleBox box = new UIDoubleBox(x, y, w, BOX_H) {
            @Override protected void onValueChange(double value) {
                if (rebuildingUi) return;
                handleStripValueChange(s, globalStripIdx, col, value);
            }
        };
        box.setRange((col == 6 || col == 11) ? 1 : -9999, 9999);
        box.setValue(v0);
        box.addToContainer(parent);
        visibleStripBoxes.computeIfAbsent(globalStripIdx, k -> new UIDoubleBox[16])[col] = box;
        return box;
    }

    private double stripColValue(DynamicMappingConfig.StripConfig s, int col) {
        switch (col) {
            case 0: return s.tx;
            case 1: return s.ty;
            case 2: return s.tz;
            case 3: return s.az;
            case 4: return s.rx;
            case 5: return s.ry;
            case 6: return s.px;
            case 7: return s.d;
            case 8: return s.cv;
            case 11: return s.diameter;
            default: return 0;
        }
    }

    private void setStripColValue(DynamicMappingConfig.StripConfig s, int col, double v) {
        switch (col) {
            case 0: s.tx = (float) v; break;
            case 1: s.ty = (float) v; break;
            case 2: s.tz = (float) v; break;
            case 3: s.az = (float) v; break;
            case 4: s.rx = (float) v; break;
            case 5: s.ry = (float) v; break;
            case 6: s.px = Math.max(1, (int) Math.round(v)); break;
            case 7: s.d = (float) v; break;
            case 8: s.cv = (float) v; break;
            case 11: s.diameter = (float) v; break;
        }
    }

    private void bumpStripParam(DynamicMappingConfig.StripConfig s, int globalStripIdx, int col, double delta) {
        UIDoubleBox[] boxes = visibleStripBoxes.get(globalStripIdx);
        if (boxes != null && boxes[col] != null) {
            // routes through onValueChange → handleStripValueChange (updates box display live)
            boxes[col].setValue(boxes[col].getValue() + delta);
        } else {
            setStripColValue(s, col, stripColValue(s, col) + delta);
            controller.updateStripGeometry(globalStripIdx);
        }
    }

    private void handleStripValueChange(DynamicMappingConfig.StripConfig s, int globalStripIdx, int col, double newValue) {
        if (rebuildingUi) return;
        if (syncingBoxes) return;  // value came from a config->box refresh, not the user
        double old = stripColValue(s, col);
        double delta = newValue - old;
        setStripColValue(s, col, newValue);

        // group propagation: apply same delta to other grouped strips
        if (!propagatingGroup && delta != 0 && groupedStrips.contains(globalStripIdx) && groupedStrips.size() > 1) {
            propagatingGroup = true;
            try {
                for (Integer gi : groupedStrips) {
                    if (gi == globalStripIdx) continue;
                    DynamicMappingConfig.StripConfig other = stripByGlobalIndex(gi);
                    if (other == null) continue;
                    UIDoubleBox[] otherBoxes = visibleStripBoxes.get(gi);
                    if (otherBoxes != null && otherBoxes[col] != null) {
                        // updates the visible box live; its onValueChange handles config + geometry
                        otherBoxes[col].setValue(otherBoxes[col].getValue() + delta);
                    } else {
                        setStripColValue(other, col, stripColValue(other, col) + delta);
                        if (col == 6) {
                            controller.scheduleStructuralRebuild();
                        } else {
                            controller.updateStripGeometry(gi);
                        }
                    }
                }
            } finally {
                propagatingGroup = false;
            }
        }

        if (col == 6) {
            // pixel count change → structural (debounced)
            controller.scheduleStructuralRebuild();
        } else {
            controller.updateStripGeometry(globalStripIdx);
        }
    }

    private DynamicMappingConfig.StripConfig stripByGlobalIndex(int globalIndex) {
        List<DynamicMappingConfig.StripRef> all = controller.config.allStrips();
        return (globalIndex >= 0 && globalIndex < all.size()) ? all.get(globalIndex).strip : null;
    }

    private int globalStripIndex(DynamicMappingConfig.UniverseConfig u, int stripInUniverse) {
        int index = 0;
        for (DynamicMappingConfig.UniverseRef ref : controller.config.allUniverses()) {
            if (ref.universe == u) {
                return index + stripInUniverse;
            }
            index += ref.universe.strips.size();
        }
        return 0;
    }

    // ── illuminate ────────────────────────────────────────────────────────────

    private void illuminateStrip(int globalIndex) {
        if (lx == null) return;
        LXChannel ch = null;
        for (LXChannel c : lx.engine.getChannels()) {
            if ("StripIllum".equals(c.label.getString())) { ch = c; break; }
        }
        if (ch == null) {
            ch = lx.engine.addChannel();
            ch.label.setValue("StripIllum");
            ch.fader.setValue(1.0);
            ch.blendMode.setValue(0);
        }
        DynamicStripIlluminator illum = null;
        for (LXPattern p : ch.patterns) {
            if (p instanceof DynamicStripIlluminator) {
                illum = (DynamicStripIlluminator) p;
                break;
            }
        }
        if (illum == null) {
            illum = new DynamicStripIlluminator(lx);
            ch.addPattern(illum);
        }
        illuminatedStrip = globalIndex;
        ch.fader.setValue(1.0);
        ch.goPattern(illum);
        illum.stripIndex.setValue(globalIndex);
    }

    /** UITextBox subclass that participates in Tab key focus traversal. */
    public static class TabbableTextBox extends UITextBox implements UITabFocus {
        public TabbableTextBox(float x, float y, float w, float h) {
            super(x, y, w, h);
        }
    }
}
