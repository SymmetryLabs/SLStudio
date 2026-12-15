# Pattern Browser — LED pattern gallery for Open Stage Control

An Open Stage Control (O-S-C) **custom module** that serves a small video
gallery in a `frame` widget. Clicking a pattern tile sends one OSC message
(e.g. `/GoPattern/AskewPlanes/`) via O-S-C's `send()` (UDP). Clicking previews
the video; nothing is sent until you click.

## Requirements & install

- **Open Stage Control 1.31.1**, e.g. the app at
  `/Users/Cameron/Downloads/open-stage-control-darwin-x64 3/open-stage-control.app`
- **Not compatible with O-S-C 1.6.1** (e.g. `/Applications/open-stage-control.app`):
  the old version has no `nativeRequire`, `stop`, `unload` or auto-reload for
  custom modules — this module will not load there.
- **No npm dependencies, nothing to install.** Everything is plain Node built-ins
  plus the globals O-S-C injects into the custom-module sandbox.

## Files

| File | Purpose |
|---|---|
| `custom-module.js` | Backend: HTTP server for the gallery + `/api/select-pattern` → `send()` |
| `config.json` | `http` listen address, `osc` destination, host/origin allow-lists |
| `patterns.json` | Pattern list: id, name, video path, OSC address + typed args |
| `public/` | Gallery frontend (`index.html`, `styles.css`, `app.js`) — no build step |
| `public/pixlite.html` / `pixlite.js` / `pixlite.css` | PixLite Mk3 status monitor page |
| `pixlite.json` | Saved PixLite device list (auto-created; IPs + password hashes) |
| `public/previews/` | Put preview videos here |
| `example-session.json` | Session with a single `frame` widget pointed at the gallery |
| `tests/` | `test.js` (unit), `integration.js` (real-app test), `frame-screenshot.png` |

## Adding patterns

Tap **+ Add** next to "Patterns" in the gallery sidebar. Set the pattern's
Label/Name — the OSC address is derived from it automatically: the label
reduced to letters and digits, e.g. "Sunburst" sends `/GoPattern/Sunburst/`.
Picking a preview video (mp4/webm/mov/m4v, max 256 MB) is optional — the
pattern works without one and the upload can happen later: select the pattern
and use the **Add video** / **Change video** button in the stage area. Videos
are stored in `public/previews/` and patterns are appended to `patterns.json`,
so they survive restarts.

You can also edit `patterns.json` by hand; entries are validated at load and
bad ones are skipped with an error in the launcher console.

## Preview video

Put the pattern preview at:

```
/Users/Cameron/Desktop/ProgrammingStuff/LightCode Studio/pattern-browser/public/previews/AskewPlanes.mp4
```

The file is **not included** in this project. Until it exists, the tile and the
main stage show "Preview video missing: expected previews/AskewPlanes.mp4" —
selecting the pattern still works.

## Configuration

`config.json`:

```json
{
  "http": { "host": "127.0.0.1", "port": 3000 },
  "allowedHosts": [],
  "allowedOrigins": [],
  "osc": { "host": "", "port": null }
}
```

- **`osc.host` / `osc.port`**: destination of the OSC messages (your LED
  controller / software). **You must fill these in** — until then
  `/api/select-pattern` answers `503 osc_not_configured` and nothing is sent.
- `http.host`/`http.port`: where the gallery is served (default `127.0.0.1:3000`).

`patterns.json` — `args` is a list of **typed** OSC arguments. `"args": []`
sends just the address. Bare JSON numbers are rejected on purpose: O-S-C would
turn them into floats, so use typed objects:

```json
"osc": {
  "address": "/GoPattern/AskewPlanes/",
  "args": [
    {"type": "i", "value": 1},
    {"type": "f", "value": 0.5},
    {"type": "s", "value": "text"},
    {"type": "T"}
  ]
}
```

Types: `i` (int32), `f` (float), `d` (double), `s` (string), `T`/`F`/`N`/`I`
(no value). A pattern with invalid args is skipped at load (error in the
launcher console).

## Running it

In the O-S-C **launcher** window:

