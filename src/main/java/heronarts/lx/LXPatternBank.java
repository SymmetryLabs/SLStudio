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

import heronarts.lx.blend.LXBlend;
import com.symmetrylabs.slstudio.logging.PatternErrorGuard;
import heronarts.lx.osc.LXOscComponent;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.parameter.ObjectParameter;
import heronarts.lx.transform.LXVector;
import heronarts.lx.warp.LXWarp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

/**
 * A pattern bank is a collection of patterns within a channel that can run concurrently.
 * The channel selects the row; this bank controls its layer blend and effects.
 */
public class LXPatternBank extends LXModulatorComponent implements LXOscComponent, LXComponent.Renamable, LXUtils.IndexedElement {

    public interface Listener {
        void patternAdded(LXPatternBank bank, LXPattern pattern);
        void patternRemoved(LXPatternBank bank, LXPattern pattern);
        void patternMoved(LXPatternBank bank, LXPattern pattern);
        void patternWillChange(LXPatternBank bank, LXPattern pattern, LXPattern nextPattern);
        void patternDidChange(LXPatternBank bank, LXPattern pattern);
        void bankEffectAdded(LXPatternBank bank, LXEffect effect);
        void bankEffectRemoved(LXPatternBank bank, LXEffect effect);
        void bankEffectMoved(LXPatternBank bank, LXEffect effect);
    }

    public abstract static class AbstractListener implements Listener {
        @Override
        public void patternAdded(LXPatternBank bank, LXPattern pattern) {}
        @Override
        public void patternRemoved(LXPatternBank bank, LXPattern pattern) {}
        @Override
        public void patternMoved(LXPatternBank bank, LXPattern pattern) {}
        @Override
        public void patternWillChange(LXPatternBank bank, LXPattern pattern, LXPattern nextPattern) {}
        @Override
        public void patternDidChange(LXPatternBank bank, LXPattern pattern) {}
        @Override
        public void bankEffectAdded(LXPatternBank bank, LXEffect effect) {}
        @Override
        public void bankEffectRemoved(LXPatternBank bank, LXEffect effect) {}
        @Override
        public void bankEffectMoved(LXPatternBank bank, LXEffect effect) {}
    }

    private final List<Listener> listeners = new ArrayList<>();
    private final List<Listener> listenerSnapshot = new ArrayList<>();

    private final LXChannel channel;
    private int index;

    private final List<LXPattern> mutablePatterns = new ArrayList<>();
    public final List<LXPattern> patterns = Collections.unmodifiableList(mutablePatterns);

    private final List<LXEffect> mutableBankEffects = new ArrayList<>();
    public final List<LXEffect> bankEffects = Collections.unmodifiableList(mutableBankEffects);


    public final DiscreteParameter focusedPattern;

    public final ObjectParameter<LXBlend> blendMode;
    private final PolyBuffer polyBuffer;
    private PolyBuffer outgoingLayer;
    private int renderedRow = -1;
    private boolean held;
    private LXPattern playing;

    LXPatternBank(LX lx, LXChannel channel, int index) {
        super(lx, "Bank-" + (index + 1));
        this.channel = channel;
        this.index = index;
        this.polyBuffer = new PolyBuffer(lx);

        this.focusedPattern = new DiscreteParameter("Focused Pattern", 0, 1)
                .setDescription("Which pattern has focus in the UI");

        this.blendMode = new ObjectParameter<>("Blend", lx.engine.channelBlends)
            .setDescription("Blend this bank into the look. The first populated Add layer is the base, otherwise the last populated layer.");
        addParameter("blendMode", blendMode);
        this.focusedPattern.addListener(p -> this.channel.onBankPatternFocused(this));
    }

    @Override
    public String getOscAddress() {
        return channel.getOscAddress() + "/bank/" + (index + 1);
    }

    public LXChannel getChannel() {
        return this.channel;
    }

    public int getIndex() {
        return this.index;
    }

    public void setIndex(int index) {
        this.index = index;
        this.label.setValue("Bank-" + (index + 1));
    }

    public void addListener(Listener listener) {
        this.listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        this.listeners.remove(listener);
    }

