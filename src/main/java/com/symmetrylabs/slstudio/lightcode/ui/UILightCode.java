package com.symmetrylabs.slstudio.lightcode.ui;

import com.symmetrylabs.slstudio.lightcode.LightCodeChannelTool;
import com.symmetrylabs.slstudio.lightcode.PatternOscRouter;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.UI2dComponent;
import heronarts.p3lx.ui.UI2dContainer;
import heronarts.p3lx.ui.component.UIButton;
import heronarts.p3lx.ui.component.UIIntegerBox;
import heronarts.p3lx.ui.component.UILabel;
import heronarts.p3lx.ui.studio.UICollapsibleSection;
import processing.core.PConstants;
import processing.core.PGraphics;

/**
 * Control panel for the LightCode Studio channel bridge: enable/disable OSC pattern
 * control, choose the target channel, and monitor what the bridge is doing.
 */
public class UILightCode extends UICollapsibleSection {

    public UILightCode(final UI ui, final LightCodeChannelTool tool, float x, float y, float w) {
        super(ui, x, y, w, 132);
        setTitle("LIGHTCODE STUDIO");

        final float bw = getContentWidth();

        UI2dContainer border = (UI2dContainer) new UI2dContainer(0, 0, bw, 108)
            .setBackgroundColor(ui.theme.getDarkBackgroundColor())
            .setBorderRounding(4)
            .addToContainer(this);

        float yp = 4;

        new UILabel(6, yp + 2, 46, 12).setLabel("Enabled").setTextAlignment(PConstants.LEFT, PConstants.CENTER).addToContainer(border);
        new UIButton(56, yp, 16, 16).setParameter(tool.enabled).setMappable(false).setBorderRounding(4)
            .setDescription("Enable LightCode Studio OSC pattern control")
            .addToContainer(border);
        new UILabel(86, yp + 2, 42, 12).setLabel("Fallback").setTextAlignment(PConstants.LEFT, PConstants.CENTER).addToContainer(border);
        new UIButton(130, yp, 16, 16).setParameter(tool.searchAllChannels).setMappable(false).setBorderRounding(4)
            .setDescription("Search all channels when a pattern is missing on the target channel")
            .addToContainer(border);
        new UILabel(160, yp + 2, 130, 12).setLabel("OSC: /GoPattern/<Name>/").setTextAlignment(PConstants.LEFT, PConstants.CENTER).addToContainer(border);
        yp += 20;

        new UILabel(6, yp + 2, 46, 12).setLabel("Channel").setTextAlignment(PConstants.LEFT, PConstants.CENTER).addToContainer(border);
        new UIIntegerBox(56, yp, 44, 16).setParameter(tool.channelIndex).setMappable(false)
            .setDescription("1-based channel index LightCode patterns are applied to")
            .addToContainer(border);
        new UILabel(110, yp + 2, 46, 12).setLabel("Focused").setTextAlignment(PConstants.LEFT, PConstants.CENTER).addToContainer(border);
        new UIButton(156, yp, 16, 16).setParameter(tool.useFocusedChannel).setMappable(false).setBorderRounding(4)
            .setDescription("Apply patterns to the currently focused channel instead of the fixed index")
            .addToContainer(border);
        yp += 22;

        new StatusDisplay(tool, 6, yp, bw - 12, 60).addToContainer(border);
        yp += 60;

        border.setHeight(yp + 2);
    }

    /** Live status readout, redrawn every frame since updates arrive on the OSC thread. */
    private static class StatusDisplay extends UI2dComponent {
        private final LightCodeChannelTool tool;

        StatusDisplay(LightCodeChannelTool tool, float x, float y, float w, float h) {
            super(x, y, w, h);
            this.tool = tool;
        }

        @Override
        protected void onDraw(UI ui, PGraphics pg) {
            pg.textFont(ui.theme.getLabelFont());
            pg.textAlign(PConstants.LEFT, PConstants.TOP);

            pg.fill(ui.theme.getLabelColor());
            pg.text("Target: " + this.tool.getTargetDescription(), 0, 0);

            String last = this.tool.lastPatternName;
            if (last.isEmpty()) {
                pg.fill(0xff666666);
                pg.text("No patterns received yet", 0, 15);
            } else {
                long ago = (System.currentTimeMillis() - this.tool.lastMessageTime) / 1000;
                String when = ago < 2 ? "just now" : (ago < 90 ? ago + "s ago" : (ago / 60) + "m ago");
                pg.fill(ui.theme.getSecondaryColor());
                pg.text(last + "  ->  " + this.tool.lastChannelLabel + "  (" + when + ")", 0, 15);
            }

            String error = this.tool.lastError;
            if (!error.isEmpty()) {
                pg.fill(0xffff4040);
                pg.text(error + "  (" + this.tool.missCount + " missed)", 0, 30);
            } else {
                pg.fill(0xff666666);
                pg.text(this.tool.goCount + " patterns applied", 0, 30);
            }

            PatternOscRouter router = PatternOscRouter.getInstance();
            if (router != null) {
                pg.fill(ui.theme.getLabelColor());
                String routeLine = router.getRouteCount() + " auto OSC routes";
                if (router.renamedCount > 0) {
                    routeLine += "  (" + router.renamedCount + " auto-renamed)";
                }
                pg.text(routeLine, 0, 45);
                String routed = router.lastRoutedName;
                if (!routed.isEmpty()) {
                    long ago = (System.currentTimeMillis() - router.lastRouteTime) / 1000;
                    if (ago < 90) {
                        pg.fill(ui.theme.getSecondaryColor());
                        pg.text("last: " + routed + " -> " + router.lastRoutedChannel, 6 + pg.textWidth(routeLine) + 8, 45);
                    }
                }
            }

            redraw();
        }
    }
}
