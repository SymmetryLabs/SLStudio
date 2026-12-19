/**
 * Copyright 2013- Mark C. Slee, Heron Arts LLC
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 *
 * @author Mark C. Slee <mark@heronarts.com>
 */

package heronarts.lx;

import com.jogamp.common.util.ArrayHashSet;
import heronarts.lx.blend.LXBlend;
import heronarts.lx.midi.LXMidiEngine;
import heronarts.lx.midi.LXShortMessage;
import heronarts.lx.model.LXModel;
import heronarts.lx.parameter.BoundedParameter;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.parameter.EnumParameter;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.parameter.MutableParameter;
import heronarts.lx.parameter.ObjectParameter;
import heronarts.lx.parameter.BooleanParameter;

import java.util.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.symmetrylabs.slstudio.ApplicationState;
import com.symmetrylabs.slstudio.logging.CrashHandler;
import com.symmetrylabs.slstudio.logging.PatternErrorGuard;
import java.util.Collection;
import com.symmetrylabs.slstudio.presets.ChannelPresetLibrary;
import com.symmetrylabs.slstudio.effect.SpeedEffect;


import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import heronarts.lx.transform.LXVector;
import heronarts.lx.warp.LXWarp;

import static heronarts.lx.PolyBuffer.Space.RGB16;
import static heronarts.lx.PolyBuffer.Space.SRGB8;

/**
 * A channel is a single component of the engine that has a set of patterns from
 * which it plays and rotates. It also has a fader to control how this channel
 * is blended with the channels before it.
 */
public class LXChannel extends LXBus implements LXComponent.Renamable, PolyBufferProvider {

    public class Timer extends LXModulatorComponent.Timer {
        public long blendNanos;
    }

    @Override
    protected LXModulatorComponent.Timer constructTimer() {
        return new Timer();
    }

    public final LXModulatorComponent.Timer timer = constructTimer();

    /**
     * Listener interface for objects which want to be notified when the internal
     * channel state is modified.
     */
    public interface Listener extends LXBus.Listener {
        public void indexChanged(LXChannel channel);

        public void patternAdded(LXChannel channel, LXPattern pattern);

        public void patternRemoved(LXChannel channel, LXPattern pattern);

        public void patternMoved(LXChannel channel, LXPattern pattern);

        public void patternWillChange(LXChannel channel, LXPattern pattern, LXPattern nextPattern);

        public void patternDidChange(LXChannel channel, LXPattern pattern);

        /** Fired when an effect is added to a specific pattern's chain (per-pattern effects). */
        default void patternEffectAdded(LXChannel channel, LXPattern pattern, LXEffect effect) {}

        /** Fired when an effect is removed from a specific pattern's chain. */
        default void patternEffectRemoved(LXChannel channel, LXPattern pattern, LXEffect effect) {}

        /** Fired when a pattern-scoped effect is reordered. */
        default void patternEffectMoved(LXChannel channel, LXPattern pattern, LXEffect effect) {}

        /** Fired when a warp is added to a specific pattern's chain (per-pattern warps). */
        default void patternWarpAdded(LXChannel channel, LXPattern pattern, LXWarp warp) {}

        /** Fired when a warp is removed from a specific pattern's chain. */
        default void patternWarpRemoved(LXChannel channel, LXPattern pattern, LXWarp warp) {}

        /** Fired when a pattern-scoped warp is reordered. */
        default void patternWarpMoved(LXChannel channel, LXPattern pattern, LXWarp warp) {}

        /** Fired when a pattern bank is added. */
        default void bankAdded(LXChannel channel, LXPatternBank bank) {}

        /** Fired when a pattern bank is removed. */
        default void bankRemoved(LXChannel channel, LXPatternBank bank) {}

        /** Fired when a pattern bank is moved. */
        default void bankMoved(LXChannel channel, LXPatternBank bank) {}
        default void lookAdded(LXChannel channel, LXPatternLook look) {}
        default void lookRemoved(LXChannel channel, LXPatternLook look) {}
        default void lookChanged(LXChannel channel) {}
    }

    public interface MidiListener {
        public void midiReceived(LXChannel channel, LXShortMessage message);
    }

    /**
     * Utility class to extend in cases where only some methods need overriding.
     */
    public abstract static class AbstractListener implements Listener {

        @Override
        public void indexChanged(LXChannel channel) {
        }

        @Override
        public void warpAdded(LXBus channel, LXWarp warp) {
        }

        @Override
        public void warpRemoved(LXBus channel, LXWarp warp) {
        }

        @Override
        public void warpMoved(LXBus channel, LXWarp warp) {
        }

        @Override
        public void effectAdded(LXBus channel, LXEffect effect) {
        }

        @Override
        public void effectRemoved(LXBus channel, LXEffect effect) {
        }

        @Override
        public void effectMoved(LXBus channel, LXEffect effect) {
        }

        @Override
        public void patternAdded(LXChannel channel, LXPattern pattern) {
        }

        @Override
        public void patternRemoved(LXChannel channel, LXPattern pattern) {
        }

        @Override
        public void patternMoved(LXChannel channel, LXPattern pattern) {
        }

        @Override
        public void patternWillChange(LXChannel channel, LXPattern pattern,
                                                                    LXPattern nextPattern) {
        }

        @Override
        public void patternDidChange(LXChannel channel, LXPattern pattern) {
        }
    }

    private final List<Listener> listeners = new ArrayList<Listener>();
    private final List<Listener> listenerSnapshot = new ArrayList<Listener>();
    private final List<MidiListener> midiListeners = new ArrayList<MidiListener>();

    public enum CrossfadeGroup {
        BYPASS,
        A,
        B
    }

    ;

    /**
     * The index of this channel in the engine.
     */
    private int index;

    /**
     * Which pattern is focused in the channel
     */
    public final DiscreteParameter focusedPattern;

    /**
     * Whether this channel is enabled.
     */
    public final BooleanParameter enabled =
            new BooleanParameter("On", true)
                    .setDescription("Sets whether this channel is on or off");