    public LXPatternBank addPattern(LXPattern pattern) {
        channel.finishLookTransition();
        if (pattern.getBus() != this.channel) {
            pattern.setChannel(this.channel);
        }
        pattern.setModel(this.channel.getModel());
        this.mutablePatterns.add(pattern);
        this.channel.onPatternAdded(pattern);
        // Existing controllers address cycle eligibility by pattern, not by row.
        pattern.autoCycleEligible.addListener(p -> {
            int row = patterns.indexOf(pattern);
            if (row >= 0) channel.looks.get(row).autoCycleEligible.setValue(pattern.autoCycleEligible.isOn());
        });
        this.focusedPattern.setRange(Math.max(1, this.mutablePatterns.size()));

        this.listenerSnapshot.clear();
        this.listenerSnapshot.addAll(this.listeners);
        for (Listener listener : this.listenerSnapshot) {
            listener.patternAdded(this, pattern);
        }

        if (this.mutablePatterns.size() == 1) {
            this.focusedPattern.bang();
        }

        return this;
    }

    public LXPatternBank removePattern(LXPattern pattern) {
        int index = this.mutablePatterns.indexOf(pattern);
        if (index >= 0) {
            int focusedPatternIndex = this.focusedPattern.getValuei();
            channel.finishLookTransition();
            this.mutablePatterns.remove(index);
            if (playing == pattern) playing = null; // dispose() calls onInactive()
            channel.reindexPatterns();

            if (focusedPatternIndex > index) {
                --focusedPatternIndex;
            } else if (focusedPatternIndex >= this.mutablePatterns.size()) {
                focusedPatternIndex = this.mutablePatterns.size() - 1;
            }

            if (focusedPatternIndex >= 0) {
                if (this.focusedPattern.getValuei() != focusedPatternIndex) {
                    this.focusedPattern.setValue(focusedPatternIndex);
                } else {
                    this.focusedPattern.bang();
                }
            }

            this.focusedPattern.setRange(Math.max(1, this.mutablePatterns.size()));

            this.listenerSnapshot.clear();
            this.listenerSnapshot.addAll(this.listeners);
            for (Listener listener : this.listenerSnapshot) {
                listener.patternRemoved(this, pattern);
            }

            channel.onPatternRemoved(pattern);
            pattern.dispose();
        }
        return this;
    }

    public LXPatternBank movePattern(LXPattern pattern, int index) {
        LXPattern focusedPattern = getFocusedPattern();
        channel.finishLookTransition();
        this.mutablePatterns.remove(pattern);
        this.mutablePatterns.add(index, pattern);
        channel.reindexPatterns();
        this.focusedPattern.setValue(mutablePatterns.indexOf(focusedPattern));
        for (Listener listener : this.listeners) listener.patternMoved(this, pattern);
        channel.onPatternMoved(pattern);
        return this;
    }

    public List<LXEffect> getPatternEffects(LXPattern pattern) {
        return channel.getPatternEffects(pattern);
    }

    public LXPatternBank addPatternEffect(LXPattern pattern, LXEffect device) {
        channel.addPatternEffect(pattern, device);
        return this;
    }

    public LXPatternBank removePatternEffect(LXPattern pattern, LXEffect device) {
        channel.removePatternEffect(pattern, device);
        return this;
    }

    public List<LXWarp> getPatternWarps(LXPattern pattern) {
        return channel.getPatternWarps(pattern);
    }

    public LXPatternBank addPatternWarp(LXPattern pattern, LXWarp device) {
        channel.addPatternWarp(pattern, device);
        return this;
    }

    public LXPatternBank removePatternWarp(LXPattern pattern, LXWarp device) {
        channel.removePatternWarp(pattern, device);
        return this;
    }

    public LXPatternBank addBankEffect(LXEffect effect) {
        this.mutableBankEffects.add(effect);
        effect.setBus(this.channel);
        effect.setBank(this);
        LXUtils.updateIndexes(this.mutableBankEffects);
        for (Listener listener : this.listeners) {
            listener.bankEffectAdded(this, effect);
        }
        return this;
    }

    public LXPatternBank removeBankEffect(LXEffect effect) {
        int index = this.mutableBankEffects.indexOf(effect);
        if (index >= 0) {
            this.mutableBankEffects.remove(index);
            LXUtils.updateIndexes(this.mutableBankEffects);
            for (Listener listener : this.listeners) {
                listener.bankEffectRemoved(this, effect);
            }
            effect.dispose();
        }
        return this;
    }

