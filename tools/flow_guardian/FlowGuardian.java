import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * FLOW Guardian: keeps SL Studio running AND checks that the show is actually
 * showing, then tells James when it isn't.
 *
 * Run (no build step, needs only the JDK already used for SL Studio):
 *     java FlowGuardian.java guardian.properties
 *
 * It launches SL Studio (gradlew run --offline), identifies the real SL Studio
 * JVM from the FlowHealth heartbeat (pid + start time, falling back to
 * `jps -l` for com.symmetrylabs.slstudio.SymmetryLauncher), and logs each
 * milestone on the way to "show ready":
 *     launched > process > project loaded > frames advancing >
 *     automation playing (when expected) > Art-Net sending > lit (show hours)
 * plus, separately, whether the PixLite reports it is outputting data.
 * A relaunch that never reaches show-ready is alerted as a failure, not a
 * recovery. Monitoring only: it never chooses patterns.
 *
 * Cross-platform (Windows show computer, macOS for testing). Windows-only:
 * reading crash details from the Windows Event Log.
 */
public class FlowGuardian {

    // ---------------------------------------------------------------- config

    final Properties cfg = new Properties();
    final boolean windows = System.getProperty("os.name").toLowerCase().startsWith("windows");
    Path guardianDir;
    Path slDir;
    Path logDir;
    Path pauseFile;

    String str(String k, String def) {
        String v = cfg.getProperty(k);
        return v == null || v.trim().isEmpty() ? def : v.trim();
    }

