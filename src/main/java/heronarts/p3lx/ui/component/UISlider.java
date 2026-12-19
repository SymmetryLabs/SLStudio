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
 * ##library.name##
 * ##library.sentence##
 * ##library.url##
 *
 * @author      ##author##
 * @modified    ##date##
 * @version     ##library.prettyVersion## (##library.version##)
 */

package heronarts.p3lx.ui.component;

import heronarts.lx.LXUtils;
import heronarts.lx.color.LXColor;
import heronarts.lx.parameter.CompoundParameter;
import heronarts.lx.parameter.DiscreteParameter;
import heronarts.lx.parameter.LXCompoundModulation;
import heronarts.p3lx.ui.UI;
import heronarts.p3lx.ui.UIFocus;
import heronarts.p3lx.ui.UIGlass;
import heronarts.p3lx.ui.UITheme;
import processing.core.PGraphics;
import processing.event.MouseEvent;

public class UISlider extends UICompoundParameterControl implements UIFocus {

    public enum Direction {
        HORIZONTAL, VERTICAL
    };

    private final Direction direction;

    private static final int HANDLE_SIZE = 6;
    private static final int PADDING = 2;
    private static final int GROOVE = 4;

    private final float handleHeight;

    private boolean hasFillColor = false;

    private int fillColor = 0;;

    public UISlider() {
        this(0, 0, 0, 0);
    }

    public UISlider(float x, float y, float w, float h) {
        this(Direction.HORIZONTAL, x, y, w, h);
    }

    public UISlider(Direction direction, float x, float y, float w, float h) {
        super(x, y, w, h);
        this.keyEditable = true;
        enableImmediateEdit(true);
        this.direction = direction;
        this.handleHeight = h;
    }

    public UISlider resetFillColor() {
        if (this.hasFillColor) {
            this.hasFillColor = false;
            redraw();
        }
        return this;
    }

    public UISlider setFillColor(int color) {
        if (!this.hasFillColor || (this.fillColor != color)) {
            this.hasFillColor = true;
            this.fillColor = color;
            redraw();
        }
        return this;
    }

