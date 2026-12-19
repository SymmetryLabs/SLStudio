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

package heronarts.p3lx.ui;

import java.awt.Font;

import heronarts.lx.LX;
import processing.core.PApplet;
import processing.core.PFont;
import processing.core.PImage;

public class UITheme {

    public static final int SIGNAL = 0xff59e1ff, THUMB = 0xfff1fbff, RAISED = 0xff35465b;

    private PFont labelFont;
    private int labelColor = 0xfff2f5fa;

    private PFont deviceFont;

    private PFont windowTitleFont;
    private int windowTitleColor = 0xfff2f5fa;

    private int deviceBackgroundColor = 0xff223247;
    private int deviceFocusedBackgroundColor = 0xff164664;
    private int deviceBorderColor = 0xff41546a;

    private int paneBackgroundColor = 0xff091121;
    private int paneInsetColor = 0xff142238;

    private int focusColor = 0xff87eaff;
    private int primaryColor = 0xff0867c7;
    private int secondaryColor = 0xff007668;
    private int attentionColor = 0xffbf3456;
    private int surfaceColor = 0xff5fe0cb;
    private int recordingColor = 0xffcc3052;
    private int cursorColor = 0xff50627a;
    private int selectionColor = 0xff255377;

    private int darkBackgroundColor = 0xff0b1727;

    private PFont controlFont;
    private final PFont channelFont;
    private int controlBackgroundColor = 0xff142236;
    private int controlBorderColor = 0xff425870;
    private int controlTextColor = 0xfff2f5fa;
    private int controlDisabledColor = 0xffa8b9cd;

    private int midiMappingColor = 0x33ff0000;
    private int modulationSourceMappingColor = 0x3300ff00;
    private int modulationTargetMappingColor = 0x3300cccc;

    public final PImage iconNote;
    public final PImage iconTempo;
    public final PImage iconControl;
    public final PImage iconTrigger;
    public final PImage iconTriggerSource;
    public final PImage iconLoop;
    public final PImage iconMap;
    public final PImage iconArm;
    public final PImage iconLfo;
    public final PImage iconLoad;

    UITheme(PApplet applet) {
        String regular = "Helvetica Neue";
        String bold = "HelveticaNeue-Bold";
        boolean hasHelvetica = regular.equalsIgnoreCase(new Font(regular, Font.PLAIN, 10).getFamily());
        boolean hasHelveticaBold = regular.equalsIgnoreCase(new Font(bold, Font.PLAIN, 9).getFamily());
        this.controlFont = applet.createFont(hasHelvetica ? regular : Font.SANS_SERIF, 10, true);
        LX.initTimer.log("P3LX: UI: Theme: controlFont");
        this.labelFont = this.deviceFont = this.windowTitleFont = hasHelveticaBold
            ? applet.createFont(bold, 9, true) : createBoldFallback(applet, 9);
        this.channelFont = hasHelveticaBold
            ? applet.createFont(bold, 11, true) : createBoldFallback(applet, 11);
        LX.initTimer.log("P3LX: UI: Theme: windowTitleFont");

        this.iconNote = applet.loadImage("icons/icon-note.png");
        this.iconTempo = applet.loadImage("icons/icon-tempo.png");
        this.iconControl = applet.loadImage("icons/icon-control.png");
        this.iconTrigger = applet.loadImage("icons/icon-trigger.png");
        this.iconTriggerSource = applet.loadImage("icons/icon-trigger-source.png");
        this.iconLoop = applet.loadImage("icons/icon-loop.png");
        this.iconMap = applet.loadImage("icons/icon-map.png");
        this.iconArm = applet.loadImage("icons/icon-arm.png");
        this.iconLfo = applet.loadImage("icons/icon-lfo.png");
        this.iconLoad = applet.loadImage("icons/icon-load.png");
        LX.initTimer.log("P3LX: UI: Theme: Icons");
    }

    private static PFont createBoldFallback(PApplet applet, int size) {
        int density = applet.pixelDensity;
        return new PFont(new Font(Font.SANS_SERIF, Font.BOLD, size * density), true, null, false, density);
    }

    /**
     * Gets the default item font
     *
     * @return The default item font
     */
    public PFont getControlFont() {
        return this.controlFont;
    }

    public PFont getChannelFont() {
        return this.channelFont;
    }