    /**
     * The color space that this channel renders to.
     */
    public final EnumParameter<PolyBuffer.Space> colorSpace =
            new EnumParameter<>("Color Space", RGB16)
                    .setDescription("Selects the color space for this channel");

    /**
     * Crossfade group this channel belongs to
     */
    public final EnumParameter<CrossfadeGroup> crossfadeGroup =
            new EnumParameter<CrossfadeGroup>("Group", CrossfadeGroup.BYPASS)
                    .setDescription("Assigns this channel to crossfader group A or B");

    /**
     * Whether this channel should listen to MIDI events
     */
    public final BooleanParameter midiMonitor =
            new BooleanParameter("MIDI Monitor", false)
                    .setDescription("Enables or disables monitoring of live MIDI input on this channel");

    /**
     * Which channel MIDI messages this channel observes
     */
    public final EnumParameter<LXMidiEngine.Channel> midiChannel =
            new EnumParameter<LXMidiEngine.Channel>("MIDI Channel", LXMidiEngine.Channel.OMNI)
                    .setDescription("Determines which MIDI channel is responded to");

    /**
     * Whether this channel should show in the cue UI.
     */
    public final BooleanParameter cueActive =
            new BooleanParameter("Cue", false)
                    .setDescription("Toggles the channel CUE state, determining whether it is shown in the preview window");

    /**
     * Whether auto pattern transition is enabled on this channel
     */
    public final BooleanParameter autoCycleEnabled =
            new BooleanParameter("Auto-Cycle", false)
                    .setDescription("When enabled, this channel will automatically cycle between its patterns");

    /**
     * Time in milliseconds after which transition thru the pattern set is automatically initiated.
     */
    public final BoundedParameter autoCycleTimeSecs = (BoundedParameter)
            new BoundedParameter("Cycle Time", 60, .1, 10 * 60)
                    .setDescription("Sets the number of seconds after which the channel cycles to the next pattern")
                    .setUnits(LXParameter.Units.SECONDS);

    public final BoundedParameter transitionTimeSecs = (BoundedParameter)
            new BoundedParameter("Trans Time", 5, .1, 180)
                    .setDescription("Sets the duration of blending transitions between patterns")
                    .setUnits(LXParameter.Units.SECONDS);

    public final BooleanParameter transitionEnabled =
            new BooleanParameter("Transitions", false)
                    .setDescription("When enabled, transitions between patterns use a blend");

    public final ObjectParameter<LXBlend> transitionBlendMode;

    public final CompoundParameter fader =
            new CompoundParameter("Fader", 0)
                    .setDescription("Sets the alpha level of the output of this channel");

    public final BooleanParameter autoDisable =
                    new BooleanParameter("Auto Disable", true)
                                    .setDescription("If true, disables the channel when the fader goes to zero");

    public final ObjectParameter<LXBlend> blendMode;
    public final ObjectParameter<LXBlend> patternBlendMode;

    public final MutableParameter controlSurfaceFocusIndex = (MutableParameter)
            new MutableParameter("Surface Focus Index", 0)
                    .setDescription("Control surface focus index");

    public final MutableParameter controlSurfaceFocusLength = (MutableParameter)
            new MutableParameter("Surface Focus Length", 0)
                    .setDescription("Control surface focus length");

    public final BoundedParameter speed =
            new BoundedParameter("Speed", 1, 0, 2)
                    .setDescription("Overall speed adjustement to all components in this channel");

    public final BooleanParameter editorVisible =
            new BooleanParameter("Editor Visible", true)
                    .setDescription("Sets whether this channel is visible for editing in the look editor");

//    public final BooleanParameter blendPatterns =
//        new BooleanParameter("BlendPatterns", ApplicationState.inVolumeMode()) // defaults to true for Volume, false for SLStudio
//            .setDescription("If true, all patterns in the channel are run and blended together. If false, only the active pattern is run.");
    public final BooleanParameter blendPatterns =
        new BooleanParameter("Blend Patterns", false) // defaults to true for Volume, false for SLStudio
            .setDescription("If true, all patterns in the channel are run and blended together. If false, only the active pattern is run.");

    public final BooleanParameter acceptSwatches =
        new BooleanParameter("Accept Swatches", true)
            .setDescription("If true, components in this channel will be updated when swatches are applied.");

    private final List<LXPattern> mutablePatterns = new ArrayList<LXPattern>();
    public final List<LXPattern> patterns = Collections.unmodifiableList(mutablePatterns);
    public static final Map<String, LXPattern> allPatterns = new HashMap<String, LXPattern>();

    /** Per-pattern effect chains. Effects in here are only run when their key pattern is active. */
    private final Map<LXPattern, List<LXEffect>> patternEffects = new IdentityHashMap<>();
    /** Per-pattern warp chains. Warps in here are only applied when their key pattern is active. */
    private final Map<LXPattern, List<LXWarp>> patternWarps = new IdentityHashMap<>();

    /** Pattern banks - each bank can run concurrently with its own active pattern */
    private final List<LXPatternBank> mutableBanks = new ArrayList<>();
    public final List<LXPatternBank> banks = Collections.unmodifiableList(mutableBanks);

    /** Currently focused bank for UI operations */
    public final DiscreteParameter focusedBank;
    private boolean updatingFocus;

    /**
     * A local buffer used for transition blending and effects on this channel
     */
    private final PolyBuffer polyBuffer;

    private final List<LXPatternLook> mutableLooks = new ArrayList<>();
    public final List<LXPatternLook> looks = Collections.unmodifiableList(mutableLooks);
    public final DiscreteParameter focusedLook = new DiscreteParameter("Focused Look", 0, 1);
    private int activeLook, nextLook;
    private long lookStartMillis;
    private double transitionProgress, autoCycleProgress;
    private LXBlend lookTransition;
    private PolyBuffer incoming;
    private boolean loadingLooks;

    public int linkedPreset = 0;

    ChannelThread thread = new ChannelThread();

