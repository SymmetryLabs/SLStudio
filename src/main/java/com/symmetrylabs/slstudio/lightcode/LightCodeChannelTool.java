package com.symmetrylabs.slstudio.lightcode;

import java.util.HashMap;
import java.util.Map;

import heronarts.lx.LX;
import heronarts.lx.LXBus;
import heronarts.lx.LXChannel;
import heronarts.lx.LXComponent;
import heronarts.lx.LXLook;
import heronarts.lx.LXPattern;
import heronarts.lx.osc.LXOscEngine;
import heronarts.lx.parameter.BooleanParameter;
import heronarts.lx.parameter.DiscreteParameter;

/**
 * Channel tool bridging the LightCode Studio pattern browser/timeline UI into SLStudio.
 *
 * LightCode Studio executes timeline timing in the browser and fires fire-and-forget
 * OSC messages of the form /GoPattern/<Name>/ at clip boundaries (and when a pattern
 * is clicked). This component claims those messages from the OSC engine and applies
 * them to a configurable target channel, replacing the old hardcoded Channel-9 switch.
 *
 * Pattern names are resolved leniently: case-insensitively, ignoring whitespace and
 * punctuation, matched against pattern labels and class names, with a small alias
 * table for known spelling mismatches in the LightCode pattern catalog.
 */
public class LightCodeChannelTool extends LXComponent implements LXOscEngine.PatternControlListener {

    private static LightCodeChannelTool instance;

    public static LightCodeChannelTool getInstance() {
        return instance;
    }

    public final BooleanParameter enabled =
        new BooleanParameter("Enabled", true)
        .setDescription("Enable LightCode Studio OSC pattern control");

    public final BooleanParameter useFocusedChannel =
        new BooleanParameter("Focused", false)
        .setDescription("When on, patterns are applied to the currently focused channel instead of the fixed channel below");

    public final DiscreteParameter channelIndex =
        new DiscreteParameter("Channel", 9, 1, 65)
        .setDescription("1-based index of the channel LightCode Studio patterns are applied to");

    public final BooleanParameter searchAllChannels =
        new BooleanParameter("Fallback", true)
        .setDescription("When on, if a pattern is not found on the target channel, all channels are searched and the match is activated where it lives");

    // Transient runtime status, read by the UI. Written from the OSC receiver thread.
    public volatile String lastPatternName = "";
    public volatile String lastChannelLabel = "";
    public volatile String lastError = "";
    public volatile int goCount = 0;
    public volatile int missCount = 0;
    public volatile long lastMessageTime = 0;

    /** Normalized-LightCode-name -> normalized-SLStudio-name aliases for catalog mismatches. */
    private static final Map<String, String> ALIASES = new HashMap<>();
    static {
        // LightCode catalog spells it "Crystaline"; the SLStudio class is Crystalline
        ALIASES.put("crystaline", "crystalline");
    }

    private final LX lx;

    public LightCodeChannelTool(LX lx) {
        super(lx, "LightCode");
        this.lx = lx;
        instance = this;
        addParameter("enabled", this.enabled);
        addParameter("useFocusedChannel", this.useFocusedChannel);
        addParameter("channelIndex", this.channelIndex);
        addParameter("searchAllChannels", this.searchAllChannels);
    }

    @Override
    public boolean onGoPattern(String patternName) {
        if (!this.enabled.isOn()) {
            return false;
        }
        LXPattern pattern = null;
        LXChannel channel = null;

        LXChannel target = getTargetChannel();
        if (target != null) {
            pattern = findPattern(target, patternName);
            if (pattern != null) {
                channel = target;
            }
        }
        if (pattern == null && this.searchAllChannels.isOn()) {
            for (LXChannel candidate : lx.engine.getFocusedLook().channels) {
                if (candidate == target) {
                    continue;
                }
                LXPattern found = findPattern(candidate, patternName);
                if (found != null) {
                    pattern = found;
                    channel = candidate;
                    break;
                }
            }
        }

        if (pattern == null || channel == null) {
            this.missCount++;
            this.lastError = "No match: " + patternName;
            StringBuilder diag = new StringBuilder();
            LXLook look = lx.engine.getFocusedLook();
            diag.append("target=").append(getTargetDescription());
            diag.append(" lookChannels=").append(look == null ? -1 : look.channels.size());
            if (look != null) {
                for (LXChannel ch : look.channels) {
                    diag.append(" [").append(ch.getLabel()).append(":").append(ch.getPatterns().size()).append("]");
                }
            }
            System.err.println("[LightCode] No pattern found matching '" + patternName + "' " + diag);
            return true;
        }

        final LXChannel goChannel = channel;
        final LXPattern goPattern = pattern;
        final String targetLabel = channel.getLabel();
        lx.engine.addTask(() -> {
            try {
                goChannel.goPattern(goPattern);
                LXPattern active = goChannel.getActivePattern();
                LXPattern next = goChannel.getNextPattern();
                if (active != goPattern && next != goPattern) {
                    System.err.println("[LightCode] WARNING: after goPattern, '" + goPattern.getLabel()
                        + "' is neither active (" + (active != null ? active.getLabel() : "none")
                        + ") nor next (" + (next != null ? next.getLabel() : "none") + ") on " + goChannel.getLabel());
                }
            } catch (Exception x) {
                System.err.println("[LightCode] Failed to activate pattern '" + goPattern.getLabel() + "': " + x);
            }
        });
        this.goCount++;
        this.lastError = "";
        this.lastPatternName = pattern.getLabel();
        this.lastChannelLabel = targetLabel;
        this.lastMessageTime = System.currentTimeMillis();
        System.out.println("[LightCode] GoPattern '" + patternName + "' -> " + pattern.getLabel() + " on " + targetLabel);
        return true;
    }

