package heronarts.p3lx.ui.studio;

import heronarts.lx.LXChannel;
import java.util.Map;
import java.util.WeakHashMap;

/** Keep each channel's add target in sync with its own scope button. */
public final class PatternScope {
    public enum EffectScope { CHANNEL, PATTERN, LOOK, BANK }

    private static final Map<LXChannel, PatternScope> scopes = new WeakHashMap<>();

    public static PatternScope forChannel(LXChannel channel) {
        return scopes.computeIfAbsent(channel, key -> new PatternScope());
    }

    private EffectScope scope = EffectScope.CHANNEL;
    private int bankIndex = -1;

    public EffectScope getScope() { return scope; }
    public int getBankIndex() { return bankIndex; }

    public String getScopeLabel() {
        switch (scope) {
            case PATTERN: return "Effect: Pattern";
            case LOOK: return "Effect: Look";
            case BANK: return "Effect: Bank " + (bankIndex + 1);
            default: return "Effect: Channel";
        }
    }

    public void cycleScope(int numBanks) {
        if (scope == EffectScope.CHANNEL) {
            scope = EffectScope.PATTERN;
        } else if (scope == EffectScope.PATTERN) {
            scope = EffectScope.LOOK;
        } else if (++bankIndex < numBanks) {
            scope = EffectScope.BANK;
        } else {
            scope = EffectScope.CHANNEL;
            bankIndex = -1;
        }
    }

    public void resetBankTarget() {
        if (scope == EffectScope.BANK) {
            scope = EffectScope.PATTERN;
            bankIndex = -1;
        }
    }
}