    private static int channelThreadCount = 1;

    class ChannelThread extends Thread {

        ChannelThread() {
            super("LXChannel thread #" + channelThreadCount++);
            setDaemon(true);
            CrashHandler.applyTo(this);
        }

        boolean hasStarted = false;
        boolean workReady = true;
        double deltaMs;

        class Signal {
            boolean workDone = false;
        }

        Signal signal = new Signal();

        @Override
        public void run() {
            System.out.println("LXEngine Channel thread started [" + getLabel() + "]");
            while (!isInterrupted()) {
                synchronized (this) {
                    try {
                        while (!this.workReady) {
                            wait();
                        }
                    } catch (InterruptedException ix) {
                        // Channel is finished
                        break;
                    }
                    this.workReady = false;
                }
                try {
                    loop(this.deltaMs);
                } catch (Throwable t) {
                    PatternErrorGuard.report("channel " + getLabel(), t);
                }
                synchronized (this.signal) {
                    this.signal.workDone = true;
                    this.signal.notify();
                }
            }
            System.out.println("LXEngine Channel thread finished [" + getLabel() + "]");
        }
    }

    ;

    LXChannel(LX lx, int index, LXPattern[] patterns) {
        super(lx, "Channel-" + (index + 1));
        this.index = index;
        this.label.setDescription("The name of this channel");
        this.polyBuffer = new PolyBuffer(lx);

        this.focusedPattern =
                new DiscreteParameter("Focused Pattern", 0, Integer.max(patterns.length, 1))
                        .setDescription("Which pattern has focus in the UI");

        this.focusedBank =
                new DiscreteParameter("Focused Bank", 0, 1)
                        .setDescription("Which pattern bank has focus in the UI");

        this.focusedBank.addListener(p -> {
            LXPatternBank focused = getFocusedBank();
            if (focused != null) {
                onBankPatternFocused(focused);
            }
        });
        this.focusedPattern.addListener(p -> {
            int flatIndex = focusedPattern.getValuei();
            if (updatingFocus || focusedPattern.isBanging() || flatIndex >= this.patterns.size()) return;
            LXPattern selected = getPattern(flatIndex);
            for (LXPatternBank bank : banks) {
                int local = bank.patterns.indexOf(selected);
                if (local >= 0) {
                    bank.focusedPattern.setValue(local);
                    focusedBank.setValue(bank.getIndex());
                    break;
                }
            }
        });

        this.blendMode = new ObjectParameter<LXBlend>("Blend", lx.engine.channelBlends)
                .setDescription("Specifies the blending function used for the channel fader");
        this.patternBlendMode = new ObjectParameter<LXBlend>("Blending", lx.engine.channelBlends)
            .setDescription("Specifies the blending function used for blending patterns together when blendPatterns is set");

        this.transitionBlendMode = new ObjectParameter<LXBlend>("Trans Blend", lx.engine.crossfaderBlends)
                .setDescription("Specifies the blending function used for transitions between patterns on the channel");


        lookStartMillis = lx.engine.nowMillis;
        focusedLook.addListener(p -> {
            int row = focusedLook.getValuei();
            LXPatternBank first = null;
            for (LXPatternBank bank : banks) {
                if (row < bank.patterns.size()) {
                    if (first == null) first = bank;
                    bank.focusedPattern.setValue(row);
                }
            }
            if (first != null && row >= getFocusedBank().patterns.size()) {
                focusedBank.setValue(first.getIndex());
            }
        });

        LXPatternBank defaultBank = new LXPatternBank(lx, this, 0);
        this.mutableBanks.add(defaultBank);
        for (LXPattern pattern : patterns) {
            defaultBank.addPattern(pattern);
        }

        this.autoCycleEnabled.addListener(p -> {
            if (((BooleanParameter) p).isOn()) {
                this.blendPatterns.setValue(false);
            }
        });

        this.blendPatterns.addListener(p -> {
            if (this.autoCycleEnabled.isOn()) {
                this.blendPatterns.setValue(false);
            }
        });

        final double[] lastFader = new double[] { this.fader.getValue() };

        this.fader.addListener(p -> {
            if (this.autoDisable.isOn()) {
                double newFader = this.fader.getValue();
                double oldFader = lastFader[0];
                lastFader[0] = newFader;
                if (oldFader <= 0 && newFader > 0) {
                    this.enabled.setValue(true);
                } else if (newFader <= 0) {
                    this.enabled.setValue(false);
                }
            }
        });

        addParameter("enabled", this.enabled);
        addParameter("cue", this.cueActive);
        addParameter("midiMonitor", this.midiMonitor);
        addParameter("midiChannel", this.midiChannel);
        addParameter("autoCycleEnabled", this.autoCycleEnabled);
        addParameter("autoCycleTimeSecs", this.autoCycleTimeSecs);
        addParameter("fader", this.fader);
        addParameter("crossfadeGroup", this.crossfadeGroup);
        addParameter("blendMode", this.blendMode);
        addParameter("transitionEnabled", this.transitionEnabled);
        addParameter("transitionTimeSecs", this.transitionTimeSecs);
        addParameter("transitionBlendMode", this.transitionBlendMode);
        addParameter("autoDisable", this.autoDisable);
        addParameter("speed", this.speed);
        addParameter("editorVisible", this.editorVisible);
        addParameter("patternBlendMode", this.patternBlendMode);
        addParameter("blendPatterns", this.blendPatterns);

        if (this.autoDisable.isOn()) {
            this.enabled.setValue(this.fader.getValue() > 0);
        }
    }

    boolean shouldRun() {
        return this.enabled.isOn();
    }

    public String getOscAddress() {
        return "/lx/channel/" + (this.index+1);
    }

    @Override
    public void onParameterChanged(LXParameter p) {
        if (p == autoCycleEnabled && lookTransition == null) {
            lookStartMillis = lx.engine.nowMillis;
        } else if (p == this.cueActive) {
            if (this.cueActive.isOn()) {
                LXLook parent = getParentLook();
                if (parent != null) {
                    parent.cueA.setValue(false);
                    parent.cueB.setValue(false);
                }
            }
        }
    }

