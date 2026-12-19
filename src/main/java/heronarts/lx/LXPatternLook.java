package heronarts.lx;

import com.symmetrylabs.slstudio.logging.PatternErrorGuard;
import heronarts.lx.blend.AddBlend;
import heronarts.lx.parameter.BooleanParameter;

/** One horizontal row of a channel's pattern banks, distinct from an engine LXLook. */
public final class LXPatternLook extends LXBus implements LXComponent.Renamable {
    public final LXChannel channel;
    public final int index;
    private int inputVersion = -1;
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
        // Seed with a real layer so Bank 1 can multiply or subtract from another
        // pattern. Prefer the first Add layer to preserve the default stack order.
        LXPatternBank base = null;
        for (LXPatternBank bank : channel.banks) {
            if (index >= bank.patterns.size()) continue;
            base = bank;
            if (bank.blendMode.getObject() instanceof AddBlend) break;
        }
        if (base == null) {
            output.setZero();
            return;
        }
        output.copyFrom(base.render(index, deltaMs, space, outgoing), space);
        for (LXPatternBank bank : channel.banks) {
            if (bank == base || index >= bank.patterns.size()) continue;
            PolyBuffer layer = bank.render(index, deltaMs, space, outgoing);
            bank.blendMode.getObject().blend(output, layer, 1, output, space);
        }
        if (effects.isEmpty()) return;
        int version = channel.getVectorVersion();
        if (vectorArray != channel.vectorArray || vectorSource != channel.vectorSource || inputVersion != version) {
            inputVersion = version;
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
