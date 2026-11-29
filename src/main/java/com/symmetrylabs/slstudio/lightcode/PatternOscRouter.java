package com.symmetrylabs.slstudio.lightcode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import heronarts.lx.LX;
import heronarts.lx.LXChannel;
import heronarts.lx.LXComponent;
import heronarts.lx.LXPattern;
import heronarts.lx.osc.LXOscEngine;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.parameter.LXParameterListener;

/**
 * Automatic per-pattern OSC routing for /GoPattern/<Name>/ and /AutoCycle/<Name>.
 *
 * Every pattern added to any channel is automatically registered under an OSC route
 * derived from its label: a pattern labeled "Awaken" answers to /GoPattern/Awaken/,
 * and matching is lenient about case, whitespace and punctuation on both sides (so
 * the LightCode browser's alphanumeric-only derivation, e.g. /GoPattern/Awaken2/ for
 * "Awaken 2", resolves correctly).
 *
 * Because routing requires names to be unique, this component enforces a global
 * invariant: no two patterns in the project may share the same normalized name.
 * When a pattern is added (or renamed) to a name that is already taken, it is
 * automatically renamed with a numeric suffix — "Awaken", "Awaken 2", "Awaken 3" —
 * and the route always tracks the pattern's current unique name.
 *
 * Registration is driven by hooks in LXChannel.addPattern() and LXPattern.dispose(),
 * which every pattern lifecycle path (UI adds, project load, channel removal,
 * project switch) funnels through, so routes can never leak or be missed.
 *
 * Dispatch is exact-match: if no registered route matches the incoming name this
 * listener returns false, letting later listeners (the LightCodeChannelTool fuzzy
 * fallback) try their own resolution.
 */
public class PatternOscRouter extends LXComponent implements LXOscEngine.PatternControlListener {

    private static volatile PatternOscRouter instance;

    /** Hook entry point called from LXChannel.addPattern(). Null-safe when no router exists. */
    public static void handlePatternAdded(LXChannel channel, LXPattern pattern) {
        PatternOscRouter router = instance;
        if (router != null) {
            router.register(channel, pattern);
        }
    }

    /** Hook entry point called from LXPattern.dispose(). Covers every removal path. */
    public static void handlePatternDisposed(LXPattern pattern) {
        PatternOscRouter router = instance;
        if (router != null) {
            router.unregister(pattern);
        }
    }

    public static PatternOscRouter getInstance() {
        return instance;
    }

    private final LX lx;

    // All registry state is guarded by this lock: registrations arrive on the UI/engine/load
    // threads while lookups happen on the OSC receiver thread.
    private final Object lock = new Object();

    /** normalized-name -> pattern. LinkedHashMap not needed; plain HashMap keyed by route. */
    private final Map<String, LXPattern> routes = new HashMap<>();
    /** pattern -> its registered normalized name (for re-keying and removal). */
    private final Map<LXPattern, String> registered = new HashMap<>();
    /** per-pattern label listeners, removed when the pattern is unregistered. */
    private final Map<LXPattern, LXParameterListener> labelListeners = new HashMap<>();
    /** reentrancy guard: enforcement-triggered renames must not recurse. */
    private boolean enforcing = false;

    // Transient runtime status, read by the UI. Written under lock / from the OSC thread.
    public volatile String lastRoutedName = "";
    public volatile String lastRoutedChannel = "";
    public volatile long lastRouteTime = 0;
    public volatile int routedCount = 0;
    public volatile int renamedCount = 0;

    public PatternOscRouter(LX lx) {
        super(lx, "PatternOscRouter");
        this.lx = lx;
        instance = this;
    }

    /** Number of live pattern routes, for UI display. */
    public int getRouteCount() {
        synchronized (lock) {
            return routes.size();
        }
    }

    // ---- registration ---------------------------------------------------------------

    private void register(LXChannel channel, LXPattern pattern) {
        synchronized (lock) {
            if (registered.containsKey(pattern)) {
                return;
            }
            ensureUniqueName(pattern);
            String key = normalize(pattern.getLabel());
            if (!key.isEmpty()) {
                routes.put(key, pattern);
                registered.put(pattern, key);
            } else {
                // A label with no alphanumeric characters can never be addressed over OSC;
                // track it without a route so uniqueness enforcement still applies.
                registered.put(pattern, "");
                System.err.println("[PatternOscRouter] Pattern label '" + pattern.getLabel()
                    + "' has no alphanumeric characters; no OSC route can be created for it");
            }
            LXParameterListener listener = p -> onLabelChanged(pattern);
            labelListeners.put(pattern, listener);
            pattern.label.addListener(listener);
        }
    }

    private void unregister(LXPattern pattern) {
        synchronized (lock) {
            String key = registered.remove(pattern);
            if (key == null) {
                return;
            }
            if (!key.isEmpty()) {
                // Only remove the route if it still points at this pattern — a rename
                // re-keys atomically, but be defensive against stale entries.
                if (routes.get(key) == pattern) {
                    routes.remove(key);
                }
            }
            LXParameterListener listener = labelListeners.remove(pattern);
            if (listener != null) {
                try {
                    pattern.label.removeListener(listener);
                } catch (Exception x) {
                    // The label parameter may already be disposed; removal is best-effort.
                }
            }
        }
    }

