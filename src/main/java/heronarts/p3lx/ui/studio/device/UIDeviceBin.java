/**
 * Copyright 2017- Mark C. Slee, Heron Arts LLC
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
 * ##library.name##
 * ##library.sentence##
 * ##library.url##
 *
 * @author      ##author##
 * @modified    ##date##
 * @version     ##library.prettyVersion## (##library.version##)
 */

package heronarts.p3lx.ui.studio.device;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import heronarts.lx.LXBus;
import heronarts.lx.LXChannel;
import heronarts.lx.LXEffect;
import heronarts.lx.LXPattern;
import heronarts.lx.LXPatternBank;
import heronarts.lx.LXPatternLook;
import heronarts.lx.warp.LXWarp;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.parameter.LXParameterListener;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.UI2dComponent;
import heronarts.p3lx.ui.UI2dContainer;
import heronarts.p3lx.ui.UI2dScrollContext;
import heronarts.p3lx.ui.studio.mixer.UIMixer;
import processing.core.PConstants;
import processing.core.PGraphics;

public class UIDeviceBin extends UI2dScrollContext {
    public static final int PADDING = UIMixer.PADDING;
    public static final int HEIGHT = UIDevice.HEIGHT;

    // The children of this UI container are kept in the following order:
    //   - 0 or more UIWarpDevices (kept in warpDevices)
    //   - optional UIChannelDevice and UIDeviceBin.Separator (present if channel != null)
    //   - 0 or more UIPatternDevices (kept in patternDevices)
    //   - 0 or more UIEffectDevices (kept in effectDevices)

    private final UI ui;
    private final List<UIWarpDevice> warpDevices = new ArrayList<>();
    private final UIChannelDevice channelDevice;
    private final List<UIPatternDevice> patternDevices = new ArrayList<>();
    private final List<UIEffectDevice> effectDevices = new ArrayList<>();

    /** Per-pattern UI tiles, created once and added/removed from the container as the focused pattern changes. */
    private final Map<LXPattern, List<UIEffectDevice>> patternEffectDevices = new IdentityHashMap<>();
    private final Map<LXPattern, List<UIWarpDevice>> patternWarpDevices = new IdentityHashMap<>();

    private final LXBus bus;
    private final LXChannel channel;
    private final Map<LXEffect, UIEffectDevice> bankDevices = new IdentityHashMap<>();
    private final Map<LXEffect, UIEffectDevice> lookDevices = new IdentityHashMap<>();
    private final LXBus.Listener lookListener = new LXChannel.AbstractListener() {
        @Override public void effectAdded(LXBus look, LXEffect effect) {
            UIEffectDevice device = new UIEffectDevice(ui, look, effect);
            lookDevices.put(effect, device);
            if (channel.getFocusedLook() == look) device.addToContainer(UIDeviceBin.this);
        }

        @Override public void effectRemoved(LXBus look, LXEffect effect) {
            UIEffectDevice device = lookDevices.remove(effect);
            if (device.getParent() != null) device.removeFromContainer();
        }

        @Override public void effectMoved(LXBus look, LXEffect effect) {
            showLookEffects();
        }
    };

    private void showLookEffects() {
        for (UIEffectDevice device : lookDevices.values()) {
            if (device.getParent() != null) device.removeFromContainer();
        }
        LXPatternLook look = channel.getFocusedLook();
        if (look != null) {
            for (LXEffect effect : look.effects) {
                UIEffectDevice device = lookDevices.get(effect);
                device.setTitle(look.getLabel() + ": " + effect.getLabel());
                device.addToContainer(this);
            }
        }
    }
    private final LXPatternBank.Listener bankListener = new LXPatternBank.AbstractListener() {
        @Override
        public void bankEffectAdded(LXPatternBank bank, LXEffect effect) {
            UIEffectDevice device = new UIEffectDevice(ui, channel, effect);
            bankDevices.put(effect, device);
            device.addToContainer(UIDeviceBin.this);
        }

        @Override
        public void bankEffectRemoved(LXPatternBank bank, LXEffect effect) {
            bankDevices.remove(effect).removeFromContainer();
        }

        @Override
        public void bankEffectMoved(LXPatternBank bank, LXEffect effect) {
            for (LXEffect e : bank.bankEffects) {
                UIEffectDevice device = bankDevices.get(e);
                device.removeFromContainer();
                device.addToContainer(UIDeviceBin.this);
            }
        }
    };

