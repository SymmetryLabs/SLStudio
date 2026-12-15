import java.net.*;
import java.nio.charset.StandardCharsets;

/**
 * Stand-in for SL Studio, for testing the Guardian without lights:
 *   java FakeSL.java good|dark|darkstuck|freeze|crash|noproject|audio
 * Sends FlowHealth-style heartbeats to 127.0.0.1:7781 and obeys
 * "brightness x" / "play" on 127.0.0.1:7782.
 */
public class FakeSL {
    static volatile double brightness = 1;
    static volatile boolean playing = false;

    public static void main(String[] a) throws Exception {
        String mode = a.length > 0 ? a[0] : "good";
        if (mode.equals("dark") || mode.equals("darkstuck")) brightness = 0;
        long pid = ProcessHandle.current().pid();
        long start = System.currentTimeMillis();
        Thread cmd = new Thread(() -> {
            try (DatagramSocket in = new DatagramSocket(7782, InetAddress.getLoopbackAddress())) {
                byte[] buf = new byte[256];
                while (true) {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    in.receive(p);
                    String c = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                    System.out.println("FakeSL got: " + c);
                    if (c.startsWith("brightness") && !mode.equals("darkstuck")) brightness = Double.parseDouble(c.split(" ")[1]);
                    if (c.equals("play")) playing = true;
                }
            } catch (Exception e) { System.out.println(e); }
        });
        cmd.setDaemon(true);
        cmd.start();
        DatagramSocket out = new DatagramSocket();
        long frame = 0, lastNonzero = 0;
        System.out.println("FakeSL " + mode + " pid " + pid);
        for (int t = 0; ; t++) {
            Thread.sleep(1000);
            long now = System.currentTimeMillis();
            if (mode.equals("crash") && t == 12) { System.out.println("FakeSL crashing"); System.exit(1); }
            if (mode.equals("freeze") && t >= 12) continue;
            if (t >= 2) playing = playing || t >= 4;
            frame += 60;
            if (brightness > 0 && t >= 3) lastNonzero = now;
            String project = mode.equals("noproject") ? "null" : "\"sticks-w-recordingV3.lxp\"";
            String j = String.format(java.util.Locale.ROOT,
                "{\"v\":1,\"t\":%d,\"pid\":%d,\"jvmStart\":%d,\"show\":\"mikey\",\"project\":%s,\"frame\":%d,\"fps\":60.0,"
                + "\"showTime\":true,\"autoPlay\":true,\"autoPlayPending\":%b,\"automationRunning\":%b,\"automationEmpty\":false,"
                + "\"armRecord\":false,\"brightness\":%.2f,\"outputEnabled\":true,\"artnetPackets\":%d,\"artnetPps\":%.1f,"
                + "\"artnetNonzeroPackets\":0,\"artnetErrors\":0,\"artnetLastError\":\"\",\"artnetPeak\":%d,"
                + "\"artnetLastNonzeroAgeMs\":%d,"
                + (mode.equals("audio")
                    ? "\"audioPlay\":true,\"audioFile\":\"song.wav\",\"audioBytesPerSec\":176400,\"audioPeak\":0,\"audioDevices\":\"Speakers (Realtek)\","
                    : "\"audioPlay\":false,\"audioFile\":\"\",\"audioBytesPerSec\":0,\"audioPeak\":0,")
                + "\"audioLastWriteAgeMs\":-1,\"audioLastError\":\"\"}",
                now, pid, start, project, frame, t < 4, playing, brightness, frame * 4, t >= 1 ? 240.0 : 0.0,
                brightness > 0 ? 255 : 0, lastNonzero == 0 ? -1 : now - lastNonzero);
            byte[] b = j.getBytes(StandardCharsets.UTF_8);
            out.send(new DatagramPacket(b, b.length, InetAddress.getLoopbackAddress(), 7781));
        }
    }
}