    /**
     * Sets the default item font
     *
     * @param font Font to use
     * @return this
     */
    public UITheme setControlFont(PFont font) {
        this.controlFont = font;
        return this;
    }

    /**
     * Gets the default title font
     *
     * @return default title font
     */
    public PFont getWindowTitleFont() {
        return this.windowTitleFont;
    }

    /**
     * Sets the default title font
     *
     * @param font Default title font
     * @return this
     */
    public UITheme setWindowTitleFont(PFont font) {
        this.windowTitleFont = font;
        return this;
    }

    /**
     * Gets the default text color
     *
     * @return default text color
     */
    public int getWindowTitleColor() {
        return this.windowTitleColor;
    }

    /**
     * Sets the default text color
     *
     * @param color Color
     * @return this UI
     */
    public UITheme setWindowTitleColor(int color) {
        this.windowTitleColor = color;
        return this;
    }

    /**
     * Gets background color
     *
     * @return background color
     */
    public int getDeviceBackgroundColor() {
        return this.deviceBackgroundColor;
    }

    /**
     * Sets default background color
     *
     * @param color color
     * @return this UI
     */
    public UITheme setDeviceBackgroundColor(int color) {
        this.deviceBackgroundColor = color;
        return this;
    }

    /**
     * Gets background color
     *
     * @return background color
     */
    public int getDeviceFocusedBackgroundColor() {
        return this.deviceFocusedBackgroundColor;
    }

    /**
     * Sets default background color
     *
     * @param color color
     * @return this UI
     */
    public UITheme setDeviceFocusedBackgroundColor(int color) {
        this.deviceFocusedBackgroundColor = color;
        return this;
    }

    /**
     * Gets border color
     *
     * @return bordercolor
     */
    public int getDeviceBorderColor() {
        return this.deviceBorderColor;
    }

    /**
     * Sets default border color
     *
     * @param color color
     * @return this UI
     */
    public UITheme setDeviceBorderColor(int color) {
        this.deviceBorderColor = color;
        return this;
    }

    /**
     * Gets border color
     *
     * @return bordercolor
     */
    public int getPaneBackgroundColor() {
        return this.paneBackgroundColor;
    }

    /**
     * Sets default border color
     *
     * @param color color
     * @return this UI
     */
    public UITheme setPaneBackgroundColor(int color) {
        this.paneBackgroundColor = color;
        return this;
    }

    /**
     * Gets border color
     *
     * @return bordercolor
     */
    public int getPaneInsetColor() {
        return this.paneInsetColor;
    }

    /**
     * Sets default border color
     *
     * @param color color
     * @return this UI
     */
    public UITheme setPaneInsetColor(int color) {
        this.paneInsetColor = color;
        return this;
    }

    /**
     * Gets highlight color
     *
     * @return Highlight color
     */
    public int getPrimaryColor() {
        return this.primaryColor;
    }

    /**
     * Sets highlight color
     *
     * @param color Color
     * @return this
     */
    public UITheme setPrimaryColor(int color) {
        this.primaryColor = color;
        return this;
    }

    /**
     * Gets highlight color
     *
     * @return Highlight color
     */
    public int getAttentionColor() {
        return this.attentionColor;
    }

    /**
     * Sets highlight color
     *
     * @param color Color
     * @return this
     */
    public UITheme setAttentionColor(int color) {
        this.attentionColor = color;
        return this;
    }

    /**
     * Gets highlight color
     *
     * @return Highlight color
     */
    public int getSurfaceColor() {
        return this.surfaceColor;
    }

    /**
     * Sets highlight color
     *
     * @param color Color
     * @return this
     */
    public UITheme setSurfaceColor(int color) {
        this.surfaceColor = color;
        return this;
    }


    /**
     * Gets highlight color
     *
     * @return Highlight color
     */
    public int getRecordingColor() {
        return this.recordingColor;
    }

    /**
     * Sets highlight color
     *
     * @param color Color
     * @return this
     */
    public UITheme setRecordingColor(int color) {
        this.recordingColor = color;
        return this;
    }

    /**
     * Gets highlight color
     *
     * @return Highlight color
     */
    public int getCursorColor() {
        return this.cursorColor;
    }

    /**
     * Sets highlight color
     *
     * @param color Color
     * @return this
     */
    public UITheme setCursorColor(int color) {
        this.cursorColor = color;
        return this;
    }