    private void onLabelChanged(LXPattern pattern) {
        synchronized (lock) {
            if (enforcing || !registered.containsKey(pattern)) {
                return;
            }
            String oldKey = registered.get(pattern);
            ensureUniqueName(pattern);
            String newKey = normalize(pattern.getLabel());
            if (newKey.equals(oldKey)) {
                return;
            }
            if (!oldKey.isEmpty() && routes.get(oldKey) == pattern) {
                routes.remove(oldKey);
            }
            if (!newKey.isEmpty()) {
                routes.put(newKey, pattern);
            }
            registered.put(pattern, newKey);
            System.out.println("[PatternOscRouter] Pattern renamed: route now /GoPattern/" + oscAddressForm(pattern.getLabel()) + "/");
        }
    }

    /**
     * Enforces the global unique-normalized-name invariant. If the pattern's current
     * label collides with another registered pattern, assigns the next free numeric
     * suffix: "Awaken" -> "Awaken 2" -> "Awaken 3". If the label already ends in a
     * numeric suffix, incrementing continues from it ("Awaken 2" -> "Awaken 3").
     * Must be called with the lock held.
     */
    private void ensureUniqueName(LXPattern pattern) {
        String label = pattern.getLabel();
        String key = normalize(label);
        if (key.isEmpty()) {
            return;
        }
        LXPattern holder = routes.get(key);
        if (holder == null || holder == pattern) {
            return;
        }

        // Split an existing trailing numeric suffix: "Awaken 12" -> base "Awaken", start 13.
        String base = label;
        int next = 2;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*\\S)\\s+(\\d+)$").matcher(label);
        if (m.matches()) {
            base = m.group(1);
            try {
                next = Integer.parseInt(m.group(2)) + 1;
            } catch (NumberFormatException x) {
                next = 2;
            }
        }

        String candidate;
        String candidateKey;
        int n = next;
        int guard = 0;
        do {
            candidate = base + " " + n;
            candidateKey = normalize(candidate);
            n++;
        } while ((routes.containsKey(candidateKey) && routes.get(candidateKey) != pattern) && ++guard < 1000);

        enforcing = true;
        try {
            pattern.label.setValue(candidate);
        } finally {
            enforcing = false;
        }
        renamedCount++;
        System.out.println("[PatternOscRouter] Duplicate pattern name '" + label
            + "' renamed to '" + candidate + "' — OSC route: /GoPattern/" + oscAddressForm(candidate) + "/");
    }

    // ---- dispatch (OSC receiver thread) ----------------------------------------------

    @Override
    public boolean onGoPattern(String patternName) {
        LXPattern pattern = lookup(patternName);
        if (pattern == null) {
            return false;   // fall through to fuzzy fallback listeners
        }
        activate(pattern, "GoPattern");
        return true;
    }

    @Override
    public boolean onAutoCycle(String patternName, boolean cycle) {
        LXPattern pattern = lookup(patternName);
        if (pattern == null) {
            return false;
        }
        final LXPattern target = pattern;
        lx.engine.addTask(() -> {
            try {
                target.autoCycleEligible.setValue(cycle);
                if (cycle) {
                    LXChannel channel = target.getChannel();
                    if (channel != null) {
                        channel.goPattern(target);
                    }
                }
            } catch (Exception x) {
                System.err.println("[PatternOscRouter] AutoCycle failed for '" + target.getLabel() + "': " + x);
            }
        });
        return true;
    }

    private LXPattern lookup(String patternName) {
        String key = normalize(patternName);
        if (key.isEmpty()) {
            return null;
        }
        synchronized (lock) {
            return routes.get(key);
        }
    }

    private void activate(LXPattern pattern, String kind) {
        final LXPattern target = pattern;
        final String label = pattern.getLabel();
        lx.engine.addTask(() -> {
            try {
                LXChannel channel = target.getChannel();
                if (channel == null) {
                    System.err.println("[PatternOscRouter] '" + label + "' is not on any channel");
                    return;
                }
                channel.goPattern(target);
                lastRoutedName = label;
                lastRoutedChannel = channel.getLabel();
                lastRouteTime = System.currentTimeMillis();
                routedCount++;
                System.out.println("[PatternOscRouter] " + kind + " -> '" + label + "' on " + channel.getLabel());
            } catch (Exception x) {
                System.err.println("[PatternOscRouter] Failed to activate '" + label + "': " + x);
            }
        });
    }

    // ---- helpers ----------------------------------------------------------------------

    /**
     * How the route actually looks on the wire: the label reduced to letters and digits,
     * case preserved — the same derivation the LightCode browser applies to pattern names.
     * Used in log messages so users see the exact address to put in LightCode.
     */
    private static String oscAddressForm(String label) {
        if (label == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(label.length());
        for (int i = 0; i < label.length(); i++) {
            char c = label.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Same lenient normalization as the rest of the LightCode bridge: letters/digits only, lowercase. */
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

    @Override
    public void dispose() {
        synchronized (lock) {
            for (Map.Entry<LXPattern, LXParameterListener> entry : new ArrayList<>(labelListeners.entrySet())) {
                try {
                    entry.getKey().label.removeListener(entry.getValue());
                } catch (Exception x) {
                    // best-effort cleanup
                }
            }
            labelListeners.clear();
            routes.clear();
            registered.clear();
        }
        if (instance == this) {
            instance = null;
        }
        super.dispose();
    }
}