- **load**: `/Users/Cameron/Desktop/ProgrammingStuff/LightCode Studio/pattern-browser/example-session.json`
- **custom-module**: `/Users/Cameron/Desktop/ProgrammingStuff/LightCode Studio/pattern-browser/custom-module.js`
- leave **send**, **port** (8080) etc. as you like — the gallery talks over its
  own HTTP port (3000), not the O-S-C port.

Click **Start**. The session loads one full-window `frame` widget whose URL is

```
#{ 'http://' + globals.url.split(':')[0] + ':3000/' }
```

i.e. it opens the gallery on **whatever host you used to reach O-S-C** — this is
what makes it work from remote machines on the LAN too. If you only ever use it
on this Mac, you can replace the value with the literal `http://127.0.0.1:3000/`.

Save the launcher config with **Cmd+S** (it becomes the default) or load it back
later from the launcher. Do not enable **use-ssl**: the frame is plain HTTP and
an `https://` O-S-C page would block it as mixed content.

`config.json` / `patterns.json` are read at server start and on module reload.
To apply edits: **Stop + Start** in the launcher, or just save
`custom-module.js` — O-S-C watches that file and auto-reloads the module
(`unload` → `reload`).

## Using from other devices (LAN)

- Set `"http": {"host": "0.0.0.0", "port": 3000}` so the gallery listens on all
  interfaces.
- Open O-S-C from the remote device as `http://<your-mac>:8080` — the frame URL
  auto-derives the host via `globals.url`, so it will fetch the gallery from
  `<your-mac>:3000` automatically.
- If you reach the Mac by hostname (e.g. `mymac.local`), add it to
  `"allowedHosts"`: `["mymac.local"]`. Literal IPs are always allowed.
- Remote/browser clients work because the gallery is a plain web page;
  `localhost`/`127.0.0.1` refers to *each client device*, which is why the
  frame URL uses the O-S-C host rather than `127.0.0.1`.
- **Trusted networks only**: there is no authentication. Do not port-forward
  these ports to the internet.

## PixLite status monitor