    public LXPatternBank moveBankEffect(LXEffect effect, int index) {
        this.mutableBankEffects.remove(effect);
        this.mutableBankEffects.add(index, effect);
        LXUtils.updateIndexes(this.mutableBankEffects);
        for (Listener listener : this.listeners) {
            listener.bankEffectMoved(this, effect);
        }
        return this;
    }

    void clearContents() {
        while (!bankEffects.isEmpty()) removeBankEffect(bankEffects.get(bankEffects.size() - 1));
        while (!patterns.isEmpty()) removePattern(patterns.get(patterns.size() - 1));
    }

    public LXPattern getFocusedPattern() {
        if (mutablePatterns.isEmpty()) {
            return null;
        }
        return this.mutablePatterns.get(Math.min(focusedPattern.getValuei(), mutablePatterns.size() - 1));
    }

    private LXPattern at(int row) {
        return row >= 0 && row < patterns.size() ? patterns.get(row) : null;
    }

    public LXPattern getActivePattern() { return at(channel.getActiveLookIndex()); }
    public LXPattern getNextPattern() { return at(channel.getNextLookIndex()); }
    public void goPrev() { channel.goPrev(); }
    public void goNext() { channel.goNext(); }
    public void goPattern(LXPattern pattern) { goIndex(patterns.indexOf(pattern)); }
    public void goIndex(int i) {
        if (i >= 0 && i < patterns.size()) channel.goLook(i);
    }

    void reconcileActivePattern() {
        LXPattern current = getActivePattern();
        if (current == playing) return;
        renderedRow = -1;
        if (playing != null) playing.onInactive();
        if (current != null) current.onActive();
        endLookChange(false);
    }

    void startLookChange(boolean transitioning) {
        LXPattern active = getActivePattern(), next = getNextPattern();
        held = false;
        if (next != null) {
            next.onActive();
            if (transitioning) next.onTransitionStart();
            for (Listener listener : listeners) listener.patternWillChange(this, active, next);
        }
    }

    void endLookChange(boolean transitioning) {
        playing = getActivePattern();
        LXPattern active = playing;
        if (active == null) return;
        if (transitioning) active.onTransitionEnd();
        for (Listener listener : listeners) listener.patternDidChange(this, active);
    }

    void invalidateRenderedLayer() {
        renderedRow = -1;
        held = false;
    }

    PolyBuffer render(int row, double deltaMs, PolyBuffer.Space space, boolean outgoing) {
        // A stateful bank effect is shared by both rows. Hold its outgoing result
        // while the incoming layer takes over, rather than advancing it twice.
        boolean hold = false;
        if (outgoing && getNextPattern() != null) {
            for (LXEffect effect : bankEffects) {
                if (effect.isEnabled() || effect.enabledDamped.getValue() > 0) {
                    hold = true;
                    break;
                }
            }
        }
        if (hold && held) return outgoingLayer;
        if (!hold || renderedRow != row) {
            LXVector[] vectors = channel.vectorArray;
            LXWarp source = channel.vectorSource;
            LXPattern pattern = patterns.get(row);
            double frameMs = hold ? 0 : LXChannel.scaledTime(deltaMs, bankEffects);
            try {
                channel.runPatternScoped(pattern, frameMs, space, polyBuffer);
            } finally {
                if (channel.vectorArray != vectors || channel.vectorSource != source) {
                    channel.setVectorArray(vectors, source);
                }
            }
            for (LXEffect effect : bankEffects) {
                PatternErrorGuard.run(effect, "bank effect " + effect.getLabel(), () -> {
                    effect.setPolyBuffer(polyBuffer);
                    effect.loop(frameMs);
                });
            }
            renderedRow = row;
        }
        if (!hold) return polyBuffer;
        if (outgoingLayer == null) outgoingLayer = new PolyBuffer(channel.lx);
        outgoingLayer.copyFrom(polyBuffer, space);
        held = true;
        return outgoingLayer;
    }

    @Override
    public void dispose() {
        for (LXPattern pattern : this.mutablePatterns) {
            channel.disposePatternScopedComponents(pattern);
            pattern.dispose();
        }
        this.mutablePatterns.clear();
        for (LXEffect effect : this.mutableBankEffects) {
            effect.dispose();
        }
        this.mutableBankEffects.clear();
        super.dispose();
    }

    private static final String KEY_PATTERNS = "patterns";
    private static final String KEY_PATTERN_INDEX = "patternIndex";
    private static final String KEY_PATTERN_EFFECTS = "patternEffects";
    private static final String KEY_PATTERN_WARPS = "patternWarps";
    private static final String KEY_BANK_EFFECTS = "bankEffects";