    @Override
    protected void onModelChanged(LXModel model) {
        super.onModelChanged(model);
        for (LXPatternLook look : looks) look.setModel(model);
        for (LXPattern pattern : this.mutablePatterns) {
            pattern.setModel(model);
        }
        for (LXPatternBank bank : banks) {
            for (LXEffect effect : bank.bankEffects) effect.setModel(model);
        }
        for (List<LXEffect> list : this.patternEffects.values()) {
            for (LXEffect e : list) {
                e.setModel(model);
            }
        }
        for (List<LXWarp> list : this.patternWarps.values()) {
            for (LXWarp w : list) {
                w.setModel(model);
            }
        }
    }

    public final void addListener(Listener listener) {
        super.addListener(listener);
        this.listeners.add(listener);
    }

    public final void removeListener(Listener listener) {
        super.removeListener(listener);
        this.listeners.remove(listener);
    }

    public LXChannel addMidiListener(MidiListener listener) {
        this.midiListeners.add(listener);
        return this;
    }

    public LXChannel removeMidiListener(MidiListener listener) {
        this.midiListeners.remove(listener);
        return this;
    }

    public void midiMessage(LXShortMessage message) {
        for (MidiListener listener : this.midiListeners) {
            listener.midiReceived(this, message);
        }
        midiDispatch(message);
    }

    public void midiDispatch(LXShortMessage message) {
        LXPattern activePattern = getActivePattern();
        if (activePattern != null) message.dispatch(activePattern);
        LXPattern nextPattern = getNextPattern();
        if (nextPattern != null && nextPattern != activePattern) {
            message.dispatch(nextPattern);
        }
    }

    final LXChannel setIndex(int index) {
        if (this.index != index) {
            this.index = index;
            for (LXBus.Listener listener : this.listeners) {
                ((LXChannel.Listener)listener).indexChanged(this);
            }
        }
        return this;
    }

    public final int getIndex() {
        return this.index;
    }

    public final List<LXPattern> getPatterns() {
        return this.patterns;
    }

    public final LXPattern getPattern(int index) {
        return this.mutablePatterns.get(index);
    }

    public final LXPattern getPattern(String label) {
        for (LXPattern pattern : this.patterns) {
            if (pattern.getLabel().equals(label)) {
                return pattern;
            }
        }
        return null;
    }

    public final LXPattern getPatternByClassName(String className) {
        for (LXPattern pattern : this.patterns) {
            if (pattern.getClass().getName().equals(className)) {
                return pattern;
            }
        }
        return null;
    }

    public final LXChannel setPatterns(LXPattern[] patterns) {
        if (patterns == null) throw new IllegalArgumentException("May not set null pattern array");
        for (LXPattern pattern : patterns) Objects.requireNonNull(pattern, "Null pattern");
        for (LXPattern pattern : new ArrayList<>(this.patterns)) removePattern(pattern);
        for (LXPattern pattern : patterns) addPattern(pattern);
        return this;
    }

    private int noiseNumber = 1;
    public final LXChannel addPattern(LXPattern pattern) {
        getFocusedBank().addPattern(pattern);
        return this;
    }

    // Legacy channel/OSC indexes follow bank order, never the bank-local selection index.
    void reindexPatterns() {
        mutablePatterns.clear();
        for (LXPatternBank bank : banks) mutablePatterns.addAll(bank.patterns);
        LXUtils.updateIndexes(mutablePatterns);
        int rows = 0;
        for (LXPatternBank bank : banks) rows = Math.max(rows, bank.patterns.size());
        while (looks.size() > rows) {
            LXPatternLook look = mutableLooks.remove(looks.size() - 1);
            for (Listener listener : listeners) listener.lookRemoved(this, look);
            look.dispose();
        }
        while (looks.size() < rows) {
            LXPatternLook look = new LXPatternLook(this, looks.size());
            mutableLooks.add(look);
            for (Listener listener : listeners) listener.lookAdded(this, look);
        }
        int last = Math.max(0, rows - 1);
        activeLook = Math.min(activeLook, last);
        nextLook = Math.min(nextLook, last);
        focusedLook.setValue(Math.min(focusedLook.getValuei(), last));
        focusedLook.setRange(last + 1);
        updatingFocus = true;
        focusedPattern.setRange(Math.max(1, patterns.size()));
        updatingFocus = false;
        if (!loadingLooks) {
            for (LXPatternBank bank : banks) bank.reconcileActivePattern();
        }
    }

    void onPatternAdded(LXPattern pattern) {
        reindexPatterns();
        String patternString = pattern.toString();
        if (patternString.equals("Noise[Channel-9 | Noise]")) {

            allPatterns.put(patternString + noiseNumber, pattern);
            noiseNumber++;
        }
        else {
            allPatterns.put(patternString, pattern);
        }
        System.out.println(patternString);

        this.listenerSnapshot.clear();
        this.listenerSnapshot.addAll(this.listeners);
        for (Listener listener : this.listenerSnapshot) {
            listener.patternAdded(this, pattern);
        }
        onBankPatternFocused(getFocusedBank());
        com.symmetrylabs.slstudio.lightcode.PatternOscRouter.handlePatternAdded(this, pattern);
    }

    public final LXChannel removePattern(LXPattern pattern) {
        for (LXPatternBank bank : banks) {
            if (bank.patterns.contains(pattern)) {
                bank.removePattern(pattern);
                break;
            }
        }
        return this;
    }

    void onPatternRemoved(LXPattern pattern) {
        disposePatternScopedComponents(pattern);
        for (Listener listener : new ArrayList<>(listeners)) listener.patternRemoved(this, pattern);
        onBankPatternFocused(getFocusedBank());
    }

