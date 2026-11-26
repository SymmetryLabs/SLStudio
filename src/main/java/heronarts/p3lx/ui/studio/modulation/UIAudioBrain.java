package heronarts.p3lx.ui.studio.modulation;

import heronarts.lx.LX;
import heronarts.lx.LXComponent;
import heronarts.lx.LXLoopTask;
import heronarts.lx.audio.AudioBrain;
import heronarts.lx.parameter.LXNormalizedParameter;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.UI2dComponent;
import heronarts.p3lx.ui.UI2dContainer;
import heronarts.p3lx.ui.UIModulationSource;
import heronarts.p3lx.ui.component.UIKnob;
import heronarts.p3lx.ui.component.UILabel;
import processing.core.PConstants;
import processing.core.PGraphics;

/**
 * UI for the Audio Brain: one meter per output. In map mode, click a meter to
 * use that output as a modulation source.
 */
public class UIAudioBrain extends UIModulator {

    private final static int HEIGHT = 140;
    private final static int METER_HEIGHT = 56;

    private final AudioBrain brain;
    private final UIOutMeter energyMeter;

    public UIAudioBrain(UI ui, final LX lx, AudioBrain brain, float x, float y, float w) {
        super(ui, lx, brain, true, x, y, w, HEIGHT);
        this.brain = brain;

        LXNormalizedParameter[] outs = {
            brain.energy, brain.bass, brain.mid, brain.treble,
            brain.pulse, brain.kick, brain.phase, brain.confidence
        };
        float cw = getContentWidth();
        float mw = (cw - (outs.length - 1) * 2) / outs.length;
        UIOutMeter first = null;
        for (int i = 0; i < outs.length; ++i) {
            float mx = i * (mw + 2);
            UIOutMeter m = new UIOutMeter(ui, outs[i], mx, 0, mw, METER_HEIGHT);
            m.addToContainer(this);
            if (first == null) {
                first = m;
            }
            new UILabel(mx, METER_HEIGHT + 2, mw, 10)
                .setLabel(outs[i].getLabel())
                .setTextAlignment(PConstants.CENTER, PConstants.TOP)
                .addToContainer(this);
        }
        this.energyMeter = first;

        final UILabel bpmLabel = new UILabel(0, METER_HEIGHT + 14, cw, 12);
        bpmLabel.setTextAlignment(PConstants.LEFT, PConstants.TOP).addToContainer(this);
        addLoopTask(new LXLoopTask() {
            String last = "";
            public void loop(double deltaMs) {
                String s = String.format("%.1f BPM   conf %.0f%%", brain.bpm.getValue(), 100 * brain.confidence.getValue());
                if (!s.equals(last)) {
                    last = s;
                    bpmLabel.setLabel(s);
                }
            }
        });

        UI2dContainer knobs = new UI2dContainer(0, METER_HEIGHT + 28, cw, UIKnob.HEIGHT);
        knobs.setLayout(UI2dContainer.Layout.HORIZONTAL).setChildMargin(6).addToContainer(this);
        new UIKnob(brain.smooth).addToContainer(knobs);
        new UIKnob(brain.sensitivity).addToContainer(knobs);
        new UIKnob(brain.decay).addToContainer(knobs);
        new UIKnob(brain.idle).addToContainer(knobs);
        new heronarts.p3lx.ui.component.UIButton(0, 8, 36, 16)
            .setParameter(brain.syncTempo)
            .setLabel("Sync")
            .addToContainer(knobs);
        new heronarts.p3lx.ui.component.UIButton(0, 8, 36, 16)
            .setParameter(brain.beat)
            .setLabel("Beat")
            .setDescription("Trigger source: fires on each flywheel beat (trigger-map mode: click to map)")
            .addToContainer(knobs);
        new heronarts.p3lx.ui.component.UIButton(0, 8, 36, 16)
            .setParameter(brain.onset)
            .setLabel("Kick")
            .setDescription("Trigger source: fires on each detected onset (trigger-map mode: click to map)")
            .addToContainer(knobs);
    }

    @Override
    public UIModulationSource getModulationSourceUI() {
        // null = Map button opens the source picker, so any meter can be chosen
        return null;
    }

    class UIOutMeter extends UI2dComponent implements UIModulationSource {
        private final LXNormalizedParameter param;
        private float dh = -1;

        UIOutMeter(UI ui, LXNormalizedParameter param, float x, float y, float w, float h) {
            super(x, y, w, h);
            this.param = param;
            setBorderColor(ui.theme.getControlBorderColor());
            setBackgroundColor(ui.theme.getDarkBackgroundColor());
            addLoopTask(new LXLoopTask() {
                public void loop(double deltaMs) {
                    float v = (height - 2) * param.getNormalizedf();
                    if (Math.abs(v - dh) > 0.5f) {
                        dh = v;
                        redraw();
                    }
                }
            });
        }

        @Override
        public String getDescription() {
            return LXComponent.getCanonicalLabel(brain) + " " + this.param.getLabel() + ": " + this.param.getDescription() + " (map mode: click to map)";
        }

        @Override
        public void onDraw(UI ui, PGraphics pg) {
            pg.noStroke();
            pg.fill(ui.theme.getPrimaryColor());
            pg.rect(1, height - 1 - dh, width - 2, dh);
        }

        public LXNormalizedParameter getModulationSource() {
            return this.param;
        }
    }
}