    public void save(LX lx, JsonObject obj) {
        super.save(lx, obj);
        obj.addProperty(KEY_PATTERN_INDEX, channel.getActiveLookIndex());

        JsonArray patternsArr = new JsonArray();
        for (LXPattern p : this.mutablePatterns) {
            JsonObject pObj = new JsonObject();
            p.save(lx, pObj);
            List<LXEffect> es = getPatternEffects(p);
            if (es != null && !es.isEmpty()) {
                pObj.add(KEY_PATTERN_EFFECTS, LXSerializable.Utils.toArray(lx, es));
            }
            List<LXWarp> ws = getPatternWarps(p);
            if (ws != null && !ws.isEmpty()) {
                pObj.add(KEY_PATTERN_WARPS, LXSerializable.Utils.toArray(lx, ws));
            }
            patternsArr.add(pObj);
        }
        obj.add(KEY_PATTERNS, patternsArr);

        if (!this.mutableBankEffects.isEmpty()) {
            obj.add(KEY_BANK_EFFECTS, LXSerializable.Utils.toArray(lx, this.mutableBankEffects));
        }
    }

    public void load(LX lx, JsonObject obj) {
        load(lx, obj, Collections.emptyMap());
    }

    void load(LX lx, JsonObject obj, Map<Integer, JsonObject> flat) {
        clearContents();
        loadPatterns(lx, obj, flat);
        super.load(lx, obj);
    }

    private static JsonArray chain(JsonObject pattern, JsonObject legacy, String key) {
        JsonArray devices = pattern.getAsJsonArray(key);
        if (legacy == null || !legacy.has(key)) return devices;
        if (devices == null) return legacy.getAsJsonArray(key);
        JsonArray extra = legacy.getAsJsonArray(key);
        if (devices.equals(extra)) return devices;
        Set<Integer> ids = new HashSet<>();
        JsonArray merged = new JsonArray();
        merged.addAll(devices);
        for (JsonElement device : devices) {
            JsonElement id = device.getAsJsonObject().get(KEY_ID);
            if (id != null) ids.add(id.getAsInt());
        }
        for (JsonElement device : extra) {
            JsonElement id = device.getAsJsonObject().get(KEY_ID);
            if (id != null && ids.add(id.getAsInt())) merged.add(device);
        }
        return merged;
    }

    void loadPatterns(LX lx, JsonObject obj, Map<Integer, JsonObject> flat) {
        JsonArray patternsArray = obj.getAsJsonArray(KEY_PATTERNS);
        for (JsonElement patternElement : patternsArray) {
            JsonObject patternObj = (JsonObject) patternElement;
            LXPattern pattern = lx.instantiatePattern(patternObj.get("class").getAsString());
            if (pattern != null) {
                pattern.load(lx, patternObj);
                addPattern(pattern);

                JsonObject legacy = patternObj.has(KEY_ID) ? flat.get(patternObj.get(KEY_ID).getAsInt()) : null;
                JsonArray effects = chain(patternObj, legacy, KEY_PATTERN_EFFECTS);
                if (effects != null) {
                    for (JsonElement el : effects) {
                        JsonObject eObj = (JsonObject) el;
                        LXEffect e = lx.instantiateEffect(eObj.get("class").getAsString());
                        if (e != null) {
                            e.load(lx, eObj);
                            addPatternEffect(pattern, e);
                        }
                    }
                }
                JsonArray warps = chain(patternObj, legacy, KEY_PATTERN_WARPS);
                if (warps != null) {
                    for (JsonElement el : warps) {
                        JsonObject wObj = (JsonObject) el;
                        LXWarp w = lx.instantiateWarp(wObj.get("class").getAsString());
                        if (w != null) {
                            w.load(lx, wObj);
                            addPatternWarp(pattern, w);
                        }
                    }
                }
            }
        }

        if (obj.has(KEY_BANK_EFFECTS)) {
            for (JsonElement el : obj.getAsJsonArray(KEY_BANK_EFFECTS)) {
                JsonObject eObj = (JsonObject) el;
                LXEffect e = lx.instantiateEffect(eObj.get("class").getAsString());
                if (e != null) {
                    e.load(lx, eObj);
                    addBankEffect(e);
                }
            }
        }

    }
}
