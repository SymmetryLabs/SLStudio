package heronarts.lx;

import com.symmetrylabs.slstudio.logging.PatternErrorGuard;
import heronarts.lx.parameter.BooleanParameter;

/** One horizontal row of a channel's pattern banks, distinct from an engine LXLook. */
public final class LXPatternLook extends LXBus implements LXComponent.Renamable {
    public final LXChannel channel;
    public final int index;
    public final BooleanParameter autoCycleEligible = new BooleanParameter("Cycle", true);

    LXPatternLook(LXChannel channel, int index) {
        super(channel.lx, "Look " + (index + 1));
        this.channel = channel;
        this.index = index;
        setParent(channel);
        addParameter("autoCycleEligible", autoCycleEligible);
        autoCycleEligible.addListener(p -> {
            for (LXPatternBank bank : channel.banks) {
                if (index < bank.patterns.size()) {
                    bank.patterns.get(index).autoCycleEligible.setValue(autoCycleEligible.isOn());
                }
            }
        });
    }

    @Override
    public String getOscAddress() {
        return channel.getOscAddress() + "/look/" + (index + 1);
    }

    boolean isCycleEligible() {
        if (!autoCycleEligible.isOn()) return false;
        for (LXPatternBank bank : channel.banks) {
            if (index < bank.patterns.size()) {
                LXPattern pattern = bank.patterns.get(index);
                if (pattern.hasInterval() && !pattern.isInInterval()) return false;
            }
        }
        return true;
    }

    void render(double elapsed, PolyBuffer output, PolyBuffer.Space space, boolean outgoing) {
        double deltaMs = LXChannel.scaledTime(elapsed, effects);
        super.loop(deltaMs);
        boolean first = true;
        for (LXPatternBank bank : channel.banks) {
            if (index >= bank.patterns.size()) continue;
            PolyBuffer layer = bank.render(index, deltaMs, space, outgoing);
            if (first) output.copyFrom(layer, space);
            else bank.blendMode.getObject().blend(output, layer, 1, output, space);
            first = false;
        }
        if (first) output.setZero();
        if (effects.isEmpty()) return;
        if (vectorArray != channel.vectorArray || vectorSource != channel.vectorSource) {
            setVectorArray(channel.vectorArray, channel.vectorSource);
        }
        for (LXEffect effect : effects) {
            PatternErrorGuard.run(effect, "look effect " + effect.getLabel(), () -> {
                effect.setPolyBuffer(output);
                effect.loop(deltaMs);
            });
        }
    }
}