    @Override
    @SuppressWarnings("fallthrough")
    protected void onDraw(UI ui, PGraphics pg) {
        // value refers to the current, possibly-modulated value of the control's parameter.
        // base is the unmodulated, base value of that parameter.
        // If unmodulated, these will be equal
        double value = getCompoundNormalized();
        double base = getNormalized();
        boolean modulated = base != value;
        int baseHandleEdge;
        float grooveDim;
        switch (this.direction) {
        case HORIZONTAL:
            baseHandleEdge = (int) Math.round(PADDING + base * (this.width - 2*PADDING - HANDLE_SIZE));
            grooveDim = this.width - 2*PADDING;
            break;
        default:
        case VERTICAL:
            baseHandleEdge = (int) Math.round(PADDING + (1 - base) * (this.handleHeight - 2*PADDING - HANDLE_SIZE));
            grooveDim = this.handleHeight - 2*PADDING;
            break;
        }
        int baseHandleCenter = baseHandleEdge + 1 + HANDLE_SIZE/2;

        // Modulations!
        if (this.parameter instanceof CompoundParameter) {
            CompoundParameter compound = (CompoundParameter) this.parameter;
            for (int i = 0; i < compound.modulations.size() && i < 3; ++i) {
                LXCompoundModulation modulation = compound.modulations.get(i);
                int modColor = ui.theme.getControlDisabledColor();
                int modColorInv = modColor;
                if (isEnabled()) {
                    modColor = modulation.color.getColor();
                    modColorInv = LXColor.hsb(LXColor.h(modColor), 50, 75);
                }
                pg.strokeWeight(2);
                boolean drawn = false;
                switch (this.direction) {
                case HORIZONTAL:
                    float y = this.handleHeight/2 - GROOVE/2 - 2*(i+1);
                    if (y > 0) {
                        drawn = true;
                        float xw = grooveDim * modulation.range.getValuef();
                        float xf;
                        switch (modulation.getPolarity()) {
                        case BIPOLAR:
                            pg.stroke(modColorInv);
                            xf = LXUtils.constrainf(baseHandleCenter - xw, PADDING, PADDING + grooveDim - 1);
                            pg.line(baseHandleCenter, y, xf, y);
                            // Pass-thru
                        case UNIPOLAR:
                            pg.stroke(modColor);
                            xf = LXUtils.constrainf(baseHandleCenter + xw, PADDING, PADDING + grooveDim - 1);
                            pg.line(baseHandleCenter, y, xf, y);
                            break;
                        }
                    }
                    break;
                case VERTICAL:
                    float x = this.width/2 + GROOVE/2 + 2*(i+1);
                    if (x < this.width-1) {
                        drawn = true;
                        float yw =  grooveDim * modulation.range.getValuef();
                        float yf;
                        switch (modulation.getPolarity()) {
                        case BIPOLAR:
                            pg.stroke(modColorInv);
                            yf = LXUtils.constrainf(baseHandleCenter + yw, PADDING, PADDING + grooveDim - 1);
                            pg.line(x, baseHandleCenter, x, yf);
                            // Pass thru
                        case UNIPOLAR:
                            pg.stroke(modColor);
                            yf = LXUtils.constrainf(baseHandleCenter - yw, PADDING, PADDING + grooveDim - 1);
                            pg.line(x, baseHandleCenter, x, yf);
                            break;
                        }
                    }
                    break;
                }
                if (drawn) {
                    registerModulation(modulation);
                }
            }
        }

        int baseColor;
        int valueColor;
        if (isEnabled()) {
            baseColor = this.hasFillColor ? this.fillColor : UITheme.SIGNAL;
            valueColor = getModulatedValueColor(baseColor);
        } else {
            int disabled = ui.theme.getControlDisabledColor();
            baseColor = disabled;
            valueColor = disabled;
        }

        pg.strokeWeight(1);
        pg.noStroke();
        pg.fill(ui.theme.getDarkBackgroundColor());

        switch (this.direction) {
        case HORIZONTAL:
            // Dark groove
            pg.rect(PADDING, this.handleHeight / 2 - GROOVE/2, this.width - 2*PADDING, GROOVE, 2);

            int baseFillX, fillX, baseFillWidth, fillWidth;
            switch (this.polarity) {
            case BIPOLAR:
                baseFillX = (int) (this.width / 2);
                baseFillWidth = (int) ((base - 0.5) * (this.width - 2*PADDING));
                fillX = baseFillX + baseFillWidth;
                fillWidth = (int) ((value - base)* (this.width - 2*PADDING));
                break;
            default:
            case UNIPOLAR:
                baseFillX = PADDING;
                baseFillWidth = (int) ((this.width - 2*PADDING) * base);
                fillX = baseFillX + baseFillWidth;
                fillWidth = (int) ((this.width - 2*PADDING) * (value - base));
                break;
            }

            float topY = this.handleHeight / 2 - GROOVE/2;

            // Groove value fill
            if (isEnabled() && baseFillWidth != 0) {
                pg.fill(baseColor, 32);
                pg.rect(Math.min(baseFillX, baseFillX + baseFillWidth), topY-1, Math.abs(baseFillWidth), GROOVE+2, 2);
            }
            pg.fill(baseColor);
            pg.rect(baseFillX, topY, baseFillWidth, GROOVE);
            if (modulated) {
                pg.fill(valueColor);
                pg.rect(fillX, topY, fillWidth, GROOVE);
            }

            // If we're modulating accross the center, draw a small divider
            if ((base > 0.5 && value < 0.5) || (base < 0.5 && value > 0.5)) {
                float centerX = this.width / 2;
                pg.stroke(ui.theme.getDarkBackgroundColor());
                pg.strokeWeight(1);
                pg.line(centerX, topY, centerX, topY + GROOVE);
            }

            // Handle
            drawHandle(ui, pg, baseHandleEdge, PADDING, HANDLE_SIZE, this.handleHeight - 2*PADDING);
            break;
        case VERTICAL:
            pg.rect(this.width / 2 - GROOVE/2, PADDING, GROOVE, this.handleHeight - 2*PADDING, 2);
            int baseFillY;
            int fillY;
            int baseFillSize;
            int fillSize;
            switch (this.polarity) {
            case BIPOLAR:
                baseFillY = (int) (this.handleHeight / 2);
                fillY = baseFillY;
                baseFillSize = (int) ((0.5 - base) * (this.handleHeight - 2*PADDING));
                fillSize = (int) ((0.5 - value) * (this.handleHeight - 2*PADDING));
                break;
            default:
            case UNIPOLAR:
                baseFillSize = (int) (base * (this.handleHeight - 2*PADDING));
                baseFillY = (int) (this.handleHeight - PADDING - baseFillSize);
                fillSize = (int) ((value - base) * (this.handleHeight - 2*PADDING));
                fillY = baseFillY - fillSize;
                break;
            }

            if (isEnabled() && baseFillSize != 0) {
                pg.fill(baseColor, 32);
                pg.rect(this.width/2 - GROOVE/2 - 1, Math.min(baseFillY, baseFillY + baseFillSize),
                    GROOVE+2, Math.abs(baseFillSize), 2);
            }
            pg.fill(baseColor);
            pg.rect(this.width / 2 - GROOVE/2, baseFillY, GROOVE, baseFillSize);
            if (modulated) {
                pg.fill(valueColor);
                pg.rect(this.width / 2 - GROOVE/2, fillY, GROOVE, fillSize);
            }

            drawHandle(ui, pg, PADDING, baseHandleEdge, this.width - 2*PADDING, HANDLE_SIZE);
            break;
        }

        super.onDraw(ui, pg);
    }