    public LXChannel movePattern(LXPattern pattern, int index) {
        for (LXPatternBank bank : banks) {
            if (bank.patterns.contains(pattern)) {
                int local = index - bank.patterns.get(0).getIndex();
                if (local >= 0 && local < bank.patterns.size()) bank.movePattern(pattern, local);
                break;
            }
        }
        return this;
    }

    void onPatternMoved(LXPattern pattern) {
        for (Listener listener : listeners) listener.patternMoved(this, pattern);
        onBankPatternFocused(getFocusedBank());
    }

    void onPatternWillChange(LXPattern active, LXPattern next) {
        for (Listener listener : listeners) listener.patternWillChange(this, active, next);
    }

    void onPatternDidChange(LXPattern active) {
        for (Listener listener : listeners) listener.patternDidChange(this, active);
    }

    public Collection<LXComponent> allComponents() {
        ArrayList<LXComponent> components = new ArrayList<>();
        components.addAll(mutablePatterns);
        for (LXPatternLook look : looks) {
            components.add(look);
            components.addAll(look.effects);
        }
        for (LXPatternBank bank : banks) {
            components.add(bank);
            components.addAll(bank.bankEffects);
        }
        components.addAll(mutableEffects);
        components.addAll(mutableWarps);
        for (List<LXEffect> es : patternEffects.values()) components.addAll(es);
        for (List<LXWarp> ws : patternWarps.values()) components.addAll(ws);
        return components;
    }

    // -----------------------------------------------------------------------
    // Per-pattern effects / warps API
    // -----------------------------------------------------------------------

    /**
     * Returns the (mutable, live) list of effects scoped to the given pattern.
     * Effects in this list only run while the given pattern is active.
     */
    public List<LXEffect> getPatternEffects(LXPattern pattern) {
        return patternEffects.computeIfAbsent(pattern, k -> new ArrayList<>());
    }

    /**
     * Returns the (mutable, live) list of warps scoped to the given pattern.
     * Warps in this list only apply while the given pattern is active.
     */
    public List<LXWarp> getPatternWarps(LXPattern pattern) {
        return patternWarps.computeIfAbsent(pattern, k -> new ArrayList<>());
    }

    public LXChannel addPatternEffect(LXPattern pattern, LXEffect effect) {
        List<LXEffect> list = getPatternEffects(pattern);
        list.add(effect);
        effect.setBus(this);
        effect.setPattern(pattern);
        LXUtils.updateIndexes(list);
        for (Listener l : this.listeners) {
            l.patternEffectAdded(this, pattern, effect);
        }
        return this;
    }

    public LXChannel removePatternEffect(LXPattern pattern, LXEffect effect) {
        List<LXEffect> list = getPatternEffects(pattern);
        int idx = list.indexOf(effect);
        if (idx >= 0) {
            effect.setIndex(-1);
            effect.setPattern(null);
            list.remove(idx);
            LXUtils.updateIndexes(list);
            for (Listener l : this.listeners) {
                l.patternEffectRemoved(this, pattern, effect);
            }
            effect.dispose();
        }
        return this;
    }

    public LXChannel movePatternEffect(LXPattern pattern, LXEffect effect, int index) {
        List<LXEffect> list = getPatternEffects(pattern);
        list.remove(effect);
        list.add(index, effect);
        LXUtils.updateIndexes(list);
        for (Listener l : this.listeners) {
            l.patternEffectMoved(this, pattern, effect);
        }
        return this;
    }

    public LXChannel addPatternWarp(LXPattern pattern, LXWarp warp) {
        List<LXWarp> list = getPatternWarps(pattern);
        list.add(warp);
        warp.setBus(this);
        warp.setPattern(pattern);
        LXUtils.updateIndexes(list);
        for (Listener l : this.listeners) {
            l.patternWarpAdded(this, pattern, warp);
        }
        return this;
    }

    public LXChannel removePatternWarp(LXPattern pattern, LXWarp warp) {
        List<LXWarp> list = getPatternWarps(pattern);
        int idx = list.indexOf(warp);
        if (idx >= 0) {
            warp.setIndex(-1);
            warp.setPattern(null);
            list.remove(idx);
            LXUtils.updateIndexes(list);
            for (Listener l : this.listeners) {
                l.patternWarpRemoved(this, pattern, warp);
            }
            warp.dispose();
        }
        return this;
    }

    public LXChannel movePatternWarp(LXPattern pattern, LXWarp warp, int index) {
        List<LXWarp> list = getPatternWarps(pattern);
        list.remove(warp);
        list.add(index, warp);
        LXUtils.updateIndexes(list);
        for (Listener l : this.listeners) {
            l.patternWarpMoved(this, pattern, warp);
        }
        return this;
    }

    void disposePatternScopedComponents(LXPattern pattern) {
        List<LXEffect> es = patternEffects.remove(pattern);
        if (es != null) {
            for (LXEffect e : es) {
                for (Listener listener : listeners) listener.patternEffectRemoved(this, pattern, e);
                e.dispose();
            }
        }
        List<LXWarp> ws = patternWarps.remove(pattern);
        if (ws != null) {
            for (LXWarp w : ws) {
                for (Listener listener : listeners) listener.patternWarpRemoved(this, pattern, w);
                w.dispose();
            }
        }
    }

    public LXChannel addBank() {
        LXPatternBank bank = new LXPatternBank(this.lx, this, 0);
        this.mutableBanks.add(bank);
        LXUtils.updateIndexes(this.mutableBanks);
        this.focusedBank.setRange(this.mutableBanks.size());
        for (Listener listener : this.listeners) {
            listener.bankAdded(this, bank);
        }
        return this;
    }

    public LXChannel removeBank(LXPatternBank bank) {
        if (this.mutableBanks.size() <= 1) {
            return this;
        }
        int index = this.mutableBanks.indexOf(bank);
        if (index >= 0) {
            LXPatternBank focused = getFocusedBank();
            bank.clearContents();
            this.mutableBanks.remove(index);
            LXUtils.updateIndexes(this.mutableBanks);
            this.focusedBank.setRange(Math.max(1, this.mutableBanks.size()));
            if (focused != bank) focusedBank.setValue(focused.getIndex());
            onBankPatternFocused(getFocusedBank());
            for (Listener listener : this.listeners) {
                listener.bankRemoved(this, bank);
            }
            bank.dispose();
        }
        return this;
    }

