package heronarts.lx;

/**
 * Keeps a recorded show's cues in step with the song that is really being heard.
 *
 * The cues used to run on the computer's clock alone, so if the sound stalled for
 * a few seconds the lights carried on and stayed early until the next loop.
 * Each frame this compares the cue time with the song's position:
 *  - tiny differences are ignored
 *  - small ones are eased out, too slowly to see
 *  - if the cues are well behind they catch up; if they are well ahead they wait
 *  - if the song's position is unknown or not moving, the cues run on the clock,
 *    so a sound failure never holds up the lights
 */
public final class CueClock {

    static final double IGNORE_MS = 20;
    static final double JUMP_MS = 500;
    static final double EASE_MS = 500;
    /* Song not moving for this long: treat the sound as failed. */
    static final double STUCK_MS = 3000;
    /* Cues further ahead than this don't wait; the next loop lines them up. */
    static final double GIVE_UP_MS = 30000;
    static final double LOG_MS = 250;

    private double lastSongMs = -1;
    private double stuckMs = 0;
    private boolean stuck = false;
    private boolean slipped = false;
    private boolean gaveUp = false;

    /** Call when the show and song (re)start together. */
    public void reset() {
        lastSongMs = -1;
        stuckMs = 0;
        stuck = slipped = gaveUp = false;
    }

    /**
     * @param cueMs cue time at the last frame
     * @param deltaMs real time since then
     * @param songMs position of the song being heard, or negative if unknown
     * @return the new cue time, never earlier than cueMs
     */
    public double advance(double cueMs, double deltaMs, double songMs) {
        double next = cueMs + deltaMs;
        if (songMs < 0) {
            lastSongMs = -1;
            stuckMs = 0;
            return next;
        }
        if (songMs != lastSongMs) {
            lastSongMs = songMs;
            stuckMs = 0;
            if (stuck) {
                stuck = false;
                log("song is moving again", songMs - next, songMs);
            }
        } else {
            stuckMs += deltaMs;
        }
        if (stuckMs > STUCK_MS) {
            if (!stuck) {
                stuck = true;
                log("song has stopped moving, running the lights on the clock", songMs - next, songMs);
            }
            return next;
        }

        double diff = songMs - next;
        double size = Math.abs(diff);
        if (!slipped && size > LOG_MS) {
            slipped = true;
            log("slip", diff, songMs);
        } else if (slipped && size < IGNORE_MS * 2) {
            slipped = false;
            log("back in step", diff, songMs);
        }

        if (gaveUp) {
            return next;
        }
        if (diff < -GIVE_UP_MS) {
            gaveUp = true;
            log("too far ahead to wait, lining up at the next loop", diff, songMs);
            return next;
        }
        if (size <= IGNORE_MS) {
            return next;
        }
        if (diff > JUMP_MS) {
            return songMs;
        }
        if (diff < -JUMP_MS) {
            return cueMs;
        }
        double step = diff * Math.min(1, deltaMs / EASE_MS);
        return next + Math.max(step, -deltaMs / 2);
    }

    private static void log(String what, double diff, double songMs) {
        System.out.println(String.format("CueClock %tF %<tT: %s (lights %.2f s %s, song at %d:%02d)",
            System.currentTimeMillis(), what, Math.abs(diff) / 1000, diff < 0 ? "early" : "late",
            (int) (songMs / 60000), (int) (songMs / 1000) % 60));
    }
}
