package com.symmetrylabs.slstudio.health;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Counters the output and audio code bump as they work, read once a second by
 * FlowHealth for the Flow Guardian heartbeat. Cheap enough to run every frame:
 * one scan of each Art-Net packet's DMX bytes (a few hundred bytes for FLOW).
 */
public final class FlowHealthStats {
    private FlowHealthStats() {}

    /** Art-Net header (18 bytes: ID, opcode, version, seq, phys, universe, length). */
    private static final int ARTNET_DMX_DATA_OFFSET = 18;
    private static final int OPCODE_DMX_LO = 0x00, OPCODE_DMX_HI = 0x50;

    public static final AtomicLong artnetPackets = new AtomicLong();
    public static final AtomicLong artnetErrors = new AtomicLong();
    public static final AtomicLong artnetNonzeroPackets = new AtomicLong();
    public static volatile long artnetLastNonzeroMillis = 0;
    public static volatile long artnetLastSendMillis = 0;
    public static volatile String artnetLastError = "";
    /* Highest DMX byte seen since the last heartbeat; reset by FlowHealth. */
    public static volatile int artnetPeak = 0;

    public static final AtomicLong audioBytes = new AtomicLong();
    public static volatile long audioLastWriteMillis = 0;
    /* Highest 16-bit sample magnitude since the last heartbeat (0..32768). */
    public static volatile int audioPeak = 0;
    public static volatile String audioLastError = "";

    /** Called after an Art-Net datagram is sent successfully. */
    public static void artnetSent(byte[] data, int length) {
        long now = System.currentTimeMillis();
        artnetLastSendMillis = now;
        // Only DMX packets carry levels; ArtSync etc. are counted but not scanned.
        if (length <= ARTNET_DMX_DATA_OFFSET
            || (data[8] & 0xff) != OPCODE_DMX_LO || (data[9] & 0xff) != OPCODE_DMX_HI) {
            return;
        }
        artnetPackets.incrementAndGet();
        int peak = 0;
        for (int i = ARTNET_DMX_DATA_OFFSET; i < length; i++) {
            int v = data[i] & 0xff;
            if (v > peak) {
                peak = v;
            }
        }
        if (peak > 0) {
            artnetNonzeroPackets.incrementAndGet();
            artnetLastNonzeroMillis = now;
            if (peak > artnetPeak) {
                artnetPeak = peak;
            }
        }
    }

    public static void artnetFailed(Exception e) {
        artnetErrors.incrementAndGet();
        artnetLastError = String.valueOf(e.getLocalizedMessage());
    }

    /** Called after 16-bit little-endian PCM is written to the audio line. */
    public static void audioWritten(byte[] buffer, int len) {
        audioBytes.addAndGet(len);
        audioLastWriteMillis = System.currentTimeMillis();
        int peak = audioPeak;
        for (int i = 0; i + 1 < len; i += 2) {
            int s = Math.abs((short) ((buffer[i] & 0xff) | (buffer[i + 1] << 8)));
            if (s > peak) {
                peak = s;
            }
        }
        audioPeak = peak;
    }

    public static void audioFailed(Exception e) {
        audioLastError = String.valueOf(e.getLocalizedMessage());
    }
}