    /**
     * Gets highlight color
     *
     * @return Highlight color
     */
    public int getSelectionColor() {
        return this.selectionColor;
    }

    /**
     * Sets highlight color
     *
     * @param color Color
     * @return this
     */
    public UITheme setSelectionColor(int color) {
        this.selectionColor = color;
        return this;
    }

    /**
     * Gets dark background color
     *
     * @return Dark background color
     */
    public int getDarkBackgroundColor() {
        return this.darkBackgroundColor;
    }

    /**
     * Sets dark background color
     *
     * @param color Color
     * @return this
     */
    public UITheme setDarkBackgroundColor(int color) {
        this.darkBackgroundColor = color;
        return this;
    }

    /**
     * Gets focus color
     *
     * @return focus color
     */
    public int getFocusColor() {
        return this.focusColor;
    }

    /**
     * Sets highlight color
     *
     * @param color Color
     * @return this
     */
    public UITheme setFocusColor(int color) {
        this.focusColor = color;
        return this;
    }

    /**
     * Get active color
     *
     * @return Selection color
     */
    public int getSecondaryColor() {
        return this.secondaryColor;
    }

    /**
     * Set active color
     *
     * @param color Color
     * @return this
     */
    public UITheme setSecondaryColor(int color) {
        this.secondaryColor = color;
        return this;
    }

    /**
     * Get disabled color
     *
     * @return Disabled color
     */
    public int getControlDisabledColor() {
        return this.controlDisabledColor;
    }

    /**
     * Set disabled color
     *
     * @param color Color
     * @return this
     */
    public UITheme setControlDisabldColor(int color) {
        this.controlDisabledColor = color;
        return this;
    }

    /**
     * Get control background color
     *
     * @return color
     */
    public int getControlBackgroundColor() {
        return controlBackgroundColor;
    }

    /**
     * Set control background color
     *
     * @param controlBackgroundColor Color to set
     * @return this
     */
    public UITheme setControlBackgroundColor(int controlBackgroundColor ) {
        this.controlBackgroundColor = controlBackgroundColor;
        return this;
    }

    /**
     * Get control border color
     *
     * @return color
     */
    public int getControlBorderColor() {
        return controlBorderColor;
    }

    /**
     * Set control border color
     *
     * @param controlBorderColor color
     * @return this
     */
    public UITheme setControlBorderColor(int controlBorderColor) {
        this.controlBorderColor = controlBorderColor;
        return this;
    }

    /**
     * Control text color
     *
     * @return the controlTextColor
     */
    public int getControlTextColor() {
        return controlTextColor;
    }

    /**
     * Set control text color
     *
     * @param controlTextColor color
     * @return this
     */
    public UITheme setControlTextColor(int controlTextColor) {
        this.controlTextColor = controlTextColor;
        return this;
    }

    /**
     * Label font
     *
     * @return font
     */
    public PFont getLabelFont() {
        return labelFont;
    }

    /**
     * Set label font
     *
     * @param labelFont font
     * @return this
     */
    public UITheme setLabelFont(PFont labelFont) {
        this.labelFont = labelFont;
        return this;
    }

    public PFont getDeviceFont() {
        return this.deviceFont;
    }

    /**
     * Default text color
     *
     * @return color
     */
    public int getLabelColor() {
        return labelColor;
    }

    /**
     * Set default text color
     *
     * @param labelColor color
     * @return this
     */
    public UITheme setLabelColor(int labelColor) {
        this.labelColor = labelColor;
        return this;
    }

    public int getMidiMappingColor() {
        return this.midiMappingColor;
    }

    public UITheme setMidiMappingColor(int midiMappingColor) {
        this.midiMappingColor = midiMappingColor;
        return this;
    }

    public int getModulationSourceMappingColor() {
        return this.modulationSourceMappingColor;
    }

    public UITheme setModulationSourceMappingColor(int modulationSourceMappingColor) {
        this.modulationSourceMappingColor = modulationSourceMappingColor;
        return this;
    }

    public int getModulationTargetMappingColor() {
        return this.modulationTargetMappingColor;
    }

    public UITheme setModulationTargetMappingColor(int modulationTargetMappingColor) {
        this.modulationTargetMappingColor = modulationTargetMappingColor;
        return this;
    }

}