    public LXChannel moveBank(LXPatternBank bank, int index) {
        LXPatternBank focused = getFocusedBank();
        this.mutableBanks.remove(bank);
        this.mutableBanks.add(index, bank);
        LXUtils.updateIndexes(this.mutableBanks);
        reindexPatterns();
        focusedBank.setValue(focused.getIndex());
        onBankPatternFocused(focused);
        for (Listener listener : this.listeners) {
            listener.bankMoved(this, bank);
        }
        return this;
    }

    public LXPatternBank getFocusedBank() {
        if (this.mutableBanks.isEmpty()) {
            return null;
        }
        int index = this.focusedBank.getValuei();
        if (index < 0 || index >= this.mutableBanks.size()) {
            return null;
        }
        return this.mutableBanks.get(index);
    }

    /**
     * Mirrors the focused bank's focused pattern onto this channel, so that the UI
     * shows the parameters of the pattern selected within the focused bank.
     */
    void onBankPatternFocused(LXPatternBank bank) {
        if (bank != getFocusedBank()) {
            return;
        }
        LXPattern pattern = bank.getFocusedPattern();
        if (pattern == null) {
            focusedPattern.bang();
            return;
        }
        focusedLook.setValue(bank.focusedPattern.getValuei());
        int index = this.mutablePatterns.indexOf(pattern);
        if (index >= 0 && index < this.focusedPattern.getRange()) {
            updatingFocus = true;
            if (this.focusedPattern.getValuei() == index) {
                this.focusedPattern.bang();
            } else {
                this.focusedPattern.setValue(index);
            }
            updatingFocus = false;
        }
    }

    public List<LXPatternBank> getBanks() {
        return this.banks;
    }

    public final int getFocusedPatternIndex() {
        return this.focusedPattern.getValuei();
    }

    public final LXPattern getFocusedPattern() {
        return getFocusedBank().getFocusedPattern();
    }

    public final int getActivePatternIndex() {
        LXPattern active = getActivePattern();
        return active == null ? -1 : active.getIndex();
    }

    public final LXPattern getActivePattern() {
        return patternAtRow(activeLook);
    }

    public final int getNextPatternIndex() {
        LXPattern next = getNextPattern();
        return next == null ? -1 : next.getIndex();
    }

    public final LXPattern getNextPattern() {
        return patternAtRow(nextLook);
    }

    private LXPattern patternAtRow(int row) {
        LXPatternBank focused = getFocusedBank();
        if (row < focused.patterns.size()) return focused.patterns.get(row);
        for (LXPatternBank bank : banks) {
            if (row < bank.patterns.size()) return bank.patterns.get(row);
        }
        return null;
    }

    public LXPatternLook getFocusedLook() {
        int row = focusedLook.getValuei();
        return row < looks.size() ? looks.get(row) : null;
    }

    public int getActiveLookIndex() { return activeLook; }
    public int getNextLookIndex() { return nextLook; }

    public final LXBus goPrev() {
        if (!looks.isEmpty()) goLook((activeLook + looks.size() - 1) % looks.size());
        return this;
    }

    public final LXBus goNext() {
        for (int offset = 1; offset < looks.size(); offset++) {
            int row = (activeLook + offset) % looks.size();
            if (looks.get(row).isCycleEligible()) {
                goLook(row);
                break;
            }
        }
        return this;
    }

    public void goLook(int row) {
        if (row < 0 || row >= looks.size()) return;
        finishLookTransition();
        if (row == activeLook) return;
        nextLook = row;
        lookStartMillis = lx.engine.nowMillis;
        lookTransition = transitionEnabled.isOn() ? transitionBlendMode.getObject() : null;
        onPatternWillChange(getActivePattern(), getNextPattern());
        for (LXPatternBank bank : banks) bank.startLookChange(lookTransition != null);
        if (lookTransition == null) finishLookTransition();
        else for (Listener listener : listeners) listener.lookChanged(this);
    }

    void finishLookTransition() {
        if (activeLook == nextLook) return;
        for (LXPatternBank bank : banks) {
            LXPattern old = bank.getActivePattern();
            if (old != null) old.onInactive();
        }
        activeLook = nextLook;
        boolean transitioning = lookTransition != null;
        lookTransition = null;
        lookStartMillis = lx.engine.nowMillis;
        transitionProgress = autoCycleProgress = 0;
        for (LXPatternBank bank : banks) bank.endLookChange(transitioning);
        onPatternDidChange(getActivePattern());
        for (Listener listener : listeners) listener.lookChanged(this);
    }

    public final LXBus goPattern(LXPattern pattern) {
        for (LXPatternBank bank : banks) {
            if (bank.patterns.contains(pattern)) {
                bank.goPattern(pattern);
                break;
            }
        }
        return this;
    }

    public final LXBus goIndex(int i) {
        if (i >= 0 && i < patterns.size()) goPattern(patterns.get(i));
        return this;
    }

    public LXLook getParentLook() {
        LXComponent parent = getParent();
        if (parent != null && parent instanceof LXLook) {
            return (LXLook) parent;
        }
        return null;
    }

    public LXBus disableAutoTransition() {
        this.autoCycleEnabled.setValue(false);
        return this;
    }

    /**
     * Enable automatic transition from pattern to pattern on this channel
     *
     * @param autoTransitionThreshold time in seconds
     * @return
     */
    public LXBus enableAutoTransition(double autoTransitionThreshold) {
        this.autoCycleTimeSecs.setValue(autoTransitionThreshold);
        this.autoCycleEnabled.setValue(true);
        return this;
    }

    /**
     * Return progress towards making a cycle
     *
     * @return amount of progress towards the next cycle
     */
    public double getAutoCycleProgress() {
        return autoCycleProgress;
    }

