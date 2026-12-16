# FLOW Guardian: NUC test sheet (about 30 minutes)

Do these in order. Each step says what you should see.

## 1. Install (5 min)

1. In the SL Studio folder: `git fetch <path>\flow-guardian.bundle flow-guardian:flow-guardian`
   then `git checkout flow-guardian` (or pull the pushed branch).
2. Copy `tools\flow_guardian\guardian.example.properties` to `guardian.properties`
   and fill in `pushover.token`, `pushover.user`, `healthchecks.url`, and
   `pixlite.password` if the PixLite has one. If SL Studio has no Start/Stop
   show cues, set `lit.hours` (e.g. `17:00-23:00`).
3. Optional: `flow-show-brightness.txt` in the SL Studio folder with the normal
   show brightness (e.g. `0.85`). Default 1.0.
4. Close the old watchdog window and SL Studio.

## 2. Self-check (1 min)

Double-click `flow-guardian-check.bat`. Every line should be `[ OK ]` or
`[info]`, and **a test push arrives on your phone**. Fix any `[FAIL]` first.
The PixLite line shows its mode, fps received, intensity and temperature
(if it says firmware too old, the Guardian uses the basic Art-Net check).

## 3. Normal start (5 min)

Run `flow-guardian.bat`, open http://localhost:8787/.
Within ~2-3 minutes (first build is slower) every milestone turns green:
launched, process, project, frames, automation, artnet, lit, controller.
Header shows **FLOW: OK**. Outside show hours "lit" and "automation" say
"not required" and that's correct.
Check the status page lists your MOTU under audio devices; if its name
doesn't contain "UltraLite", set `audio.device` to part of the real name.

## 4. Failure drills (15 min, do in show hours or set `lit.hours` to now)

| Drill | Do this | Expect |
|---|---|---|
| Dark brightness (the Dec 12 bug) | Set output brightness to 0 in SL Studio | Within ~30 s the Guardian sets it back; log says "recover"; no push unless it stays dark 90 s |
| Crash | Task Manager: end the `java.exe` running SL Studio | Push "crashed, relaunching", relaunch after 10 s, then push "Flow recovered" |
| PixLite unplugged | Pull the PixLite's network cable for 1-2 min | Push "PixLite not responding" (and "isn't receiving data" if the API works); "Resolved" when plugged back |
| Audio | Stop the song while the show automation plays | Push "Show is playing without its song" after ~20 s |
| Maintenance | Create `GUARDIAN-PAUSED.txt` in the SL Studio folder, close SL Studio | Status PAUSED, no relaunch, no push. Delete the file: SL Studio starts again |
| Dead-man | Close the Guardian window | healthchecks.io alerts you after its grace period (~10 min) |

## 5. Leave it running

Startup shortcut: the existing `flow-watchdog.bat` shortcut now starts the
Guardian. Never run two Guardians (the self-check warns if one is running).

Send Claude `tools\flow_guardian\logs\guardian-*.log` and any
`logs\crashes\*` files after the test.