    public UIDeviceBin(final UI ui, LXBus bus, float y, float w) {
        super(ui, PADDING, y, w, HEIGHT);
        setLayout(UI2dContainer.Layout.HORIZONTAL);
        setChildMargin(PADDING);
        setHorizontalScrollingEnabled(true);
        setVerticalScrollingEnabled(false);
        setArrowKeyFocus(UI2dContainer.ArrowKeyFocus.HORIZONTAL);

        this.ui = ui;
        this.bus = bus;

        if (bus instanceof LXChannel) {
            this.channel = (LXChannel) bus;

            LXChannel.Listener devices = new LXChannel.AbstractListener() {
                @Override public void lookAdded(LXChannel ch, LXPatternLook look) {
                    look.addListener(lookListener);
                    for (LXEffect effect : look.effects) lookListener.effectAdded(look, effect);
                    look.label.addListener(p -> {
                        if (look == ch.getFocusedLook()) showLookEffects();
                    });
                }

                @Override public void lookRemoved(LXChannel ch, LXPatternLook look) {
                    look.removeListener(lookListener);
                    for (LXEffect effect : look.effects) lookListener.effectRemoved(look, effect);
                }

                @Override
                public void bankAdded(LXChannel channel, LXPatternBank bank) {
                    bank.addListener(bankListener);
                    for (LXEffect effect : bank.bankEffects) bankListener.bankEffectAdded(bank, effect);
                }

                @Override
                public void bankRemoved(LXChannel channel, LXPatternBank bank) {
                    bank.removeListener(bankListener);
                }

                @Override
                public void patternAdded(LXChannel channel, LXPattern pattern) {
                    addPatternDevice(pattern);
                }

                @Override
                public void patternRemoved(LXChannel channel, LXPattern pattern) {
                    removePatternDevice(pattern);
                    // Drop any pattern-scoped tiles for the removed pattern.
                    List<UIEffectDevice> es = patternEffectDevices.remove(pattern);
                    if (es != null) {
                        for (UIEffectDevice d : es) {
                            if (d.getParent() != null) d.removeFromContainer();
                        }
                    }
                    List<UIWarpDevice> ws = patternWarpDevices.remove(pattern);
                    if (ws != null) {
                        for (UIWarpDevice d : ws) {
                            if (d.getParent() != null) d.removeFromContainer();
                        }
                    }
                }

                @Override
                public void patternEffectAdded(LXChannel channel, LXPattern pattern, LXEffect effect) {
                    UIEffectDevice device = new UIEffectDevice(ui, channel, pattern, effect);
                    patternEffectDevices.computeIfAbsent(pattern, k -> new ArrayList<>()).add(device);
                    if (pattern == channel.getFocusedPattern()) {
                        device.addToContainer(UIDeviceBin.this);  // appended at end
                    }
                }

                @Override
                public void patternEffectMoved(LXChannel channel, LXPattern pattern, LXEffect effect) {
                    List<UIEffectDevice> devices = patternEffectDevices.get(pattern);
                    devices.sort((a, b) -> Integer.compare(a.effect.getIndex(), b.effect.getIndex()));
                    for (UIEffectDevice device : devices) {
                        if (device.getParent() != null) device.removeFromContainer();
                    }
                    setFocusedPattern(channel.getFocusedPattern());
                }

                @Override
                public void patternEffectRemoved(LXChannel channel, LXPattern pattern, LXEffect effect) {
                    List<UIEffectDevice> list = patternEffectDevices.get(pattern);
                    if (list == null) return;
                    for (int i = 0; i < list.size(); i++) {
                        if (list.get(i).effect == effect) {
                            UIEffectDevice d = list.remove(i);
                            if (d.getParent() != null) d.removeFromContainer();
                            break;
                        }
                    }
                }

                @Override
                public void patternWarpAdded(LXChannel channel, LXPattern pattern, LXWarp warp) {
                    UIWarpDevice device = new UIWarpDevice(ui, channel, pattern, warp);
                    patternWarpDevices.computeIfAbsent(pattern, k -> new ArrayList<>()).add(device);
                    if (pattern == channel.getFocusedPattern()) {
                        device.addToContainer(UIDeviceBin.this);  // appended at end
                    }
                }

                @Override
                public void patternWarpRemoved(LXChannel channel, LXPattern pattern, LXWarp warp) {
                    List<UIWarpDevice> list = patternWarpDevices.get(pattern);
                    if (list == null) return;
                    for (int i = 0; i < list.size(); i++) {
                        if (list.get(i).warp == warp) {
                            UIWarpDevice d = list.remove(i);
                            if (d.getParent() != null) d.removeFromContainer();
                            break;
                        }
                    }
                }
            };
            channel.addListener(devices);

            this.channelDevice = new UIChannelDevice(ui, this, this.channel);
            this.channelDevice.addToContainer(this);
            new Separator().addToContainer(this);

            for (LXPattern pattern : this.channel.patterns) {
                addPatternDevice(pattern);
                for (LXEffect e : channel.getPatternEffects(pattern)) devices.patternEffectAdded(channel, pattern, e);
                for (LXWarp warp : channel.getPatternWarps(pattern)) devices.patternWarpAdded(channel, pattern, warp);
            }
            for (LXPatternBank bank : channel.banks) devices.bankAdded(channel, bank);
            for (LXPatternLook look : channel.looks) devices.lookAdded(channel, look);
            channel.focusedLook.addListener(p -> showLookEffects());
            setFocusedPattern(this.channel.getFocusedPattern());

            this.channel.focusedPattern.addListener(new LXParameterListener() {
                @Override
                public void onParameterChanged(LXParameter parameter) {
                    setFocusedPattern(channel.getFocusedPattern());
                }
            });
        } else {
            // This is the master channel; it doesn't have channel or pattern controls, but
            // it can have warps and effects.
            this.channel = null;
            this.channelDevice = null;
        }

        for (LXEffect effect : bus.getEffects()) {
            addEffectDevice(effect);
        }

        bus.addListener(new LXChannel.AbstractListener() {
            @Override
            public void warpAdded(LXBus bus, LXWarp warp) {
                addWarpDevice(warp);
            }

            @Override
            public void warpRemoved(LXBus bus, LXWarp warp) {
                removeWarpDevice(warp);
            }

            @Override
            public void warpMoved(LXBus bus, LXWarp warp) {
                moveWarpDevice(warp, warp.getIndex());
            }

            @Override
            public void effectAdded(LXBus bus, LXEffect effect) {
                addEffectDevice(effect);
            }

            @Override
            public void effectRemoved(LXBus bus, LXEffect effect) {
                removeEffectDevice(effect);
            }

            @Override
            public void effectMoved(LXBus bus, LXEffect effect) {
                moveEffectDevice(effect, effect.getIndex());
            }
        });
    }