    int num(String k, int def) {
        try {
            return Integer.parseInt(str(k, String.valueOf(def)));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    double dbl(String k, double def) {
        try {
            return Double.parseDouble(str(k, String.valueOf(def)));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    boolean bool(String k, boolean def) {
        return Boolean.parseBoolean(str(k, String.valueOf(def)));
    }

    // ----------------------------------------------------------------- state

    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    final DateTimeFormatter tsFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    final DateTimeFormatter fileFmt = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    final long guardianStart = System.currentTimeMillis();

    volatile Map<String, Object> beat = null;
    volatile long beatAt = 0;

    Process gradle = null;
    long gradlePid = -1;
    long launchAt = 0;
    boolean launchedByUs = false;
    long slPid = -1;
    long slJvmStart = 0;
    long relaunchNotBefore = 0;
    long lastJpsCheck = 0;
    Path slLogFile = null;

    final Map<String, Long> milestones = new LinkedHashMap<>();
    final Map<String, String> pending = new LinkedHashMap<>();
    boolean readyAnnounced = false;
    boolean notReadyAlerted = false;
    boolean afterCrash = false;
    final Deque<Long> crashTimes = new ArrayDeque<>();
    int crashesSinceReport = 0;

    long darkSince = 0;
    int darkStep = 0;
    long audioStallSince = 0;
    long audioSilentSince = 0;
    long songMissingSince = 0;
    long deviceMissingSince = 0;
    long lastArtnetErrors = -1;
    long artnetErrorsSince = 0;

    final Map<String, Long> activeAlerts = new ConcurrentHashMap<>();
    final Deque<String> events = new ArrayDeque<>();
    String overall = "STARTING";
    LocalDateTime lastDailyReport = null;

    volatile Pixlite pixlite = new Pixlite();

    static class Pixlite {
        boolean httpReachable;
        long httpMs = -1;
        long lastHttpOk = 0;
        long lastPollReply = 0;
        String shortName = "";
        String nodeReport = "";
        int ports = 0;
        int portsOutputting = -1;
        String statusBody = "";
        int failedPolls = 0;
    }

    // ------------------------------------------------------------------ main

    public static void main(String[] args) throws Exception {
        new FlowGuardian().run(args.length > 0 ? args[0] : "guardian.properties");
    }

    void run(String configPath) throws Exception {
        Path cfgPath = Paths.get(configPath).toAbsolutePath();
        if (Files.exists(cfgPath)) {
            try (InputStream in = Files.newInputStream(cfgPath)) {
                cfg.load(in);
            }
        } else {
            System.out.println("No " + cfgPath + ", using defaults (copy guardian.example.properties)");
        }
        guardianDir = cfgPath.getParent();
        slDir = guardianDir.resolve(str("sl.dir", "../..")).normalize();
        logDir = guardianDir.resolve(str("log.dir", "logs")).normalize();
        Files.createDirectories(logDir.resolve("crashes"));
        pauseFile = slDir.resolve(str("pause.file", "GUARDIAN-PAUSED.txt"));

        event("info", "Guardian started. SL folder " + slDir + ", pause file " + pauseFile.getFileName());
        startHeartbeatListener();
        startStatusServer();
        daemon("pixlite", this::pixliteLoop);
        daemon("healthchecks", this::healthchecksLoop);

        // Give an already-running SL Studio a chance to show up before launching another.
        sleep(num("startup.waitSec", 8) * 1000L);
        while (true) {
            try {
                tick();
            } catch (Exception e) {
                event("error", "Guardian tick failed: " + e);
            }
            sleep(1000);
        }
    }

    // ------------------------------------------------------------- main loop

    void tick() throws Exception {
        long now = System.currentTimeMillis();
        boolean paused = Files.exists(pauseFile);
        Map<String, Object> b = beat;
        long beatAge = b == null ? Long.MAX_VALUE : now - beatAt;
        int hbTimeout = num("heartbeat.timeoutSec", 20) * 1000;

        if (b != null && beatAge < hbTimeout) {
            long pid = asLong(b.get("pid"), -1);
            if (pid > 0 && pid != slPid) {
                adopt(pid, asLong(b.get("jvmStart"), 0), "heartbeat");
            }
        }

        if (slPid < 0) {
            if (gradle == null) {
                if (paused) {
                    setOverall("PAUSED");
                    return;
                }
                if (now < relaunchNotBefore) {
                    return;
                }
                Optional<Long> running = findSlByJps(now);
                if (running.isPresent()) {
                    adopt(running.get(), 0, "jps");
                    return;
                }
                launch();
            } else if (!gradle.isAlive()) {
                handleExit("SL Studio exited before it started reporting (gradle exit code "
                    + gradle.exitValue() + "). Build or startup failure?");
            } else {
                checkReadyTimeout(now);
            }
            return;
        }

        boolean alive = ProcessHandle.of(slPid).map(ProcessHandle::isAlive).orElse(false);
        if (!alive) {
            String code = gradle != null && !gradle.isAlive() ? " (exit code " + gradle.exitValue() + ")" : "";
            handleExit("SL Studio process " + slPid + " ended" + code);
            return;
        }
        if (beatAge > hbTimeout) {
            if (b == null && now - launchAt < num("ready.timeoutSec", 180) * 1000L) {
                checkReadyTimeout(now);
                return;
            }
            if (paused) {
                setOverall("PAUSED");
                return;
            }
            event("crash", "SL Studio pid " + slPid + " stopped reporting for " + (beatAge / 1000)
                + " s (frozen). Killing it so it can be relaunched.");
            alert("frozen-" + now, 1, "SL Studio froze", "No heartbeat for " + (beatAge / 1000)
                + " s. Guardian is killing and relaunching it.");
            ProcessHandle.of(slPid).ifPresent(ProcessHandle::destroyForcibly);
            if (gradle != null) {
                gradle.destroyForcibly();
            }
            sleep(3000);
            handleExit("SL Studio killed after freezing");
            return;
        }
        evaluate(b, now, paused);
    }

    void adopt(long pid, long jvmStart, String how) {
        if (slPid > 0 && slPid != pid) {
            event("warn", "SL Studio pid changed from " + slPid + " to " + pid);
        }
        boolean fresh = slPid < 0;
        slPid = pid;
        slJvmStart = jvmStart;
        if (launchAt == 0) {
            launchAt = System.currentTimeMillis();
        }
        if (fresh && gradle == null) {
            event("info", "Adopted already-running SL Studio pid " + pid + " (found by " + how + ")");
        }
        milestone("process", "pid " + pid + (jvmStart > 0 ? ", JVM started " + fmt(jvmStart) : ""));
    }

    void launch() throws IOException {
        String cmd = str("sl.command", windows ? "cmd /c gradlew.bat run --offline" : "./gradlew run --offline");
        slLogFile = logDir.resolve("sl-" + LocalDateTime.now().format(fileFmt) + ".log");
        ProcessBuilder pb = new ProcessBuilder(cmd.split("\\s+"))
            .directory(slDir.toFile())
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(slLogFile.toFile()));
        gradle = pb.start();
        gradlePid = gradle.pid();
        launchAt = System.currentTimeMillis();
        launchedByUs = true;
        milestones.clear();
        readyAnnounced = false;
        notReadyAlerted = false;
        darkSince = 0;
        darkStep = 0;
        event("launch", "Launching SL Studio: " + cmd + " (launcher pid " + gradlePid + ", log "
            + slLogFile.getFileName() + ")");
        milestone("launched", "launcher pid " + gradlePid);
    }

    void handleExit(String why) {
        long now = System.currentTimeMillis();
        long ranFor = launchAt > 0 ? (now - launchAt) / 1000 : -1;
        String details = collectCrashDetails(slPid);
        event("crash", why + (ranFor >= 0 ? " after " + ranFor + " s" : "") + (details.isEmpty() ? "" : ". " + details));
        crashTimes.addLast(now);
        crashesSinceReport++;
        while (!crashTimes.isEmpty() && now - crashTimes.peekFirst() > 30 * 60_000L) {
            crashTimes.removeFirst();
        }
        boolean paused = Files.exists(pauseFile);
        int delay = num("relaunch.delaySec", 10);
        if (crashTimes.size() >= num("crashloop.count", 4)) {
            delay = num("crashloop.backoffSec", 300);
            alert("crashloop", 1, "SL Studio keeps crashing",
                crashTimes.size() + " exits in 30 min. Waiting " + delay + " s before trying again. Last: " + why
                    + (details.isEmpty() ? "" : "\n" + details));
        } else if (!paused) {
            alert("crash-" + now, 0, "SL Studio crashed, relaunching",
                why + (details.isEmpty() ? "" : "\n" + details)
                    + "\nYou'll get another alert if it doesn't reach show-ready.");
        }
        if (paused) {
            event("info", "Pause file present: not relaunching");
        }
        gradle = null;
        slPid = -1;
        beat = null;
        launchAt = 0;
        milestones.clear();
        readyAnnounced = false;
        afterCrash = true;
        relaunchNotBefore = now + delay * 1000L;
        setOverall(paused ? "PAUSED" : "RELAUNCHING");
    }

    void checkReadyTimeout(long now) {
        int timeout = num("ready.timeoutSec", 180);
        if (launchAt > 0 && now - launchAt > timeout * 1000L && !notReadyAlerted) {
            notReadyAlerted = true;
            setOverall("NOT READY");
            alert("notready", 1, "SL Studio started but is NOT show-ready",
                "After " + timeout + " s still missing: " + missing() + ". Log: "
                    + (slLogFile == null ? "?" : slLogFile.getFileName()));
        }
    }

    String missing() {
        List<String> m = new ArrayList<>();
        for (String k : new String[] {"process", "project", "frames", "artnet", "automation", "lit"}) {
            if (!milestones.containsKey(k)) {
                m.add(pending.getOrDefault(k, k));
            }
        }
        return m.isEmpty() ? "nothing" : String.join(", ", m);
    }

    // ------------------------------------------------------------ evaluation

    void evaluate(Map<String, Object> b, long now, boolean paused) {
        String project = asString(b.get("project"));
        double fps = asDouble(b.get("fps"), 0);
        boolean showTime = litHoursOverride().orElse(asBool(b.get("showTime")));
        boolean autoPlay = asBool(b.get("autoPlay"));
        boolean autoPlayPending = asBool(b.get("autoPlayPending"));
        boolean automationRunning = asBool(b.get("automationRunning"));
        boolean automationEmpty = asBool(b.get("automationEmpty"));
        boolean armRecord = asBool(b.get("armRecord"));
        double brightness = asDouble(b.get("brightness"), -1);
        boolean outputEnabled = asBool(b.get("outputEnabled"));
        double pps = asDouble(b.get("artnetPps"), 0);
        long nonzeroAge = asLong(b.get("artnetLastNonzeroAgeMs"), -1);
        int darkGraceMs = num("lit.graceSec", 30) * 1000;
        boolean lit = nonzeroAge >= 0 && nonzeroAge < darkGraceMs;

        pending.clear();
        if (project != null && !project.isEmpty()) {
            milestone("project", project);
        } else {
            pending.put("project", "project loaded");
        }
        if (fps >= dbl("frames.minFps", 5)) {
            milestone("frames", String.format("%.0f fps", fps));
        } else {
            pending.put("frames", String.format("frames advancing (%.1f fps)", fps));
        }
        if (pps > 0 && outputEnabled) {
            milestone("artnet", String.format("%.0f packets/s", pps));
        } else {
            pending.put("artnet", outputEnabled ? "Art-Net sending" : "Art-Net sending (output disabled)");
        }
        boolean automationExpected = showTime && autoPlay && !automationEmpty && !armRecord;
        if (!automationExpected) {
            milestone("automation", "not expected now" + (showTime ? "" : " (outside show hours)"));
        } else if (automationRunning) {
            milestone("automation", "playing");
        } else {
            pending.put("automation", autoPlayPending ? "automation (AutoPlay countdown)" : "automation playing");
        }
        if (!showTime) {
            milestone("lit", "not required (outside show hours)");
        } else if (lit) {
            milestone("lit", String.format("nonzero output, brightness %.2f", brightness));
        } else {
            pending.put("lit", String.format("nonzero output (brightness %.2f)", brightness));
        }
        Pixlite px = pixlite;
        if (px.portsOutputting > 0) {
            milestone("controller", px.shortName + " outputting on " + px.portsOutputting + " port(s)");
        }

        boolean ready = pending.isEmpty();
        if (ready && !readyAnnounced) {
            readyAnnounced = true;
            long took = (now - launchAt) / 1000;
            event("ready", "SHOW READY " + took + " s after " + (launchedByUs ? "launch" : "adoption") + ". " + summary(b));
            if (afterCrash) {
                alert("recovered-" + now, -1, "Flow recovered", "SL Studio relaunched and is show-ready after "
                    + took + " s. " + summary(b));
                afterCrash = false;
            }
            resolve("notready");
            resolve("crashloop");
            notReadyAlerted = true; // only alert not-ready once per launch
        }
        if (!readyAnnounced) {
            checkReadyTimeout(now);
        }

        if (paused) {
            setOverall("PAUSED");
            return;
        }

        // Dark during show hours: recover step by step, then alert.
        boolean settled = readyAnnounced || now - launchAt > num("ready.timeoutSec", 180) * 1000L;
        if (showTime && !lit && !autoPlayPending && settled || showTime && !lit && brightness <= 0.001 && !autoPlayPending) {
            if (darkSince == 0) {
                darkSince = now;
                darkStep = 0;
                event("warn", "Output is dark during show hours. " + summary(b));
            }
            long darkFor = now - darkSince;
            if (darkStep == 0) {
                darkStep = 1;
                if (brightness <= 0.001) {
                    double v = showBrightness();
                    event("recover", "Output brightness is 0 during show hours: setting it to " + v);
                    command("brightness " + v);
                }
            } else if (darkStep == 1 && darkFor > 20_000) {
                darkStep = 2;
                if (autoPlay && !automationEmpty && !automationRunning && !armRecord) {
                    event("recover", "Still dark and automation is stopped: pressing Play");
                    command("play");
                }
            } else if (darkStep == 2 && darkFor > num("dark.alertSec", 90) * 1000L) {
                darkStep = 3;
                alert("dark", 1, "Flow is DARK during show hours",
                    "No nonzero light output for " + darkFor / 1000 + " s, after Guardian tried brightness and Play. "
                        + summary(b));
            }
        } else if (darkSince != 0 && (lit || !showTime)) {
            event("info", "Output is lit again (dark for " + (now - darkSince) / 1000 + " s)");
            darkSince = 0;
            darkStep = 0;
            resolve("dark");
        }

        // Art-Net send errors (network down, wrong address, cable).
        long errors = asLong(b.get("artnetErrors"), 0);
        if (lastArtnetErrors >= 0 && errors > lastArtnetErrors) {
            if (artnetErrorsSince == 0) {
                artnetErrorsSince = now;
            } else if (now - artnetErrorsSince > 30_000) {
                alert("artnet", 1, "Art-Net send errors", "SL Studio can't send to the PixLite: "
                    + asString(b.get("artnetLastError")));
            }
        } else if (errors == lastArtnetErrors) {
            artnetErrorsSince = 0;
            resolve("artnet");
        }
        lastArtnetErrors = errors;

        // Audio: playing but no samples reaching the sound card.
        boolean audioPlay = asBool(b.get("audioPlay"));
        double audioRate = asDouble(b.get("audioBytesPerSec"), 0);
        if (bool("audio.monitor", true) && audioPlay && audioRate <= 0) {
            if (audioStallSince == 0) {
                audioStallSince = now;
            } else if (now - audioStallSince > num("audio.stallSec", 15) * 1000L) {
                alert("audio", 0, "Audio stalled", "SL Studio audio is set to play but nothing is reaching the sound card. "
                    + asString(b.get("audioLastError")));
            }
        } else {
            audioStallSince = 0;
            resolve("audio");
        }
        // Audio flowing but digital silence (peak 0) for a while.
        double audioPeak = asDouble(b.get("audioPeak"), 0);
        if (bool("audio.monitor", true) && audioPlay && audioRate > 0 && audioPeak <= 0) {
            if (audioSilentSince == 0) {
                audioSilentSince = now;
            } else if (now - audioSilentSince > num("audio.silentSec", 30) * 1000L) {
                alert("audio-silent", 0, "Audio is silent", "SL Studio is playing "
                    + asString(b.get("audioFile")) + " but the signal has been silent for "
                    + (now - audioSilentSince) / 1000 + " s.");
            }
        } else if (audioPeak > 0 || !audioPlay) {
            audioSilentSince = 0;
            resolve("audio-silent");
        }
        // Show playing in show hours without its song.
        String audioFile = asString(b.get("audioFile"));
        boolean songExpected = bool("audio.expectWithAutomation", true) && showTime && automationRunning
            && audioFile != null && !audioFile.isEmpty();
        if (songExpected && !audioPlay) {
            if (songMissingSince == 0) {
                songMissingSince = now;
            } else if (now - songMissingSince > num("audio.songMissingSec", 20) * 1000L) {
                alert("audio-song", 0, "Show is playing without its song",
                    "Automation is running but audio (" + audioFile + ") is not playing.");
            }
        } else {
            songMissingSince = 0;
            resolve("audio-song");
        }
        // Sound card (MOTU) disappeared from the audio devices list.
        String wanted = str("audio.device", "UltraLite");
        String devices = asString(b.get("audioDevices"));
        if (bool("audio.monitor", true) && !wanted.isEmpty() && devices != null && !devices.isEmpty()) {
            if (!devices.toLowerCase().contains(wanted.toLowerCase())) {
                if (deviceMissingSince == 0) {
                    deviceMissingSince = now;
                } else if (now - deviceMissingSince > num("audio.deviceMissingSec", 90) * 1000L) {
                    alert("audio-device", 1, "Sound card missing", "No audio output named '" + wanted
                        + "'. Seen: " + devices);
                }
            } else {
                deviceMissingSince = 0;
                resolve("audio-device");
            }
        }

        // Controller: reachable, and outputting while we send.
        if (!str("pixlite.ip", "").isEmpty()) {
            if (px.failedPolls >= num("pixlite.failedPollsToAlert", 3)) {
                alert("pixlite", 1, "PixLite not responding", "No answer from " + str("pixlite.ip", "")
                    + " for " + px.failedPolls + " checks. Power or network?");
            } else if (px.failedPolls == 0) {
                resolve("pixlite");
            }
        }

        if (darkSince != 0) {
            setOverall("DARK");
        } else if (!readyAnnounced) {
            setOverall("STARTING");
        } else {
            setOverall("OK");
        }
        dailyReport(b);
    }

    Optional<Boolean> litHoursOverride() {
        String hours = str("lit.hours", "");
        if (hours.isEmpty()) {
            return Optional.empty();
        }
        try {
            String[] p = hours.split("-");
            LocalTime start = LocalTime.parse(p[0].trim());
            LocalTime end = LocalTime.parse(p[1].trim());
            LocalTime t = LocalTime.now();
            boolean in = start.isBefore(end) ? !t.isBefore(start) && t.isBefore(end) : !t.isBefore(start) || t.isBefore(end);
            return Optional.of(in);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    double showBrightness() {
        double v = dbl("show.brightness", 0);
        if (v > 0) {
            return v;
        }
        try {
            v = Double.parseDouble(Files.readString(slDir.resolve("flow-show-brightness.txt")).trim());
            if (v > 0 && v <= 1) {
                return v;
            }
        } catch (Exception ignored) {
        }
        return 1.0;
    }

    String summary(Map<String, Object> b) {
        return String.format("Project %s, %.0f fps, show hours %s, automation %s, brightness %.2f, Art-Net %.0f pkt/s, last light %s, audio %s",
            asString(b.get("project")), asDouble(b.get("fps"), 0), asBool(b.get("showTime")) ? "yes" : "no",
            asBool(b.get("automationRunning")) ? "playing" : "stopped", asDouble(b.get("brightness"), -1),
            asDouble(b.get("artnetPps"), 0), ageText(asLong(b.get("artnetLastNonzeroAgeMs"), -1)),
            asBool(b.get("audioPlay")) ? String.format("playing (peak %.0f%%)", asDouble(b.get("audioPeak"), 0) / 327.68) : "off");
    }

    static String ageText(long ms) {
        return ms < 0 ? "never" : ms < 2000 ? "now" : (ms / 1000) + " s ago";
    }

    void dailyReport(Map<String, Object> b) {
        String at = str("daily.reportTime", "");
        if (at.isEmpty()) {
            return;
        }
        try {
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime due = now.toLocalDate().atTime(LocalTime.parse(at));
            if (now.isBefore(due) || (lastDailyReport != null && !lastDailyReport.isBefore(due))) {
                return;
            }
            lastDailyReport = now;
            alert("daily-" + now.toLocalDate(), -1, "Flow daily check: " + overall,
                crashesSinceReport + " SL Studio exit(s) since last report. " + summary(b));
            crashesSinceReport = 0;
        } catch (Exception ignored) {
        }
    }

    void milestone(String name, String detail) {
        if (!milestones.containsKey(name)) {
            long now = System.currentTimeMillis();
            milestones.put(name, now);
            long since = launchAt > 0 ? (now - launchAt) / 1000 : 0;
            event("milestone", name + " (+" + since + " s): " + detail);
        }
    }

    void setOverall(String s) {
        if (!s.equals(overall)) {
            event("state", overall + " -> " + s);
            overall = s;
        }
    }

    // --------------------------------------------------------- SL discovery

    Optional<Long> findSlByJps(long now) {
        if (now - lastJpsCheck < 30_000) {
            return Optional.empty();
        }
        lastJpsCheck = now;
        Path jps = Paths.get(System.getProperty("java.home"), "bin", windows ? "jps.exe" : "jps");
        if (!Files.exists(jps)) {
            return Optional.empty();
        }
        try {
            Process p = new ProcessBuilder(jps.toString(), "-l").redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            p.waitFor();
            for (String line : out.split("\\R")) {
                if (line.contains("com.symmetrylabs.slstudio.SymmetryLauncher")) {
                    return Optional.of(Long.parseLong(line.trim().split("\\s+")[0]));
                }
            }
        } catch (Exception e) {
            event("warn", "jps check failed: " + e);
        }
        return Optional.empty();
    }

    // --------------------------------------------------------- crash details

    String collectCrashDetails(long pid) {
        StringBuilder summary = new StringBuilder();
        StringBuilder full = new StringBuilder();
        String stamp = LocalDateTime.now().format(fileFmt);
        try {
            // HotSpot fatal error log (native crashes such as the Intel OpenGL driver fault).
            File[] errs = slDir.toFile().listFiles((d, n) -> n.startsWith("hs_err_pid") && n.endsWith(".log"));
            if (errs != null) {
                for (File f : errs) {
                    boolean match = pid > 0 && f.getName().equals("hs_err_pid" + pid + ".log");
                    boolean recent = System.currentTimeMillis() - f.lastModified() < 5 * 60_000L;
                    if (match || recent) {
                        Path dest = logDir.resolve("crashes").resolve(stamp + "-" + f.getName());
                        Files.copy(f.toPath(), dest, StandardCopyOption.REPLACE_EXISTING);
                        List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.ISO_8859_1);
                        for (int i = 0; i < lines.size(); i++) {
                            if (lines.get(i).startsWith("# Problematic frame:") && i + 1 < lines.size()) {
                                summary.append("Problematic frame: ").append(lines.get(i + 1).replace("#", "").trim()).append(". ");
                            }
                            if (lines.get(i).contains("EXCEPTION_") && lines.get(i).startsWith("#")) {
                                summary.append(lines.get(i).replace("#", "").trim()).append(". ");
                            }
                        }
                        summary.append("Saved ").append(dest.getFileName()).append(". ");
                    }
                }
            }
            if (windows) {
                String q = "*[System[(EventID=1000) and TimeCreated[timediff(@SystemTime) <= 600000]]]";
                Process p = new ProcessBuilder("wevtutil", "qe", "Application", "/q:" + q, "/c:5", "/rd:true", "/f:text")
                    .redirectErrorStream(true).start();
                String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                p.waitFor();
                if (out.toLowerCase().contains("java")) {
                    full.append("=== Windows Application Error events (last 10 min) ===\n").append(out).append('\n');
                    for (String line : out.split("\\R")) {
                        String t = line.trim();
                        if (t.startsWith("Faulting module name:") || t.startsWith("Exception code:")) {
                            summary.append(t).append(". ");
                        }
                    }
                }
            }
            if (slLogFile != null && Files.exists(slLogFile)) {
                List<String> lines = Files.readAllLines(slLogFile, StandardCharsets.UTF_8);
                full.append("=== Last lines of ").append(slLogFile.getFileName()).append(" ===\n");
                for (String l : lines.subList(Math.max(0, lines.size() - 60), lines.size())) {
                    full.append(l).append('\n');
                }
            }
            if (full.length() > 0) {
                Path f = logDir.resolve("crashes").resolve(stamp + "-details.txt");
                Files.writeString(f, full.toString());
                summary.append("Details in ").append(f.getFileName()).append('.');
            }
        } catch (Exception e) {
            summary.append("(crash details incomplete: ").append(e).append(")");
        }
        return summary.toString().trim();
    }

    // -------------------------------------------------------------- heartbeat

    void startHeartbeatListener() throws IOException {
        int port = num("heartbeat.port", 7781);
        DatagramSocket in = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
        daemon("heartbeat", () -> {
            byte[] buf = new byte[8192];
            while (true) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    in.receive(p);
                    beat = FlatJson.parse(new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8));
                    beatAt = System.currentTimeMillis();
                } catch (Exception e) {
                    event("warn", "Bad heartbeat: " + e);
                }
            }
        });
    }

    void command(String cmd) {
        try (DatagramSocket s = new DatagramSocket()) {
            byte[] b = cmd.getBytes(StandardCharsets.UTF_8);
            s.send(new DatagramPacket(b, b.length, InetAddress.getLoopbackAddress(), num("command.port", 7782)));
        } catch (IOException e) {
            event("error", "Could not send '" + cmd + "' to SL Studio: " + e);
        }
    }

    // ---------------------------------------------------------------- PixLite

    void pixliteLoop() {
        String ip = str("pixlite.ip", "");
        if (ip.isEmpty()) {
            return;
        }
        DatagramSocket artnet = null;
        if (bool("pixlite.artpoll", true)) {
            try {
                artnet = new DatagramSocket(null);
                artnet.setReuseAddress(true);
                artnet.setSoTimeout(2000);
                artnet.bind(new InetSocketAddress(6454));
            } catch (IOException e) {
                event("warn", "ArtPoll disabled (could not listen on Art-Net port 6454): " + e);
                artnet = null;
            }
        }
        while (true) {
            Pixlite px = new Pixlite();
            Pixlite prev = pixlite;
            px.lastHttpOk = prev.lastHttpOk;
            px.lastPollReply = prev.lastPollReply;
            boolean answered = false;
            long t0 = System.currentTimeMillis();
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create("http://" + ip + "/"))
                    .timeout(Duration.ofSeconds(4)).GET().build();
                http.send(req, HttpResponse.BodyHandlers.discarding());
                px.httpReachable = true;
                px.httpMs = System.currentTimeMillis() - t0;
                px.lastHttpOk = System.currentTimeMillis();
                answered = true;
            } catch (Exception e) {
                px.httpReachable = false;
            }
            String statusUrl = str("pixlite.statusUrl", "");
            if (!statusUrl.isEmpty()) {
                try {
                    HttpRequest req = HttpRequest.newBuilder(URI.create(statusUrl.replace("{ip}", ip)))
                        .timeout(Duration.ofSeconds(4)).GET().build();
                    String body = http.send(req, HttpResponse.BodyHandlers.ofString()).body();
                    px.statusBody = body.length() > 4000 ? body.substring(0, 4000) + "..." : body;
                } catch (Exception e) {
                    px.statusBody = "error: " + e;
                }
            }
            if (artnet != null) {
                try {
                    answered |= artPoll(artnet, ip, px);
                } catch (Exception e) {
                    // no reply this round
                }
            }
            px.failedPolls = answered ? 0 : prev.failedPolls + 1;
            if (!answered && prev.failedPolls == 0) {
                event("warn", "PixLite " + ip + " did not answer");
            } else if (answered && prev.failedPolls > 0) {
                event("info", "PixLite " + ip + " answering again");
            }
            pixlite = px;
            sleep(num("pixlite.pollSec", 20) * 1000L);
        }
    }

    /** Standard Art-Net ArtPoll / ArtPollReply: name, node report, and per-port "data is being output". */
    boolean artPoll(DatagramSocket s, String ip, Pixlite px) throws IOException {
        byte[] poll = new byte[14];
        byte[] id = "Art-Net\0".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(id, 0, poll, 0, 8);
        poll[8] = 0x00;
        poll[9] = 0x20; // OpPoll
        poll[10] = 0;
        poll[11] = 14;
        InetAddress addr = InetAddress.getByName(ip);
        s.send(new DatagramPacket(poll, poll.length, addr, 6454));
        long deadline = System.currentTimeMillis() + 2000;
        byte[] buf = new byte[1024];
        while (System.currentTimeMillis() < deadline) {
            DatagramPacket p = new DatagramPacket(buf, buf.length);
            s.receive(p);
            byte[] d = p.getData();
            if (p.getLength() < 190 || !p.getAddress().equals(addr) || (d[8] & 0xff) != 0x00 || (d[9] & 0xff) != 0x21) {
                continue;
            }
            px.shortName = cstr(d, 26, 18);
            px.nodeReport = cstr(d, 108, 64);
            px.ports = Math.min(4, d[173] & 0xff);
            int outputting = 0;
            for (int i = 0; i < px.ports; i++) {
                if ((d[182 + i] & 0x80) != 0) {
                    outputting++;
                }
            }
            px.portsOutputting = outputting;
            px.lastPollReply = System.currentTimeMillis();
            return true;
        }
        return false;
    }

    static String cstr(byte[] d, int off, int len) {
        int end = off;
        while (end < off + len && d[end] != 0) {
            end++;
        }
        return new String(d, off, end - off, StandardCharsets.US_ASCII).trim();
    }

    // ----------------------------------------------------------------- alerts

    void alert(String key, int priority, String title, String message) {
        boolean oneShot = key.startsWith("crash-") || key.startsWith("frozen-") || key.startsWith("recovered-") || key.startsWith("daily-")
            || key.startsWith("resolved-");
        if (activeAlerts.containsKey(key)) {
            return;
        }
        if (!oneShot) {
            activeAlerts.put(key, System.currentTimeMillis());
        }
        event("alert", title + ": " + message);
        String token = str("pushover.token", "");
        String user = str("pushover.user", "");
        if (token.isEmpty() || user.isEmpty()) {
            event("warn", "Pushover not configured, alert not sent");
            return;
        }
        if (priority >= 1 && bool("pushover.emergency", false)) {
            priority = 2;
        }
        int p = priority;
        daemon("pushover", () -> {
            try {
                String form = "token=" + enc(token) + "&user=" + enc(user) + "&title=" + enc("FLOW: " + title)
                    + "&message=" + enc(message.length() > 1000 ? message.substring(0, 1000) : message)
                    + "&priority=" + p + (p == 2 ? "&retry=120&expire=3600" : "")
                    + (str("status.publicUrl", "").isEmpty() ? "" : "&url=" + enc(str("status.publicUrl", "")));
                HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.pushover.net/1/messages.json"))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build();
                HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() != 200) {
                    event("error", "Pushover refused alert: " + r.statusCode() + " " + r.body());
                }
            } catch (Exception e) {
                event("error", "Pushover send failed (internet down?): " + e);
            }
        });
    }

    void resolve(String key) {
        Long since = activeAlerts.remove(key);
        if (since != null) {
            long mins = (System.currentTimeMillis() - since) / 60_000;
            event("resolved", key + " cleared after " + mins + " min");
            alert("resolved-" + key + "-" + since, -1, "Resolved: " + key, "Cleared after " + mins + " min.");
        }
    }

    static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** Dead-man switch: healthchecks.io alerts James if these pings stop (NUC off, Guardian dead, internet down). */
    void healthchecksLoop() {
        String url = str("healthchecks.url", "");
        if (url.isEmpty()) {
            return;
        }
        while (true) {
            boolean bad = overall.equals("DARK") || overall.equals("NOT READY") || activeAlerts.containsKey("crashloop");
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url + (bad ? "/fail" : "")))
                    .timeout(Duration.ofSeconds(15))
                    .POST(HttpRequest.BodyPublishers.ofString(overall + "\n" + String.join("\n", recentEvents(10))))
                    .build();
                http.send(req, HttpResponse.BodyHandlers.discarding());
            } catch (Exception e) {
                // internet down: healthchecks.io will notice the silence
            }
            sleep(num("healthchecks.intervalSec", 60) * 1000L);
        }
    }

    // ------------------------------------------------------------ status page

    void startStatusServer() {
        int port = num("status.port", 8787);
        if (port <= 0) {
            return;
        }
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(str("status.bind", "127.0.0.1"), port), 0);
            server.createContext("/status.json", ex -> reply(ex, "application/json", statusJson()));
            server.createContext("/", ex -> reply(ex, "text/html; charset=utf-8", statusHtml()));
            server.setExecutor(null);
            server.start();
            event("info", "Status page on http://" + str("status.bind", "127.0.0.1") + ":" + port + "/");
        } catch (IOException e) {
            event("warn", "Status page disabled: " + e);
        }
    }

    void reply(HttpExchange ex, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(200, b.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(b);
        }
    }

    String statusJson() {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"overall\":\"").append(overall).append("\",\"slPid\":").append(slPid);
        sb.append(",\"heartbeatAgeMs\":").append(beat == null ? -1 : System.currentTimeMillis() - beatAt);
        sb.append(",\"milestones\":{");
        int i = 0;
        for (Map.Entry<String, Long> e : milestones.entrySet()) {
            sb.append(i++ > 0 ? "," : "").append('"').append(e.getKey()).append("\":\"").append(fmt(e.getValue())).append('"');
        }
        sb.append("},\"activeAlerts\":[");
        i = 0;
        for (String k : activeAlerts.keySet()) {
            sb.append(i++ > 0 ? "," : "").append('"').append(jsonEsc(k)).append('"');
        }
        Pixlite px = pixlite;
        sb.append("],\"pixlite\":{\"reachable\":").append(px.failedPolls == 0).append(",\"portsOutputting\":")
            .append(px.portsOutputting).append(",\"nodeReport\":\"").append(jsonEsc(px.nodeReport)).append("\"}");
        sb.append(",\"events\":[");
        i = 0;
        for (String e : recentEvents(50)) {
            sb.append(i++ > 0 ? "," : "").append('"').append(jsonEsc(e)).append('"');
        }
        return sb.append("]}").toString();
    }

    String statusHtml() {
        String color = overall.equals("OK") ? "#1b7f3b" : overall.equals("PAUSED") || overall.equals("STARTING") ? "#a06a00" : "#b00020";
        StringBuilder sb = new StringBuilder();
        sb.append("<!doctype html><meta charset=utf-8><meta http-equiv=refresh content=5>")
            .append("<meta name=viewport content='width=device-width,initial-scale=1'><title>FLOW ").append(overall)
            .append("</title><style>body{font:15px system-ui;margin:16px;max-width:900px}td{padding:2px 10px 2px 0;vertical-align:top}")
            .append(".s{color:#fff;background:").append(color).append(";padding:10px 14px;font-size:22px;border-radius:6px}")
            .append("pre{white-space:pre-wrap;font-size:12px;background:#f4f4f4;padding:8px}</style>")
            .append("<div class=s>FLOW: ").append(overall).append("</div>");
        sb.append("<h3>Show-ready milestones</h3><table>");
        for (String k : new String[] {"launched", "process", "project", "frames", "automation", "artnet", "lit", "controller"}) {
            Long t = milestones.get(k);
            String note = pending.getOrDefault(k, "");
            sb.append("<tr><td>").append(t != null ? "&#9989;" : "&#11036;").append("</td><td>").append(k).append("</td><td>")
                .append(t != null ? fmt(t) : esc(note)).append("</td></tr>");
        }
        sb.append("</table><h3>SL Studio</h3>");
        Map<String, Object> b = beat;
        if (b != null) {
            sb.append("<p>").append(esc(summary(b))).append("<br>pid ").append(slPid).append(", heartbeat ")
                .append(ageText(System.currentTimeMillis() - beatAt)).append("</p>");
        } else {
            sb.append("<p>No heartbeat.</p>");
        }
        Pixlite px = pixlite;
        sb.append("<h3>PixLite ").append(esc(str("pixlite.ip", "(not set)"))).append("</h3><p>")
            .append(px.failedPolls == 0 ? "answering" : "NOT answering (" + px.failedPolls + " checks)")
            .append(px.httpMs >= 0 ? ", web " + px.httpMs + " ms" : "")
            .append(px.portsOutputting >= 0 ? ", outputting on " + px.portsOutputting + "/" + px.ports + " ports" : "")
            .append(px.nodeReport.isEmpty() ? "" : "<br>" + esc(px.shortName + ": " + px.nodeReport)).append("</p>");
        if (!px.statusBody.isEmpty()) {
            sb.append("<pre>").append(esc(px.statusBody)).append("</pre>");
        }
        sb.append("<h3>Active alerts</h3><p>").append(activeAlerts.isEmpty() ? "none" : esc(String.join(", ", activeAlerts.keySet())))
            .append("</p><h3>Recent events</h3><pre>");
        List<String> ev = recentEvents(60);
        for (int i = ev.size() - 1; i >= 0; i--) {
            sb.append(esc(ev.get(i))).append('\n');
        }
        return sb.append("</pre>").toString();
    }

    // ---------------------------------------------------------------- logging

    synchronized void event(String kind, String text) {
        String line = LocalDateTime.now().format(tsFmt) + "  " + String.format("%-9s", kind) + " " + text;
        System.out.println(line);
        events.addLast(line);
        while (events.size() > 300) {
            events.removeFirst();
        }
        if (logDir != null) {
            try {
                Path f = logDir.resolve("guardian-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM")) + ".log");
                Files.writeString(f, line + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ignored) {
            }
        }
    }

    synchronized List<String> recentEvents(int n) {
        List<String> all = new ArrayList<>(events);
        return all.subList(Math.max(0, all.size() - n), all.size());
    }

    String fmt(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(tsFmt);
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String jsonEsc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    // ---------------------------------------------------------------- helpers

    void daemon(String name, Runnable r) {
        Thread t = new Thread(() -> {
            try {
                r.run();
            } catch (Exception e) {
                event("error", name + " thread stopped: " + e);
            }
        }, "guardian-" + name);
        t.setDaemon(true);
        t.start();
    }

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    static long asLong(Object o, long def) {
        return o instanceof Number ? ((Number) o).longValue() : def;
    }

    static double asDouble(Object o, double def) {
        return o instanceof Number ? ((Number) o).doubleValue() : def;
    }

    static boolean asBool(Object o) {
        return Boolean.TRUE.equals(o);
    }

    static String asString(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    /** Parser for the flat JSON object FlowHealth sends (strings, numbers, booleans, null). */
    static class FlatJson {
        static Map<String, Object> parse(String s) {
            Map<String, Object> m = new LinkedHashMap<>();
            int[] i = {skip(s, 0)};
            expect(s, i, '{');
            while (true) {
                i[0] = skip(s, i[0]);
                if (s.charAt(i[0]) == '}') {
                    break;
                }
                String key = readString(s, i);
                i[0] = skip(s, i[0]);
                expect(s, i, ':');
                i[0] = skip(s, i[0]);
                m.put(key, readValue(s, i));
                i[0] = skip(s, i[0]);
                if (s.charAt(i[0]) == ',') {
                    i[0]++;
                }
            }
            return m;
        }

        static int skip(String s, int i) {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
            return i;
        }

        static void expect(String s, int[] i, char c) {
            if (s.charAt(i[0]) != c) {
                throw new IllegalArgumentException("expected " + c + " at " + i[0]);
            }
            i[0]++;
        }

        static String readString(String s, int[] i) {
            expect(s, i, '"');
            StringBuilder sb = new StringBuilder();
            while (s.charAt(i[0]) != '"') {
                char c = s.charAt(i[0]++);
                if (c == '\\') {
                    char n = s.charAt(i[0]++);
                    if (n == 'u') {
                        sb.append((char) Integer.parseInt(s.substring(i[0], i[0] + 4), 16));
                        i[0] += 4;
                    } else {
                        sb.append(n == 'n' ? '\n' : n == 't' ? '\t' : n);
                    }
                } else {
                    sb.append(c);
                }
            }
            i[0]++;
            return sb.toString();
        }

        static Object readValue(String s, int[] i) {
            char c = s.charAt(i[0]);
            if (c == '"') {
                return readString(s, i);
            }
            int start = i[0];
            while (i[0] < s.length() && ",}".indexOf(s.charAt(i[0])) < 0) {
                i[0]++;
            }
            String tok = s.substring(start, i[0]).trim();
            switch (tok) {
                case "true": return Boolean.TRUE;
                case "false": return Boolean.FALSE;
                case "null": return null;
                default: return Double.parseDouble(tok);
            }
        }
    }
}
