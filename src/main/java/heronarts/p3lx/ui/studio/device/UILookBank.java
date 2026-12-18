package heronarts.p3lx.ui.studio.device;

import heronarts.lx.LXChannel;
import heronarts.lx.LXPatternLook;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.UI2dContainer;
import heronarts.p3lx.ui.UITimerTask;
import heronarts.p3lx.ui.component.UIButton;
import heronarts.p3lx.ui.component.UIDoubleBox;
import heronarts.p3lx.ui.component.UIDropMenu;
import heronarts.p3lx.ui.component.UIItemList;
import heronarts.p3lx.ui.component.UILabel;
import processing.core.PConstants;
import processing.core.PGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Row selection, timing and transitions for all banks in a channel. */
class UILookBank extends UI2dContainer {
    final RowList rows;
    private final LXChannel channel;
    private final List<LookItem> items = new ArrayList<>();

    static class RowList extends UIItemList.ScrollList {
        Consumer<Float> scroll;

        RowList(UI ui, float x, float y, float w, float h) {
            super(ui, x, y, w, h);
        }

        @Override public RowList setScrollY(float y) {
            super.setScrollY(y);
            if (scroll != null) scroll.accept(getScrollY());
            return this;
        }
    }

    UILookBank(UI ui, LXChannel channel, float w, float h) {
        super(0, 0, w, h);
        this.channel = channel;
        setBackgroundColor(ui.theme.getDeviceBackgroundColor());
        setBorderColor(ui.theme.getDeviceBorderColor());
        new UILabel(0, 0, w, UIPatternBank.HEADER_HEIGHT)
            .setLabel("Look")
            .setTextAlignment(PConstants.CENTER, PConstants.CENTER)
            .setBackgroundColor(ui.theme.getDarkBackgroundColor())
            .addToContainer(this);
        rows = new RowList(ui, 0, UIPatternBank.HEADER_HEIGHT, w,
            h - UIPatternBank.HEADER_HEIGHT - UIPatternBank.FOOTER_HEIGHT);
        rows.setRenamable(true);
        rows.setShowCheckboxes(true);
        rows.setDescription("Double-click or Enter to play a look. Cmd/Ctrl+R to rename. Check to include in auto-cycle.");
        rows.addToContainer(this);
        for (LXPatternLook look : channel.looks) addRow(look);
        rows.setFocusIndex(channel.focusedLook.getValuei());
        channel.focusedLook.addListener(p -> rows.setFocusIndex(channel.focusedLook.getValuei()));
        channel.addListener(new LXChannel.AbstractListener() {
            @Override public void lookAdded(LXChannel ch, LXPatternLook look) {
                addRow(look);
                if (items.size() == 1) rows.setFocusIndex(0);
            }
            @Override public void lookRemoved(LXChannel ch, LXPatternLook look) {
                rows.removeItem(items.remove(look.index));
            }
            @Override public void lookChanged(LXChannel ch) { rows.redraw(); }
        });

        // Transition controls
        new UIButton(0, h - 36, 16, 16)
            .setLabel("\u21C4")
            .setParameter(channel.transitionEnabled)
            .setTextOffset(0, -1)
            .addToContainer(this);
        new UIDropMenu(18, h - 36, 80, 16, channel.transitionBlendMode)
            .setDirection(UIDropMenu.Direction.UP)
            .addToContainer(this);
        new UITransitionBox(channel, 100, h - 36, 40, 16)
            .setParameter(channel.transitionTimeSecs)
            .setShiftMultiplier(.1f)
            .addToContainer(this);

        // Auto cycle controls
        new UIButton(0, h - 16, 16, 16)
            .setLabel("\u21BA")
            .setParameter(channel.autoCycleEnabled)
            .addToContainer(this);
        new UIAutoCycleBox(channel, 18, h - 16, 122, 16)
            .setParameter(channel.autoCycleTimeSecs)
            .setShiftMultiplier(60)
            .addToContainer(this);

    }

    private void addRow(LXPatternLook look) {
        LookItem item = new LookItem(look);
        items.add(item);
        rows.addItem(item);
    }

    private class LookItem extends UIItemList.AbstractItem {
        private final LXPatternLook look;
        LookItem(LXPatternLook look) {
            this.look = look;
            look.label.addListener(p -> rows.redraw());
            look.autoCycleEligible.addListener(p -> rows.redraw());
        }
        @Override public String getLabel() { return look.getLabel(); }
        @Override public boolean isChecked() { return look.autoCycleEligible.isOn(); }
        @Override public void onCheck(boolean on) { look.autoCycleEligible.setValue(on); }
        @Override public void onFocus() { channel.focusedLook.setValue(look.index); }
        @Override public void onActivate() { channel.goLook(look.index); }
        @Override public void onRename(String name) {
            if (!name.trim().isEmpty()) look.label.setValue(name.trim());
        }
        @Override public boolean isActive() {
            return channel.getActiveLookIndex() == look.index || channel.getNextLookIndex() == look.index;
        }
        @Override public int getActiveColor(UI ui) {
            return channel.getActiveLookIndex() == look.index ? ui.theme.getPrimaryColor() : ui.theme.getSecondaryColor();
        }
    }

    abstract class UIProgressBox extends UIDoubleBox {
        protected final LXChannel channel;
        protected int progress = 0;

        abstract protected boolean hasProgress();
        abstract protected double getProgress();

        UIProgressBox(final LXChannel channel, float x, float y, float w, float h) {
            super(x, y, w, h);
            this.channel = channel;
            addLoopTask(new UITimerTask(30, UITimerTask.Mode.FPS) {
                @Override
                public void run() {
                    if (hasProgress()) {
                        int newProgress = (int) (getProgress() * (width-5));
                        if (newProgress != progress) {
                            progress = newProgress;
                            redraw();
                        }
                    } else {
                        if (progress != 0) {
                            progress = 0;
                            redraw();
                        }
                    }
                }
            });
        }

        @Override
        public void onDraw(UI ui, PGraphics pg) {
            if (progress > 0) {
                pg.noFill();
                pg.stroke(ui.theme.getPrimaryColor());
                pg.line(2, height-2, 2 + progress, height-2);
            }
            super.onDraw(ui, pg);
        }
    }

    class UITransitionBox extends UIProgressBox {
        UITransitionBox(LXChannel channel, float x, float y, float w, float h) {
            super(channel, x, y, w, h);
        }

        @Override
        protected boolean hasProgress() {
            return this.channel.transitionEnabled.isOn();
        }

        @Override
        protected double getProgress() {
            return this.channel.getTransitionProgress();
        }
    }

    class UIAutoCycleBox extends UIProgressBox {
        UIAutoCycleBox(LXChannel channel, float x, float y, float w, float h) {
            super(channel, x, y, w, h);
        }

        @Override
        protected boolean hasProgress() {
            return this.channel.autoCycleEnabled.isOn();
        }

        @Override
        protected double getProgress() {
            return this.channel.getAutoCycleProgress();
        }
    }

}