    private void setFocusedPattern(LXPattern pattern) {
        for (UIPatternDevice patternDevice : patternDevices) {
            patternDevice.setVisible(patternDevice.pattern == pattern);
        }
        // Detach all per-pattern tiles whose pattern is not the focused one,
        // and (re)attach the focused pattern's tiles to the end of the container.
        for (Map.Entry<LXPattern, List<UIEffectDevice>> e : patternEffectDevices.entrySet()) {
            boolean focused = (e.getKey() == pattern);
            for (UIEffectDevice d : e.getValue()) {
                if (focused) {
                    if (d.getParent() == null) d.addToContainer(this);
                } else {
                    if (d.getParent() != null) d.removeFromContainer();
                }
            }
        }
        for (Map.Entry<LXPattern, List<UIWarpDevice>> e : patternWarpDevices.entrySet()) {
            boolean focused = (e.getKey() == pattern);
            for (UIWarpDevice d : e.getValue()) {
                if (focused) {
                    if (d.getParent() == null) d.addToContainer(this);
                } else {
                    if (d.getParent() != null) d.removeFromContainer();
                }
            }
        }
    }

    private void addWarpDevice(LXWarp warp) {
        UIWarpDevice device = new UIWarpDevice(ui, bus, warp);
        device.addToContainer(this, warpDevices.size());
        warpDevices.add(device);
    }

