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
 */

package heronarts.p3lx.ui.studio.device;

import heronarts.lx.LXChannel;
import heronarts.lx.LXPattern;
import heronarts.lx.LXPatternBank;
import heronarts.lx.parameter.LXParameter;
import heronarts.lx.parameter.LXParameterListener;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.UI2dContainer;
import heronarts.p3lx.ui.UIGlass;
import heronarts.p3lx.ui.component.UIButton;
import heronarts.p3lx.ui.component.UIDropMenu;
import heronarts.p3lx.ui.component.UIItemList;
import heronarts.p3lx.ui.component.UILabel;
import processing.core.PConstants;
import processing.core.PGraphics;
import processing.event.KeyEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * UI component for displaying a single pattern bank within a channel.
 * Each row belongs to the corresponding look in the channel.
 */
public class UIPatternBank extends UI2dContainer {

    private static final int BANK_WIDTH = 140;
    static final int HEADER_HEIGHT = 16;
    static final int FOOTER_HEIGHT = 36;

    private final UI ui;
    private final LXChannel channel;
    private final LXPatternBank bank;
    private final UILabel headerLabel;
    private final UIButton closeButton;
    final UIBankPatternList patternList;
    private boolean selected = false;
    private Runnable selectListener = null;

    public UIPatternBank(UI ui, LXChannel channel, LXPatternBank bank, float x, float y, float h) {
        super(x, y, BANK_WIDTH, h);
        this.ui = ui;
        this.channel = channel;
        this.bank = bank;
        setBorderColor(ui.theme.getDeviceBorderColor());

        // Bank header/title
        this.headerLabel = new UILabel(0, 0, BANK_WIDTH, HEADER_HEIGHT);
        this.headerLabel.setLabel(bank.getLabel());
        this.headerLabel.setTextAlignment(PConstants.CENTER, PConstants.CENTER);
        this.headerLabel.setGlass(UIGlass.Material.LENS).setBorderRounding(7);
        this.headerLabel.addToContainer(this);
        this.closeButton = new UIButton(BANK_WIDTH - HEADER_HEIGHT, 0, HEADER_HEIGHT, HEADER_HEIGHT) {
            @Override
            public void onMouseReleased(processing.event.MouseEvent event, float mx, float my) {
                super.onMouseReleased(event, mx, my);
                if (event.getButton() == PConstants.LEFT && mx >= 0 && mx < getWidth() && my >= 0 && my < getHeight()) {
                    channel.removeBank(bank);
                }
            }
        };
        closeButton.setLabel("x").setMomentary(true)
            .setDescription("Delete this bank and its patterns and effects").addToContainer(this);
        updateCloseButton();

        updateSelectedStyle();

        // Pattern list
        this.patternList = new UIBankPatternList(ui, 0, HEADER_HEIGHT, BANK_WIDTH, h - HEADER_HEIGHT - FOOTER_HEIGHT, bank);
        this.patternList.addToContainer(this);

        new UILabel(1, h - FOOTER_HEIGHT, BANK_WIDTH - 2, 16)
            .setLabel("Layer blend")
            .setTextAlignment(PConstants.CENTER, PConstants.CENTER)
            .setBackgroundColor(ui.theme.getDarkBackgroundColor())
            .addToContainer(this);
        new UIDropMenu(1, h - 16, BANK_WIDTH - 2, 16, bank.blendMode)
            .setDirection(UIDropMenu.Direction.UP)
            .addToContainer(this);

        bank.label.addListener(p -> headerLabel.setLabel(bank.getLabel()));
    }

    void updateCloseButton() {
        boolean visible = channel.getBanks().size() > 1;
        closeButton.setVisible(visible);
        headerLabel.setWidth(visible ? BANK_WIDTH - HEADER_HEIGHT : BANK_WIDTH);
    }

    public LXPatternBank getBank() {
        return this.bank;
    }

    public UIPatternBank setSelectListener(Runnable selectListener) {
        this.selectListener = selectListener;
        return this;
    }

    @Override
    public void onMousePressed(processing.event.MouseEvent mouseEvent, float mx, float my) {
        super.onMousePressed(mouseEvent, mx, my);
        if (my < HEADER_HEIGHT && mx < headerLabel.getWidth()) {
            focus();
        }
        if (this.selectListener != null) {
            this.selectListener.run();
        }
    }

    public void setSelected(boolean selected) {
        if (this.selected != selected) {
            this.selected = selected;
            updateSelectedStyle();
            redraw();
        }
    }

    private void updateSelectedStyle() {
        if (this.selected) {
            setBackgroundColor(this.ui.theme.getDeviceFocusedBackgroundColor());
            this.headerLabel
                .setBackgroundColor(this.ui.theme.getPrimaryColor())
                .setFontColor(UI.WHITE);
        } else {
            setBackgroundColor(this.ui.theme.getDeviceBackgroundColor());
            this.headerLabel
                .setBackgroundColor(this.ui.theme.getDarkBackgroundColor())
                .setFontColor(this.ui.theme.getLabelColor());
        }
    }

    public boolean isSelected() {
        return this.selected;
    }

