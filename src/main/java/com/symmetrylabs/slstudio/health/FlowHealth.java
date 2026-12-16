package com.symmetrylabs.slstudio.health;

import com.symmetrylabs.slstudio.cue.CueManager;
import heronarts.lx.LX;
import heronarts.lx.LXAutomationRecorder;
import heronarts.lx.data.Project;

import java.io.File;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Health heartbeat for the Flow Guardian (tools/flow_guardian).
 *
 * Once a second, from the engine thread, sends one JSON line over UDP to
 * 127.0.0.1:7781 describing where SL Studio is on the way to "show ready":
 * project loaded, frames advancing, automation playing, output brightness,
 * Art-Net packets sent (and whether they carry nonzero levels), audio.
 * Because it runs on the engine thread, a frozen engine stops the heartbeat.
 *
 * Also listens on 127.0.0.1:7782 for a few plain-text recovery commands from
 * the Guardian ("brightness 0.8", "live on", "play"), applied on the engine thread.
 * Both sockets are loopback only. Works the same on Windows and macOS.
 */
public class FlowHealth {
    public static final int HEARTBEAT_PORT = Integer.getInteger("flow.health.port", 7781);
    public static final int COMMAND_PORT = Integer.getInteger("flow.health.commandPort", 7782);
    public static final String BRIGHTNESS_FILE = "flow-show-brightness.txt";

    private final LX lx;
    private final CueManager cueManager;
    private final String showName;
    private final long pid;
    private final long jvmStartMillis;
    private DatagramSocket out;
    private InetAddress loopback;

    private long frame = 0;
    private long framesAtLastBeat = 0;
    private double sinceBeatMs = 0;
    private long lastArtnetPackets = 0;
    private long lastAudioBytes = 0;

    public static FlowHealth attach(LX lx, CueManager cueManager, String showName) {
        FlowHealth health = new FlowHealth(lx, cueManager, showName);
        lx.engine.addLoopTask(health::loop);
        return health;
    }

    private FlowHealth(LX lx, CueManager cueManager, String showName) {
        this.lx = lx;
        this.cueManager = cueManager;
        this.showName = showName;
        ProcessHandle self = ProcessHandle.current();
        this.pid = self.pid();
        this.jvmStartMillis = self.info().startInstant().map(i -> i.toEpochMilli())
            .orElse(System.currentTimeMillis());
        loadShowBrightness();
        try {
            loopback = InetAddress.getLoopbackAddress();
            out = new DatagramSocket();
        } catch (Exception e) {
            System.err.println("FlowHealth: heartbeat disabled: " + e);
        }
        Thread commands = new Thread(this::commandLoop, "FlowHealth commands");
        commands.setDaemon(true);
        commands.start();
        Thread devices = new Thread(this::audioDeviceLoop, "FlowHealth audio devices");
        devices.setDaemon(true);
        devices.start();
        System.out.println("FlowHealth: heartbeat to 127.0.0.1:" + HEARTBEAT_PORT
            + ", commands on 127.0.0.1:" + COMMAND_PORT + ", pid " + pid);
    }

    /** Show brightness for a start at brightness 0: flow-show-brightness.txt, default 1.0. */
    private void loadShowBrightness() {
        File f = new File(BRIGHTNESS_FILE);
        if (!f.exists()) {
            return;
        }
        try {
            double v = Double.parseDouble(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim());
            if (v > 0 && v <= 1) {
                lx.engine.automation.showBrightness = v;
                System.out.println("FlowHealth: show brightness " + v + " from " + BRIGHTNESS_FILE);
            }
        } catch (Exception e) {
            System.err.println("FlowHealth: could not read " + BRIGHTNESS_FILE + ": " + e);
        }
    }

    private void loop(double deltaMs) {
        frame++;
        sinceBeatMs += deltaMs;
        if (sinceBeatMs < 1000) {
            return;
        }
        double elapsed = sinceBeatMs;
        sinceBeatMs = 0;
        try {
            send(buildBeat(elapsed));
        } catch (Exception e) {
            // Never let monitoring break the show.
            System.err.println("FlowHealth: heartbeat failed: " + e);
        }
    }

