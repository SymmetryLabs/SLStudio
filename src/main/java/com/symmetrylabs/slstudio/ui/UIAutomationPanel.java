package com.symmetrylabs.slstudio.ui;

import heronarts.lx.LX;
import heronarts.lx.LXAutomationRecorder;
import heronarts.lx.parameter.StringParameter;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.component.UIButton;
import heronarts.p3lx.ui.component.UILabel;
import heronarts.p3lx.ui.component.UITextBox;
import heronarts.p3lx.ui.studio.UICollapsibleSection;
import processing.core.PConstants;

/**
 * v1 controls for the automation recorder: record control moves (e.g. driven
 * by Vezer/Ableton over OSC) and play them back in sync with the song loaded
 * in the Audio panel.
 */
public class UIAutomationPanel extends UICollapsibleSection {
    private static final float ROW = 18;
    private static final float GAP = 4;
    private static final float HEIGHT = 5 * ROW + 4 * GAP + 30;

    private static final int RED = 0xffd83838;
    private static final int GREEN = 0xff3aa845;

    private final LXAutomationRecorder automation;
    private final StringParameter status = new StringParameter("Status", "");

    public UIAutomationPanel(UI ui, LX lx, float x, float y, float w) {
        super(ui, x, y, w, HEIGHT);
        this.automation = lx.engine.automation;
        setTitle("AUTOMATION");

        final float cw = getContentWidth();
        float cy = 0;

        // Row 1: transport
        float bw = (cw - 3 * GAP) / 4;
        new UIButton(0, cy, bw, ROW)
            .setParameter(automation.armRecord)
            .setLabel("Arm")
            .setActiveColor(RED)
            .addToContainer(this);
        new UIButton(bw + GAP, cy, bw, ROW)
            .setParameter(automation.record)
            .setLabel("Record")
            .setActiveColor(RED)
            .addToContainer(this);
        new UIButton(2 * (bw + GAP), cy, bw, ROW)
            .setParameter(automation.play)
            .setLabel("Play")
            .setActiveColor(GREEN)
            .addToContainer(this);
        new UIButton(3 * (bw + GAP), cy, bw, ROW)
            .setParameter(automation.stop)
            .setLabel("Stop")
            .addToContainer(this);
        cy += ROW + GAP;

        // Row 2: options
        float hw = (cw - GAP) / 2;
        new UIButton(0, cy, hw, ROW)
            .setParameter(automation.looping)
            .setLabel("Loop")
            .addToContainer(this);
        new UIButton(hw + GAP, cy, hw, ROW)
            .setParameter(automation.autoPlay)
            .setLabel("Auto-play on open")
            .addToContainer(this);
        cy += ROW + GAP;

        // Row 3: status
        new UITextBox(0, cy, cw, ROW)
            .setParameter(status)
            .setCanEdit(false)
            .setTextAlignment(PConstants.LEFT, PConstants.CENTER)
            .addToContainer(this);
        cy += ROW + GAP + 4;

        // Row 4: Vezer trigger + sequence
        new UIButton(0, cy, hw, ROW)
            .setParameter(automation.triggerVezer)
            .setLabel("Start Vezer on Rec")
            .addToContainer(this);
        new UITextBox(hw + GAP, cy, hw, ROW)
            .setParameter(automation.vezerSequence)
            .setTextAlignment(PConstants.LEFT, PConstants.CENTER)
            .addToContainer(this);
        cy += ROW + GAP;

        // Row 5: Vezer host / port
        float lw = 46;
        new UILabel(0, cy, lw, ROW)
            .setLabel("Vezer")
            .setTextAlignment(PConstants.LEFT, PConstants.CENTER)
            .addToContainer(this);
        float pw = 44;
        new UITextBox(lw, cy, cw - lw - pw - GAP, ROW)
            .setParameter(automation.vezerIpAddress)
            .setTextAlignment(PConstants.LEFT, PConstants.CENTER)
            .addToContainer(this);
        new UITextBox(cw - pw, cy, pw, ROW)
            .setParameter(automation.vezerOscPort)
            .setTextAlignment(PConstants.LEFT, PConstants.CENTER)
            .addToContainer(this);

        // Keep the status line current (only touches the UI when it changes).
        lx.engine.addLoopTask(deltaMs -> {
            String s = describe();
            if (!s.equals(status.getString())) {
                status.setValue(s);
            }
        });
        status.setValue(describe());
    }

    private String describe() {
        if (automation.isRecording()) {
            return "RECORDING " + automation.getPlayheadString();
        }
        if (automation.armRecord.isOn()) {
            return "Armed: press Record to start";
        }
        if (automation.isEmpty()) {
            return "No recording";
        }
        if (automation.isRunning()) {
            return "PLAYING " + automation.getPlayheadString() + " / " + automation.getDurationString();
        }
        return "Recording ready (" + automation.getDurationString() + ")";
    }
}
