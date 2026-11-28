package com.symmetrylabs.slstudio.cue;

import com.google.gson.JsonObject;
import heronarts.lx.LX;
import heronarts.lx.parameter.BoundedParameter;

/**
 * Daily cue that starts or stops the automation recorder's playback
 * (lights + song together). Ported from Hike Studio, which only had "start";
 * "stop" added for an end-of-night time.
 *
 * Saved as type "automation" (same as Hike Studio / Volume cue files); a cue
 * without an "action" field is a start cue.
 */
public class AutomationCue extends Cue implements CueTypeAdapter {
    static final String CUE_TYPE = "automation";
    private static final String KEY_ACTION = "action";

    public final boolean isStop;
    private final LX lx;
    private long lastFiredMillis = 0;

    public AutomationCue(LX lx, boolean isStop) {
        super(new BoundedParameter("null"));
        this.lx = lx;
        this.isStop = isStop;
        this.durationMs.setValue(100);
    }

    /** Called every frame while the cue is active; acts once per minute at most. */
    public void fire() {
        long now = System.currentTimeMillis();
        if (now - lastFiredMillis < 60_000) {
            return;
        }
        lastFiredMillis = now;
        System.out.println("AutomationCue: " + this);
        if (isStop) {
            lx.engine.automation.stop.setValue(true);
        } else {
            // Play restarts from the top with the song; it is ignored while
            // recording is armed or when there is no recording.
            lx.engine.automation.play.setValue(true);
        }
    }

    public String getActionLabel() {
        return isStop ? "Stop show" : "Start show";
    }

    @Override
    public String getCueType() {
        return CUE_TYPE;
    }

    @Override
    public void save(JsonObject obj) {
        super.save(obj);
        obj.addProperty(KEY_ACTION, isStop ? "stop" : "start");
    }

    static boolean isStopCue(JsonObject obj) {
        return obj.has(KEY_ACTION) && "stop".equals(obj.get(KEY_ACTION).getAsString());
    }

    @Override
    public String toString() {
        return String.format("%s at %02d:%02d", getActionLabel(),
                             getStartTime().getHourOfDay(), getStartTime().getMinuteOfHour());
    }
}