    @Override
    public boolean onAutoCycle(String patternName, boolean cycle) {
        if (!this.enabled.isOn()) {
            return false;
        }
        LXChannel target = getTargetChannel();
        LXPattern pattern = target != null ? findPattern(target, patternName) : null;
        if (pattern == null && this.searchAllChannels.isOn()) {
            for (LXChannel candidate : lx.engine.getFocusedLook().channels) {
                if (candidate == target) {
                    continue;
                }
                LXPattern found = findPattern(candidate, patternName);
                if (found != null) {
                    pattern = found;
                    target = candidate;
                    break;
                }
            }
        }
        if (pattern == null || target == null) {
            this.missCount++;
            this.lastError = "No match: " + patternName;
            System.err.println("[LightCode] AutoCycle: no pattern found matching '" + patternName + "'");
            return true;
        }
        final LXChannel acChannel = target;
        final LXPattern acPattern = pattern;
        lx.engine.addTask(() -> {
            try {
                acPattern.autoCycleEligible.setValue(cycle);
                if (cycle) {
                    acChannel.goPattern(acPattern);
                }
            } catch (Exception x) {
                System.err.println("[LightCode] Failed to apply AutoCycle for '" + acPattern.getLabel() + "': " + x);
            }
        });
        return true;
    }

    /** The channel LightCode messages are currently routed to, or null if invalid. */
    public LXChannel getTargetChannel() {
        LXLook look = lx.engine.getFocusedLook();
        if (look == null) {
            return null;
        }
        if (this.useFocusedChannel.isOn()) {
            LXBus focused = look.getFocusedChannel();
            return (focused instanceof LXChannel) ? (LXChannel) focused : null;
        }
        int index = this.channelIndex.getValuei() - 1;
        if (index >= 0 && index < look.channels.size()) {
            return look.channels.get(index);
        }
        return null;
    }

    /** Human-readable description of the current target for UI display. */
    public String getTargetDescription() {
        if (this.useFocusedChannel.isOn()) {
            LXChannel target = getTargetChannel();
            return "focused (" + (target != null ? target.getLabel() : "master - no patterns") + ")";
        }
        LXChannel target = getTargetChannel();
        if (target != null) {
            return "ch " + this.channelIndex.getValuei() + " (" + target.getLabel() + ")";
        }
        return "ch " + this.channelIndex.getValuei() + " (missing)";
    }

    private LXPattern findPattern(LXChannel channel, String name) {
        String norm = normalize(name);
        if (norm.isEmpty()) {
            return null;
        }
        String aliased = ALIASES.getOrDefault(norm, norm);
        LXPattern match = matchPattern(channel, aliased);
        if (match == null && !aliased.equals(norm)) {
            // The alias table may theoretically shadow a real pattern named like the
            // misspelling; fall back to the literal name in that case.
            match = matchPattern(channel, norm);
        }
        return match;
    }

    private LXPattern matchPattern(LXChannel channel, String norm) {
        for (LXPattern pattern : channel.getPatterns()) {
            if (normalize(pattern.getLabel()).equals(norm)) {
                return pattern;
            }
            String className = pattern.getClass().getSimpleName();
            if (normalize(className).equals(norm)) {
                return pattern;
            }
            if (className.endsWith("Pattern")
                && normalize(className.substring(0, className.length() - "Pattern".length())).equals(norm)) {
                return pattern;
            }
        }
        return null;
    }

    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }
}
