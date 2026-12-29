# FLOW Guardian

Keeps SL Studio running on the show computer **and checks the show is actually
showing**, then tells James on his phone when it isn't. Written after the
Dec 12 2026 crash: the old watchdog relaunched SL Studio, but output brightness
was 0 and the alley stayed dark unnoticed.

It only monitors and recovers. It never chooses patterns: client pattern
control (LightCode / Open Stage Control) stays a separate tool.

## Pieces

| Piece | Where | Platform |
|---|---|---|
| Heartbeat inside SL Studio | `src/main/java/com/symmetrylabs/slstudio/health/` | Windows + macOS |
| Brightness fix (show never starts at 0) | `LXAutomationRecorder.startPlayback` | Windows + macOS |
| Guardian | `tools/flow_guardian/FlowGuardian.java` | Windows + macOS |
| Launcher | `flow-guardian.bat` (repo root) | Windows |
| Crash details from the Windows Event Log | Guardian | Windows only |

No new software: the Guardian is one Java file run by the JDK SL Studio
already uses (`java FlowGuardian.java`), no build step.

## What it checks (show-ready milestones)

Each is logged with its time after launch:

1. **launched**: `gradlew run --offline` started
2. **process**: the real SL Studio JVM, by pid + start time from the heartbeat
   (falls back to `jps -l` for `com.symmetrylabs.slstudio.SymmetryLauncher`)
3. **project**: a project is loaded (name logged)
4. **frames**: engine frames advancing
5. **automation**: playing, when AutoPlay is on, a recording exists and it is show hours
6. **artnet**: Art-Net packets being sent
7. **lit**: packets carry nonzero levels (only required in show hours)
8. **controller** (extra, not required): the PixLite reports it is receiving
   frames (HTTP API), or, without the API, answers ArtPoll saying it outputs data

Show hours come from SL Studio's Start show / Stop show cues, or `lit.hours`.

A launch that misses any of 2-7 within `ready.timeoutSec` (180 s) is alerted
as **NOT show-ready**, so a bad relaunch never looks like a recovery.

## What it does about problems

| Problem | Action | Alert |
|---|---|---|
| SL Studio exits / crashes | Save hs_err log + Windows Event Log fault, relaunch after 10 s | "crashed, relaunching", then "recovered" or "NOT show-ready" |
| Heartbeat stops (frozen) | Kill SL Studio, relaunch | "froze" |
| 4 exits in 30 min | Wait 5 min between tries | "keeps crashing" |
| Dark during show hours | Set brightness (0 -> show brightness), then press Play | "DARK during show hours" after 90 s |
| Art-Net send errors | - | "Art-Net send errors" |
| PixLite not answering | - | "PixLite not responding" |
| SL sending, PixLite reports 0 fps received for 30 s | - | "PixLite isn't receiving SL Studio's data" |
| PixLite not in live mode (SD playback, test) | - | "PixLite is in ... mode" |
| PixLite's own pixel intensity 0 in show hours | - | "PixLite output intensity is 0" |
| PixLite hot (70 / 85 C), output fuse blown or overcurrent, diagnostic errors | - | matching alert |
| Audio playing but no samples reaching the sound card | - | "Audio stalled" |
| Audio flowing but silent (peak 0) for 30 s | - | "Audio is silent" |
| Show hours, automation playing, its song not playing | - | "Show is playing without its song" |
| Sound card (default name contains "UltraLite") no longer listed | - | "Sound card missing" |
| NUC off, Guardian dead or internet down | - | healthchecks.io alerts (dead-man switch) |
| Disk under 2 GB free | - | "disk almost full" |

Optional extras (off by default): `daily.reportTime=17:30` sends a daily
status push; `log.keepDays=30` deletes the Guardian's own old logs.

Alerts go to Pushover (critical ones at high priority, which sounds even in
quiet hours; set `pushover.emergency=true` to make them repeat until
acknowledged). Fixes send a low-priority "Resolved".

## Setup on the show computer

1. Pushover: install the app, buy it after the trial, create an application at
   pushover.net/apps to get an **app token**; your **user key** is on the
   pushover.net front page.
2. healthchecks.io: free account, add a check with period 5 min, grace 5 min,
   and connect its Pushover integration. Copy the ping URL.
3. Copy `guardian.example.properties` to `guardian.properties` and fill in
   `pushover.token`, `pushover.user`, `healthchecks.url`.
4. Optional: put the normal show brightness (e.g. `0.85`) in
   `flow-show-brightness.txt` in the SL Studio folder (default 1.0).
5. Double-click `flow-guardian-check.bat`: checks the setup and sends a test
   push. Then run `flow-guardian.bat`. The old `flow-watchdog.bat` now just starts it, so
   an existing startup shortcut keeps working. Never run two of them.
6. Open http://localhost:8787/ to see status.

Maintenance: create `GUARDIAN-PAUSED.txt` in the SL Studio folder (Guardian
stops relaunching and alerting), delete it when done.

Daily restart: SL Studio is closed and reopened at 16:30 (`daily.restartTime`, or
`off`) so it is fresh for the show. It is skipped in show hours, while recording,
and while paused. Unsaved project changes are lost, so save before then.

Logs: `tools/flow_guardian/logs/` (guardian-YYYY-MM.log, sl-*.log for each
launch, crashes/ with hs_err and Event Log details).

## PixLite API

The PixLite checks use the documented PixLite Mk3 HTTP API v1.9 (firmware
3.15.0 or newer), following Cameron's LightCode Studio PixLite page on the
dynamic-mapping branch (`LightCode Studio/pattern-browser/custom-module.js`).
Set `pixlite.password` if the controller has a web password. If the firmware
is older, the status page says so and the Guardian falls back to ArtPoll.

Full step-by-step NUC test: `TESTING.md`.

## Testing without lights

`java FakeSL.java good|dark|darkstuck|freeze|crash|noproject` imitates SL
Studio's heartbeat. Point `sl.command` at it (and `sl.dir` at this folder)
to watch each recovery path.

Not yet: proof that sound actually leaves the MOTU (CueMix loopback input),
saved for on-site testing. Nothing here can tell whether the amp or speakers
work; that would need a microphone in the alley.

## Ports (all loopback)

* 7781 UDP: heartbeat SL Studio -> Guardian
* 7782 UDP: commands Guardian -> SL Studio (`brightness 0.8`, `play`)
* 6454 UDP: ArtPoll replies from the PixLite (shared with Art-Net)
* 8787 TCP: status page