    /**
     * Return progress through a transition
     *
     * @return amount of progress thru current transition
     */
    public double getTransitionProgress() {
        return transitionProgress;
    }

    protected void setVectorArray(LXVector[] newVectorArray, LXWarp newVectorSource) {
        super.setVectorArray(newVectorArray, newVectorSource);
        for (LXPattern pattern : patterns) {
            pattern.onVectorsChanged();
        }
    }

    private void renderLooks(double deltaMs, PolyBuffer.Space space) {
        if (looks.isEmpty()) {
            polyBuffer.setZero();
            return;
        }
        for (LXPatternBank bank : banks) bank.loop(deltaMs);
        // The legacy single-bank editor can explicitly enable simultaneous patterns.
        if (banks.size() == 1 && blendPatterns.isOn()) {
            boolean first = true;
            for (LXPatternLook look : looks) {
                if (!patterns.get(look.index).enabled.isOn()) continue;
                if (first) {
                    look.render(deltaMs, polyBuffer, space, false);
                    first = false;
                } else {
                    if (incoming == null) incoming = new PolyBuffer(lx);
                    look.render(deltaMs, incoming, space, false);
                    patternBlendMode.getObject().blend(polyBuffer, incoming, 1, polyBuffer, space);
                }
            }
            if (first) polyBuffer.setZero();
            return;
        }
        if (lookTransition != null) {
            transitionProgress = (lx.engine.nowMillis - lookStartMillis) / (1000 * transitionTimeSecs.getValue());
            if (transitionProgress >= 1) finishLookTransition();
        }
        if (lookTransition == null) {
            autoCycleProgress = Math.min(1, (lx.engine.nowMillis - lookStartMillis) / (1000 * autoCycleTimeSecs.getValue()));
            if (autoCycleEnabled.isOn() && autoCycleProgress >= 1) goNext();
        }
        looks.get(activeLook).render(deltaMs, polyBuffer, space, lookTransition != null);
        if (lookTransition != null) {
            if (incoming == null) incoming = new PolyBuffer(lx);
            looks.get(nextLook).render(deltaMs, incoming, space, false);
            lookTransition.loop(deltaMs);
            if (transitionProgress < .5) {
                lookTransition.blend(polyBuffer, incoming, transitionProgress * 2, polyBuffer, space);
            } else {
                lookTransition.blend(incoming, polyBuffer, (1 - transitionProgress) * 2, polyBuffer, space);
            }
        }
    }

    static double scaledTime(double deltaMs, List<LXEffect> chain) {
        if (chain != null) {
            for (LXEffect effect : chain) {
                if (effect instanceof SpeedEffect && effect.isEnabled()) {
                    return deltaMs * ((SpeedEffect) effect).speed.getValue();
                }
            }
        }
        return deltaMs;
    }

    @Override
    public void loop(double deltaMs) {
        long loopStart = System.nanoTime();
        deltaMs = scaledTime(deltaMs * this.speed.getValue(), effects);

        // Run modulators and components
        super.loop(deltaMs);

        // Detect in-place geometry updates so spatial warps/patterns refresh
        boolean geometryChanged = (model != null && model.geometryVersion != this.lastModelGeometryVersion);
        if (geometryChanged) {
            this.lastModelGeometryVersion = model.geometryVersion;
            for (LXPatternBank bank : banks) bank.invalidateRenderedLayer();
        }

        // Apply channel warps
        LXWarp nextInputSource = null;
        LXVector[] nextInputVectors = model.getVectorArray();
        boolean nextInputChanged = geometryChanged;
        for (LXWarp warp : warps) {
            if (warp.isEnabled()) {
                warp.setInputVectors(nextInputSource, nextInputVectors, nextInputChanged);
                nextInputChanged = warp.applyWarp(deltaMs);
                nextInputSource = warp;
                nextInputVectors = warp.getOutputVectors();
            }
        }
        if (geometryChanged || nextInputVectors != vectorArray || nextInputSource != vectorSource || nextInputChanged) {
            setVectorArray(nextInputVectors, nextInputSource);
        }

        renderLooks(deltaMs, colorSpace.getEnum());

        // Apply channel-level effects
        final double effectDeltaMs = deltaMs;
        for (LXEffect e : effects) {
            final LXEffect effect = e;
            PatternErrorGuard.run(effect, "channel effect " + effect.getLabel(), () -> {
                effect.setPolyBuffer(polyBuffer);
                effect.loop(effectDeltaMs);
            });
        }

        this.timer.loopNanos = System.nanoTime() - loopStart;
    }

    /**
     * Run a single pattern with its pattern-scoped warps and effects.
     * Warps temporarily mutate the channel's vectorArray; the caller is responsible
     * for restoring it after the pattern and its effects have run.
     */
    void runPatternScoped(LXPattern pat, double deltaMs, PolyBuffer.Space space, PolyBuffer layer) {
        if (PatternErrorGuard.isQuarantined(pat)) {
            layer.setZero();
            return;
        }

        List<LXWarp> pWarps = patternWarps.get(pat);
        LXVector[] curVecs = vectorArray;
        LXWarp curSource = vectorSource;
        if (pWarps != null) {
            for (LXWarp w : pWarps) {
                if (!w.isEnabled()) {
                    continue;
                }
                final LXWarp warp = w;
                final LXWarp inSource = curSource;
                final LXVector[] inVecs = curVecs;
                boolean ok = PatternErrorGuard.run(
                    warp, "warp " + warp.getLabel() + " on pattern " + pat.getLabel(),
                    () -> {
                        warp.setInputVectors(inSource, inVecs, false);
                        warp.applyWarp(deltaMs);
                    });
                if (ok) {
                    curSource = warp;
                    curVecs = warp.getOutputVectors();
                }
            }
        }
        if (curVecs != vectorArray || curSource != vectorSource) {
            setVectorArray(curVecs, curSource);
        }

        // Scale deltaMs by any SpeedEffect in this pattern's per-pattern effects
        List<LXEffect> pEffects = patternEffects.get(pat);
        final double loopDeltaMs = scaledTime(deltaMs, pEffects);
        boolean patternOk = PatternErrorGuard.run(pat, "pattern " + pat.getLabel(), () -> {
            pat.setPreferredSpace(space);
            pat.loop(loopDeltaMs);
        });
        if (!patternOk) {
            layer.setZero();
            return;
        }

        // Snapshot before restoring temporary vectors. Effects must not overwrite the
        // pattern's saved pixels: static patterns may not redraw on the next frame.
        PolyBuffer.Space rendered = pat.getPolyBuffer().getBestFreshSpace();
        layer.copyFrom(pat, rendered != null && pEffects != null && !pEffects.isEmpty() ? rendered : space);
        if (pEffects != null) {
            for (LXEffect e : pEffects) {
                final LXEffect effect = e;
                PatternErrorGuard.run(
                    effect, "effect " + effect.getLabel() + " on pattern " + pat.getLabel(),
                    () -> {
                        effect.setPolyBuffer(layer);
                        effect.loop(loopDeltaMs);
                    });
            }
        }
    }