    private String buildBeat(double elapsedMs) {
        long now = System.currentTimeMillis();
        LXAutomationRecorder automation = lx.engine.automation;
        Project project = lx.getProject();
        String projectName = project == null ? null : project.getName();

        long packets = FlowHealthStats.artnetPackets.get();
        long audioBytes = FlowHealthStats.audioBytes.get();
        int artnetPeak = FlowHealthStats.artnetPeak;
        FlowHealthStats.artnetPeak = 0;
        int audioPeak = FlowHealthStats.audioPeak;
        FlowHealthStats.audioPeak = 0;

        Json j = new Json();
        j.put("v", 1);
        j.put("t", now);
        j.put("pid", pid);
        j.put("jvmStart", jvmStartMillis);
        j.put("show", showName);
        j.put("project", projectName);
        j.put("frame", frame);
        j.put("fps", (frame - framesAtLastBeat) * 1000.0 / elapsedMs);
        framesAtLastBeat = frame;
        j.put("showTime", cueManager == null || cueManager.isShowTime(false));
        j.put("autoPlay", automation.autoPlay.isOn());
        j.put("autoPlayPending", automation.isAutoPlayPending());
        j.put("automationRunning", automation.isRunning());
        j.put("automationEmpty", automation.isEmpty());
        j.put("armRecord", automation.armRecord.isOn());
        j.put("brightness", lx.engine.output.brightness.getValue());
        j.put("outputEnabled", lx.engine.output.enabled.isOn());
        j.put("artnetPackets", packets);
        j.put("artnetPps", (packets - lastArtnetPackets) * 1000.0 / elapsedMs);
        lastArtnetPackets = packets;
        j.put("artnetNonzeroPackets", FlowHealthStats.artnetNonzeroPackets.get());
        j.put("artnetErrors", FlowHealthStats.artnetErrors.get());
        j.put("artnetLastError", FlowHealthStats.artnetLastError);
        j.put("artnetPeak", artnetPeak);
        j.put("artnetLastNonzeroAgeMs", age(now, FlowHealthStats.artnetLastNonzeroMillis));
        j.put("audioPlay", lx.engine.audio.output.play.isOn());
        j.put("audioFile", lx.engine.audio.output.file.getString());
        j.put("audioBytesPerSec", (audioBytes - lastAudioBytes) * 1000.0 / elapsedMs);
        lastAudioBytes = audioBytes;
        j.put("audioPeak", audioPeak);
        j.put("audioLastWriteAgeMs", age(now, FlowHealthStats.audioLastWriteMillis));
        j.put("audioLastError", FlowHealthStats.audioLastError);
        j.put("audioDevices", audioDevices);
        return j.toString();
    }

    /* Audio output devices Java can see, refreshed once a minute off the engine thread. */
    private volatile String audioDevices = "";

    private void audioDeviceLoop() {
        while (true) {
            try {
                StringBuilder sb = new StringBuilder();
                javax.sound.sampled.Line.Info out = new javax.sound.sampled.Line.Info(javax.sound.sampled.SourceDataLine.class);
                for (javax.sound.sampled.Mixer.Info info : javax.sound.sampled.AudioSystem.getMixerInfo()) {
                    if (javax.sound.sampled.AudioSystem.getMixer(info).isLineSupported(out)) {
                        if (sb.length() > 0) {
                            sb.append(" | ");
                        }
                        sb.append(info.getName());
                    }
                }
                audioDevices = sb.toString();
            } catch (Throwable t) {
                audioDevices = "error: " + t;
            }
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static long age(long now, long then) {
        return then == 0 ? -1 : now - then;
    }

    private void send(String line) throws Exception {
        if (out == null) {
            return;
        }
        byte[] b = line.getBytes(StandardCharsets.UTF_8);
        out.send(new DatagramPacket(b, b.length, loopback, HEARTBEAT_PORT));
    }

    private void commandLoop() {
        try (DatagramSocket in = new DatagramSocket(COMMAND_PORT, InetAddress.getLoopbackAddress())) {
            byte[] buf = new byte[512];
            while (true) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                in.receive(p);
                String cmd = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8).trim();
                handle(cmd);
            }
        } catch (Exception e) {
            System.err.println("FlowHealth: command listener stopped: " + e);
        }
    }

    private void handle(String cmd) {
        String[] parts = cmd.split("\\s+");
        System.out.println("FlowHealth: command from Guardian: " + cmd);
        switch (parts[0]) {
            case "brightness":
                if (parts.length > 1) {
                    try {
                        double v = Math.max(0, Math.min(1, Double.parseDouble(parts[1])));
                        lx.engine.addTask(() -> lx.engine.output.brightness.setValue(v));
                    } catch (NumberFormatException e) {
                        System.err.println("FlowHealth: bad brightness " + parts[1]);
                    }
                }
                break;
            case "live":
                // "live on": turn the master Live (output enabled) switch on.
                if (parts.length > 1 && parts[1].equals("on")) {
                    lx.engine.addTask(() -> lx.engine.output.enabled.setValue(true));
                }
                break;
            case "play":
                lx.engine.automation.play.setValue(true);
                break;
            default:
                System.err.println("FlowHealth: unknown command " + cmd);
        }
    }

    /** Tiny flat JSON object writer (no nesting needed). */
    private static class Json {
        private final StringBuilder sb = new StringBuilder("{");

        private void key(String k) {
            if (sb.length() > 1) {
                sb.append(',');
            }
            sb.append('"').append(k).append("\":");
        }

        void put(String k, long v) { key(k); sb.append(v); }
        void put(String k, int v) { key(k); sb.append(v); }
        void put(String k, boolean v) { key(k); sb.append(v); }

        void put(String k, double v) {
            key(k);
            sb.append(Double.isFinite(v) ? String.format(java.util.Locale.ROOT, "%.3f", v) : "null");
        }

        void put(String k, String v) {
            key(k);
            if (v == null) {
                sb.append("null");
                return;
            }
            sb.append('"');
            for (char c : v.toCharArray()) {
                if (c == '"' || c == '\\') {
                    sb.append('\\').append(c);
                } else if (c < 0x20) {
                    sb.append(String.format("\\u%04x", (int) c));
                } else {
                    sb.append(c);
                }
            }
            sb.append('"');
        }

        @Override
        public String toString() {
            return sb.toString() + "}";
        }
    }
}