    private void drawHandle(UI ui, PGraphics pg, float x, float y, float w, float h) {
        pg.noStroke();
        pg.fill(ui.theme.getDarkBackgroundColor(), 120);
        pg.rect(x+.5f, y+1, w, h, 3);
        UIGlass.paint(pg, UIGlass.Material.LENS, x, y, w, h, 3,
            isEnabled() ? UITheme.THUMB : ui.theme.getControlDisabledColor());
        pg.stroke(ui.theme.getControlBorderColor());
        if (this.direction == Direction.HORIZONTAL && h >= 8) {
            pg.line(x + w/2, y + h/4, x + w/2, y + 3*h/4);
        } else if (this.direction == Direction.VERTICAL && w >= 8) {
            pg.line(x + w/4, y + h/2, x + 3*w/4, y + h/2);
        }
    }

    private float doubleClickMode = 0;
    private float doubleClickP = 0;
    private double discreteDragValue;

    @Override
    public void onMousePressed(MouseEvent mouseEvent, float mx, float my) {
        super.onMousePressed(mouseEvent, mx, my);
        float mp, dim;
        boolean isVertical = false;
        switch (this.direction) {
        case VERTICAL:
            mp = my;
            dim = this.handleHeight;
            isVertical = true;
            break;
        default:
        case HORIZONTAL:
            mp = mx;
            dim = this.width;
            break;
        }
        if ((mouseEvent.getCount() > 1) && Math.abs(mp - this.doubleClickP) < 3) {
            setNormalized(this.doubleClickMode);
        }
        if (this.parameter instanceof DiscreteParameter) {
            this.discreteDragValue = this.parameter.getValue();
        }
        this.doubleClickP = mp;
        if (mp < dim * .25) {
            this.doubleClickMode = isVertical ? 1 : 0;
        } else if (mp > dim * .75) {
            this.doubleClickMode = isVertical ? 0 : 1;
        } else {
            this.doubleClickMode = 0.5f;
        }
    }

    @Override
    public void onMouseReleased(MouseEvent mouseEvent, float mx, float my) {
        super.onMouseReleased(mouseEvent, mx, my);
        this.editing = false;
    }

    private LXCompoundModulation getModulation(boolean secondary) {
        if (this.parameter != null && this.parameter instanceof CompoundParameter) {
            CompoundParameter compound = (CompoundParameter) this.parameter;
            int size = compound.modulations.size();
            if (size > 0) {
                if (secondary && (size > 1)) {
                    return compound.modulations.get(1);
                } else {
                    return compound.modulations.get(0);
                }
            }
        }
        return null;
    }

    @Override
    public void onMouseDragged(MouseEvent mouseEvent, float mx, float my, float dx, float dy) {
        if (isEnabled()) {
            float dv, dim;
            boolean valid;
            switch (this.direction) {
            case VERTICAL:
                dv = -dy;
                dim = this.handleHeight;
                valid = (my > 0 && dy > 0) || (my < dim && dy < 0);
                break;
            default:
            case HORIZONTAL:
                dv = dx;
                dim = this.width;
                valid = (mx > 0 && dx > 0) || (mx < dim && dx < 0);
                break;
            }
            if (valid) {
                float delta = dv / (dim - HANDLE_SIZE - 2*PADDING);
                LXCompoundModulation modulation = getModulation(mouseEvent.isShiftDown());
                if (modulation != null && (mouseEvent.isMetaDown() || mouseEvent.isControlDown())) {
                    modulation.range.setValue(modulation.range.getValue() + delta);
                } else {
                    if (mouseEvent.isShiftDown()) {
                        delta /= 10;
                    }
                    if (this.parameter instanceof DiscreteParameter) {
                        // Keep sub-step motion between events instead of dragging from the rounded value.
                        DiscreteParameter discrete = (DiscreteParameter) this.parameter;
                        this.discreteDragValue = LXUtils.constrain(
                            this.discreteDragValue + delta * (discrete.getRange() - 1),
                            discrete.getMinValue(), discrete.getMaxValue());
                        discrete.setValue(Math.round(this.discreteDragValue));
                    } else {
                        setNormalized(LXUtils.constrain(getNormalized() + delta, 0, 1));
                    }
                }
            }
        }
    }

}