    public PolyBuffer getPolyBuffer() {
        return polyBuffer;
    }

    @Deprecated
    int[] getColors() {
        return (int[]) polyBuffer.getArray(SRGB8);
    }

    @Override
    public void dispose() {
        /* Kill the channel thread before mutating any internal state to
         * prevent the thread from accessing dead data. */
        if (this.thread.hasStarted) {
            this.thread.interrupt();
            /* block on dispose until the channel thread has been shut down */
            try {
                this.thread.join();
            } catch (InterruptedException e) {}
        }
        for (LXPatternLook look : looks) look.dispose();
        mutableLooks.clear();
        for (LXPatternBank bank : banks) bank.dispose();
        mutableBanks.clear();
        this.mutablePatterns.clear();
        patternEffects.clear();
        patternWarps.clear();
        super.dispose();
    }

    private static final String KEY_PATTERNS = "patterns";
    private static final String KEY_PATTERN_INDEX = "patternIndex";
    private static final String KEY_BANKS = "banks";

    @Override
    public void save(LX lx, JsonObject obj) {
        super.save(lx, obj);

        // Save pattern banks
        JsonArray banksArr = new JsonArray();
        JsonArray patternsArr = new JsonArray();
        for (LXPatternBank bank : this.mutableBanks) {
            JsonObject bankObj = new JsonObject();
            bank.save(lx, bankObj);
            banksArr.add(bankObj);
            patternsArr.addAll(bankObj.getAsJsonArray(KEY_PATTERNS));
        }
        obj.add(KEY_BANKS, banksArr);
        obj.add("patternLooks", LXSerializable.Utils.toArray(lx, looks));
        obj.addProperty("activeLook", activeLook);

        // Legacy: also save flat pattern list for backward compatibility
        obj.addProperty(KEY_PATTERN_INDEX, getActivePatternIndex());
        obj.add(KEY_PATTERNS, patternsArr);
    }

    @Override
    public void load(LX lx, JsonObject obj) {
        finishLookTransition();
        loadingLooks = true;
        try {
            loadLooks(lx, obj);
        } finally {
            loadingLooks = false;
        }
        for (LXPatternBank bank : banks) bank.reconcileActivePattern();
        if (!looks.isEmpty()) onPatternDidChange(getActivePattern());
        focusedLook.setValue(activeLook);
        for (Listener listener : listeners) listener.lookChanged(this);
    }

    private void loadLooks(LX lx, JsonObject obj) {
        while (banks.size() > 1) removeBank(banks.get(banks.size() - 1));
        banks.get(0).clearContents();
        super.load(lx, obj);
        JsonArray saved = obj.getAsJsonArray(KEY_BANKS);
        if (saved != null && saved.size() > 0) {
            // Early bank projects wrote UI-added chains only to the flat list.
            // Its order could differ from bank order, so match by component ID.
            Map<Integer, JsonObject> flat = new HashMap<>();
            if (obj.has(KEY_PATTERNS)) {
                for (JsonElement element : obj.getAsJsonArray(KEY_PATTERNS)) {
                    JsonObject pattern = element.getAsJsonObject();
                    if (pattern.has(KEY_ID)) flat.put(pattern.get(KEY_ID).getAsInt(), pattern);
                }
            }
            for (int i = 0; i < saved.size(); ++i) {
                if (i > 0) addBank();
                banks.get(i).load(lx, saved.get(i).getAsJsonObject(), flat);
            }
        } else if (obj.has(KEY_PATTERNS)) {
            // Legacy projects store the pattern list and playback settings on the channel.
            banks.get(0).loadPatterns(lx, obj, Collections.emptyMap());
        }
        JsonArray rows = obj.getAsJsonArray("patternLooks");
        if (rows != null) {
            for (int i = 0; i < Math.min(rows.size(), looks.size()); i++) {
                looks.get(i).load(lx, rows.get(i).getAsJsonObject());
            }
        } else {
            for (LXPatternLook look : looks) {
                for (LXPatternBank bank : banks) {
                    if (look.index < bank.patterns.size()) {
                        look.autoCycleEligible.setValue(bank.patterns.get(look.index).autoCycleEligible.isOn());
                        break;
                    }
                }
            }
        }
        int row = obj.has("activeLook") && rows != null && saved != null ? obj.get("activeLook").getAsInt()
            : obj.has(KEY_PATTERN_INDEX) ? obj.get(KEY_PATTERN_INDEX).getAsInt() : 0;
        if (rows == null && saved != null && saved.size() > 0) {
            JsonObject first = saved.get(0).getAsJsonObject();
            if (first.has(KEY_PATTERN_INDEX)) row = first.get(KEY_PATTERN_INDEX).getAsInt();
        }
        activeLook = nextLook = row >= 0 && row < looks.size() ? row : 0;
        lookStartMillis = lx.engine.nowMillis;
        transitionProgress = autoCycleProgress = 0;
    }
}