    private int indexOfWarpDevice(LXWarp warp) {
        for (int i = 0; i < warpDevices.size(); i++) {
            if (warpDevices.get(i).warp == warp) {
                return i;
            }
        }
        return -1;
    }

    private void removeWarpDevice(LXWarp warp) {
        int index = indexOfWarpDevice(warp);
        warpDevices.remove(index).removeFromContainer();
        if (index < warpDevices.size()) {
            warpDevices.get(index).focus();
        }
    }

    private void moveWarpDevice(LXWarp warp, int newIndex) {
        int oldIndex = indexOfWarpDevice(warp);
        UIWarpDevice device = warpDevices.get(oldIndex);
        warpDevices.remove(oldIndex);
        warpDevices.add(newIndex, device);
        device.setContainerIndex(newIndex);
    }

    private void addPatternDevice(LXPattern pattern) {
        UIPatternDevice device = new UIPatternDevice(this.ui, this.channel, pattern);
        device.setVisible(false);
        device.addToContainer(this, warpDevices.size() + (channel != null ? 2 : 0) + patternDevices.size());
        this.patternDevices.add(device);
    }

    private int indexOfPatternDevice(LXPattern pattern) {
        for (int i = 0; i < patternDevices.size(); i++) {
            if (patternDevices.get(i).pattern == pattern) {
                return i;
            }
        }
        return -1;
    }

    private void removePatternDevice(LXPattern pattern) {
        patternDevices.remove(indexOfPatternDevice(pattern)).removeFromContainer();
    }

    private void addEffectDevice(LXEffect effect) {
        UIEffectDevice device = new UIEffectDevice(ui, bus, effect);
        device.addToContainer(this);  // always goes at the very end
        effectDevices.add(device);
    }

    private int indexOfEffectDevice(LXEffect effect) {
        for (int i = 0; i < effectDevices.size(); i++) {
            if (effectDevices.get(i).effect == effect) {
                return i;
            }
        }
        return -1;
    }

    private void removeEffectDevice(LXEffect effect) {
        int index = indexOfEffectDevice(effect);
        effectDevices.remove(index).removeFromContainer();
        if (index < effectDevices.size()) {
            effectDevices.get(index).focus();
        }
    }

    private void moveEffectDevice(LXEffect effect, int newIndex) {
        int oldIndex = indexOfEffectDevice(effect);
        UIEffectDevice device = effectDevices.get(oldIndex);
        effectDevices.remove(oldIndex);
        effectDevices.add(newIndex, device);
        device.setContainerIndex(warpDevices.size() + (channel != null ? 2 : 0) + patternDevices.size() + newIndex);
    }

    class Separator extends UI2dComponent {  // three grey dots
        public Separator() {
            super(0, 0, 4, getContentHeight());
        }

        @Override
        protected void onDraw(UI ui, PGraphics pg) {
            pg.ellipseMode(PConstants.CENTER);
            pg.noStroke();
            pg.fill(ui.theme.getControlDisabledColor());
            for (int i = 0; i < 3; ++i) {
                pg.ellipse(this.width/2, this.height/2 + (i - 1)*(this.width + 4), this.width, this.width);
            }
        }
    }
}