The **PixLite** page (linked from the gallery's top bar, or `/pixlite.html`)
monitors live Advatek PixLite Mk3 controllers over their documented HTTP API
v1.9 (firmware v3.15.0+).

- Click **+ Connect**, enter the controller's IP address (e.g. `192.168.1.50`)
  and — only if you set one on the controller — its password. The server probes
  the device (`GET /ver`), reads its constants, then polls status and
  statistics every 2 seconds.
- The page shows temperature (with min/max), per-bank supply voltages,
  per-output current/voltage/watts and fuse state, input/output frame rates,
  overruns, diagnostic errors, operating mode, brightness, SD card usage and
  device info. Blown fuses, overcurrent shutdowns, high current and high
  temperature raise alerts and flip the health pill to Warning/Fault.
- Multiple controllers can be connected at once — switch between them with the
  chips in the top bar. **Remove** stops monitoring and forgets the device.
- Devices persist in `pixlite.json` (the password is stored only as the
  SHA-256 hash the API itself uses for authentication, never in plaintext).
- If a controller drops off the network, the last data stays visible with a
  red "Connection lost" banner until it returns. If authentication fails,
  remove the device and re-add it with the correct password.
- Unsupported or unreachable devices are rejected with an explanatory message;
  non-PixLite answers ("not a PixLite controller", old firmware) are likewise
  refused. A4-S/E4-S/E16-S/T8-S Mk3 models are supported.

## Adding a pattern

1. Drop the preview video into `public/previews/` (mp4/webm; png/jpg also work
   for `thumb` stills).
2. Add an entry to `patterns.json`:

```json
{
  "id": "MyPattern",
  "name": "My Pattern",
  "video": "/previews/MyPattern.mp4",
  "thumb": "/previews/MyPattern.jpg",
  "osc": { "address": "/GoPattern/MyPattern/", "args": [] }
}
```

`thumb` is optional (defaults to `video`). `id`: letters/digits/`_`/`-` only.
3. Stop + Start the launcher, or save `custom-module.js` to trigger reload.

## Behavior notes

- First tile is previewed on load; status reads *"Preview only - no OSC sent"*.
  Nothing — page load, refresh, health polling — ever sends OSC.
- Click → preview + `POST /api/select-pattern` → `send(osc.host, osc.port,
  address, ...args)`. Status becomes *"OSC sent (HH:MM:SS) - delivery not
  acknowledged"* — UDP has no delivery confirmation, and O-S-C's `send()`
  never reports failure for UDP, so treat this as "handed to the OSC stack".
- While a request is in flight, further clicks are ignored. Clicking the
  already-selected tile resends once.
- The gallery never claims a pattern is "active" — there is no feedback path.

## Troubleshooting

- **"HTTP port 3000 is already in use"** in the launcher console: change
  `http.port` in `config.json` *and* the `:3000` in the frame value in
  `example-session.json` (or free the port).
- **No video**: check the file name matches `video` exactly (case-sensitive) and
  it really is under `public/previews/`. The UI tells you the expected path.
- **"OSC not configured" red dot**: set `osc.host`/`osc.port` and restart.
- **"Click to play preview" button**: the browser blocked autoplay; the button
  only calls `video.play()` — it never sends OSC.
- **Embedding fails / blank frame**: if you enabled `use-ssl` in O-S-C, the
  `https` page blocks the `http` frame as mixed content — turn SSL off.
- **Missing OSC at destination**: `send()` is fire-and-forget UDP — verify
  `osc.host`/`osc.port`, firewalls, and that the receiver is actually listening.
- **First GUI launch on macOS**: the app is quarantined, so Gatekeeper runs it
  via *App Translocation*. It still works (verified) — but move the app out of
  Downloads or strip `com.apple.quarantine` if you want stable paths.

## Tests

```
node tests/test.js          # unit tests (module in a vm sandbox, mock send())
node tests/integration.js   # spawns the real 1.31.1 binary, parses real OSC packets
```

Both copy the project to a temp dir first — they never touch your real config,
patterns or previews. The integration test needs the 1.31.1 app path above.

## TEST REPORT

Ran on this machine (macOS, arm64 host running the x86_64 build under Rosetta,
Electron 36):

- `node tests/test.js` — **49 passed, 0 failed.** Covers: static serving &
  MIME types, 9 path-traversal/secret-file variants all 404/403,
  `/api/patterns` shape with no OSC info leaked, `videoAvailable` false→true,
  range requests (206 incl. suffix & open-ended, 416, HEAD), zero `send()`
  from any GET/refresh, exactly-one `send()` per POST with
  `('127.0.0.1', port, '/GoPattern/AskewPlanes/')`, resend on repeat POST,
  404/400/413/405/415/403 (Origin & Host) error paths, typed args i/f/s/T
  pass-through, bad-arg pattern rejected at load, `503 osc_not_configured`
  with zero sends, 5× stop/init port cycles, unload→init, and EADDRINUSE
  logged (not thrown).
- `node tests/integration.js` — **17 passed, 0 failed.** Two real headless
  runs of the shipped 1.31.1 binary (`--no-gui --port --osc-port
  --custom-module --load`), with a real UDP socket as destination: exact
  address bytes `/GoPattern/AskewPlanes/`, correct typetags (`",i"` for
  `[{"type":"i","value":1}]`, empty for `[]`), one packet per POST, none on
  GET, two on two POSTs, and the module's HTTP port freed after kill.
- GUI run: the app launched with the example session and a full-screen
  screenshot was captured at `tests/frame-screenshot.png` (the gallery server
  was confirmed up during capture; pixel-check shows a dark full-screen window
  consistent with the UI — please eyeball the PNG for final confirmation).
  Gatekeeper ran it via App Translocation; `xattr` changes were **not** needed.
- **Two bugs found in `custom-module.js` and fixed:** (1) `start()` right after
  `stop()` could hit EADDRINUSE because `server.close()` is async — it now
  waits for the `'close'` event before rebinding; (2) the 413 path called
  `req.destroy()` before the response flushed and could truncate it — the
  request is now destroyed on response `'finish'`.
- **Not testable here / left to you:** real `AskewPlanes.mp4` (drop it into
  `public/previews/`), the real OSC destination (`osc.host`, `osc.port` in
  `config.json`), whether the controller wants `args` (edit `patterns.json`;
  `[{"type":"i","value":1}]` was verified on the wire), and LAN/hostname use
  (`allowedHosts`). The screenshot is the only GUI evidence — widget-level
  interaction inside the frame was not automated.