    @Override
    protected void drawBorder(UI ui, PGraphics pg) {
        super.drawBorder(ui, pg);
        if (this.selected) {
            pg.pushStyle();
            pg.noFill();
            pg.strokeWeight(1);
            pg.stroke(ui.theme.getFocusColor());
            pg.rect(1, 1, this.width - 3, this.height - 3, 6);
            pg.popStyle();
        }
    }

    @Override
    public void onKeyPressed(KeyEvent keyEvent, char keyChar, int keyCode) {
        super.onKeyPressed(keyEvent, keyChar, keyCode);
        if (!keyEventConsumed()) {
            if (hasDirectFocus() && (keyCode == java.awt.event.KeyEvent.VK_BACK_SPACE
                    || keyCode == java.awt.event.KeyEvent.VK_DELETE)) {
                consumeKeyEvent();
                if (!keyEvent.isAutoRepeat()) channel.removeBank(bank);
            } else if (keyCode == java.awt.event.KeyEvent.VK_UP || keyCode == java.awt.event.KeyEvent.VK_DOWN) {
                this.patternList.onKeyPressed(keyEvent, keyChar, keyCode);
            }
        }
    }

    /**
     * Pattern list specific to a bank
     */
    class UIBankPatternList extends UILookBank.RowList {

        private final LXPatternBank bank;
        final Map<LXPattern, BankPatternItem> patternToItem = new HashMap<>();

        public UIBankPatternList(UI ui, float x, float y, float w, float h, final LXPatternBank bank) {
            super(ui, x, y, w, h);
            setRenamable(true);
            setReorderable(true);


            this.bank = bank;
            for (LXPattern pattern : bank.patterns) {
                addPattern(pattern);
            }

            LXPatternBank.Listener bankListener = new LXPatternBank.AbstractListener() {

                @Override
                public void patternAdded(LXPatternBank bank, LXPattern pattern) {
                    addPattern(pattern);
                    if (patternToItem.size() == 1) setFocusIndex(0);
                }

                @Override
                public void patternRemoved(LXPatternBank bank, LXPattern pattern) {
                    removePattern(pattern);
                }

                @Override
                public void patternMoved(LXPatternBank bank, LXPattern pattern) {
                    // TODO(mcslee): should we handle? right now only happens from within the UI
                }

                @Override
                public void patternWillChange(LXPatternBank bank, LXPattern pattern, LXPattern nextPattern) {
                    redraw();
                }

                @Override
                public void patternDidChange(LXPatternBank bank, LXPattern pattern) {
                    redraw();
                }
            };

            bank.addListener(bankListener);

            bank.focusedPattern.addListener(new LXParameterListener() {
                @Override
                public void onParameterChanged(LXParameter parameter) {
                    setFocusIndex(bank.focusedPattern.getValuei());
                }
            });

            setFocusIndex(bank.focusedPattern.getValuei());
            bankListener.patternDidChange(bank, bank.getActivePattern());
        }

        private void addPattern(LXPattern pattern) {
            BankPatternItem item = new BankPatternItem(pattern);
            this.patternToItem.put(pattern, item);
            addItem(item);
        }

        private void removePattern(LXPattern pattern) {
            BankPatternItem patternItem = this.patternToItem.remove(pattern);
            if (patternItem == null) {
                throw new IllegalStateException("Pattern removed from bank not found in map: " + pattern);
            }
            removeItem(patternItem);
        }

        class BankPatternItem implements UIItemList.Item {
            private final LXPattern pattern;

            BankPatternItem(LXPattern pattern) {
                this.pattern = pattern;
                pattern.label.addListener(new LXParameterListener() {
                    public void onParameterChanged(LXParameter p) {
                        redraw();
                    }
                });
            }

            @Override
            public boolean isActive() {
                return
                    (bank.getActivePattern() == this.pattern) ||
                    (bank.getNextPattern() == this.pattern);
            }

            @Override
            public boolean isChecked() {
                return this.pattern.autoCycleEligible.isOn();
            }

            @Override
            public int getActiveColor(UI ui) {
                return (bank.getActivePattern() == this.pattern) ? ui.theme.getPrimaryColor() : ui.theme.getSecondaryColor();
            }

            @Override
            public String getLabel() {
                String groupName = LXPattern.getGroupName(pattern.getClass());
                if (groupName != null)
                    return String.format("%s / %s", groupName, pattern.getLabel());
                return pattern.getLabel();
            }

            @Override
            public void onActivate() {
                channel.focusedBank.setValue(bank.getIndex());
                bank.goPattern(this.pattern);
            }

            @Override
            public void onRename(String label) {
                this.pattern.label.setValue(label);
            }

            @Override
            public void onReorder(int index) {
                bank.movePattern(this.pattern, index);
            }

            @Override
            public void onCheck(boolean on) {
                this.pattern.autoCycleEligible.setValue(on);
            }

            @Override
            public void onDelete() {
                bank.removePattern(this.pattern);
            }

            @Override
            public void onDeactivate() {
            }

            @Override
            public void onFocus() {
                int row = bank.patterns.indexOf(this.pattern);
                if (row >= 0) bank.focusedPattern.setValue(row);
            }
        }
    }
}
