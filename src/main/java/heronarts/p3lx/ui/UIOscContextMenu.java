package heronarts.p3lx.ui;

import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.StringSelection;

import processing.core.PConstants;
import processing.core.PGraphics;
import processing.event.MouseEvent;

class UIOscContextMenu extends UI2dContext {

    private static final int WIDTH = 184;
    private static final int HEIGHT = 26;
    private static final int TEXT_MARGIN = 9;

    private final UI ui;
    private String oscAddress = null;
    private boolean hover = false;
    private boolean ignoreNextRightClick = false;

    UIOscContextMenu(UI ui) {
        super(ui, 0, 0, WIDTH, HEIGHT);
        this.ui = ui;
        setVisible(false);
        setBackgroundColor(0xff202020);
        setBorderColor(ui.theme.getControlBorderColor());
        setBorderWeight(1);
    }

    void open(String oscAddress, float x, float y) {
        this.oscAddress = oscAddress;
        if (this.parent == null) {
            addToObject(this.ui.root);
        } else {
            bringToFront();
        }
        float menuX = x;
        float menuY = y;
        if (menuX + this.width > this.ui.applet.width - 2) {
            menuX = x - this.width + 1;
        }
        if (menuY + this.height > this.ui.applet.height - 2) {
            menuY = y - this.height + 1;
        }
        menuX = Math.max(0, Math.min(menuX, this.ui.applet.width - this.width - 2));
        menuY = Math.max(0, Math.min(menuY, this.ui.applet.height - this.height - 2));
        setPosition(menuX, menuY);
        this.hover = false;
        this.ignoreNextRightClick = true;
        setVisible(true);
        redraw();
    }

    void close() {
        if (isVisible()) {
            this.oscAddress = null;
            this.hover = false;
            setVisible(false);
        }
    }

    @Override
    public String getDescription() {
        return this.oscAddress;
    }

    @Override
    protected void onDraw(UI ui, PGraphics pg) {
        if (this.hover) {
            pg.noStroke();
            pg.fill(ui.theme.getPrimaryColor());
            pg.rect(2, 2, this.width - 4, this.height - 4, 3);
        }
        pg.fill(this.hover ? UI.WHITE : ui.theme.getControlTextColor());
        pg.textFont(ui.theme.getControlFont());
        pg.textAlign(PConstants.LEFT, PConstants.CENTER);
        pg.text("Copy OSC route", TEXT_MARGIN, this.height / 2);
    }

    @Override
    public void onMouseMoved(MouseEvent mouseEvent, float mx, float my) {
        setHover(true);
    }

    @Override
    public void onMouseOver(MouseEvent mouseEvent) {
        setHover(true);
    }

    @Override
    public void onMouseOut(MouseEvent mouseEvent) {
        setHover(false);
    }

    private void setHover(boolean hover) {
        if (this.hover != hover) {
            this.hover = hover;
            redraw();
        }
    }

    @Override
    public void onMouseClicked(MouseEvent mouseEvent, float mx, float my) {
        int button = mouseEvent.getButton();
        if (button == PConstants.RIGHT) {
            if (this.ignoreNextRightClick) {
                this.ignoreNextRightClick = false;
            } else {
                close();
            }
            return;
        }
        if ((button == PConstants.LEFT) && (this.oscAddress != null)) {
            Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            StringSelection selection = new StringSelection(this.oscAddress);
            clipboard.setContents(selection, selection);
            close();
        }
    }
}
