#!/usr/bin/env python3
"""
Build the FLOW alley mapping for the "mikey" show.

  python3 tools/flow_mapping/build_mapping.py            # write -flow files + preview only
  python3 tools/flow_mapping/build_mapping.py --install  # also back up + replace the live files

Writes data/mikey-mapping-flow.json, data/mikey-groups-flow.json and
tools/flow_mapping/preview.svg.  --install copies them over
data/mikey-mapping.json and data/mikey-groups.json (backing those up first).
To move to the show computer, copy those two live files.

Coordinates (centimetres), like a map:
  x = across the alley: WEST negative, EAST positive (0 = centreline)
  y = along the alley:  SOUTH end = 0, NORTH positive
  z = height off the ground

Universes (PixLite T8-S Mk3, start universe = output + 1):
  SL slot U1 = DMX bars.  SL slot U(n+1) = Advatek output n.
  The modeling tool needs >= 1 strip per slot, so unused slots get 1 parked pixel.
"""
import json
import math
import os
import shutil
import sys
import time

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
FT = 30.48

# ── Alley ────────────────────────────────────────────────────────────────────
WIDTH = 10 * FT
WEST_X, EAST_X = -WIDTH / 2, WIDTH / 2
HEIGHT = 11 * FT
SOUTH_LEN, HVAC_LEN, NORTH_LEN = 70 * FT, 10 * FT, 60 * FT
Y_HVAC = SOUTH_LEN
Y_NORTH = SOUTH_LEN + HVAC_LEN
Y_END = Y_NORTH + NORTH_LEN

# ── Fixtures ─────────────────────────────────────────────────────────────────
BAR_LEN, BAR_PX = 100.0, 3
BAR_D = BAR_LEN / BAR_PX
STRING_PX, STRING_D = 25, 20.0
SPOT_COUNT = 4            # one pixel each, across the north entrance (site, 2026-12-30)
SPOT_OUTPUT = 13          # PIXLITE 4-1; the only real spots (site, 2026-12-29)
SPOT_Y = Y_END - 25       # just north of the Maumee strings
NORTH, SOUTH = -90.0, 90.0          # az: data runs +y / -y
UNIVERSE_COUNT = 23
PARK = (0.0, 0.0, 0.0)

GROUP_NAMES = ["(empty)", "(empty)", "N W bars", "S E bars",
               "S W bars", "North spots", "Maumee strings", "St Mary + St Joe strings"]


def strip(x, y, z, az, px, d, group, name):
    return dict(x=x, y=y, z=z, az=az, px=px, d=d, group=group, name=name)


BAR_PIXELS_REVERSED = True   # on site: a bar's pixel 1 is at the far end from where the data cable enters


def bar(x, y_in, az, group, name):
    """1 m bar; y_in = end where data enters, az = direction the data chain runs.
    Pixel centres are inset half a pitch from the bar ends."""
    s = 1 if az == NORTH else -1
    y_far = y_in + s * BAR_LEN
    if BAR_PIXELS_REVERSED:
        b = strip(x, y_far - s * BAR_D / 2, HEIGHT, -az, BAR_PX, BAR_D, group, name)
    else:
        b = strip(x, y_in + s * BAR_D / 2, HEIGHT, az, BAR_PX, BAR_D, group, name)
    b["ends"] = (y_in, y_far)
    return b


def bar_ends(b):
    return b["ends"]                       # (data-in end, far end)


def string_run(x, y_start, az, group, name):
    s = 1 if az == NORTH else -1
    run = STRING_PX * STRING_D
    return [strip(x, y_start + s * run * i, HEIGHT, az, STRING_PX, STRING_D, group, f"{name} {i + 1}")
            for i in range(2)]


# ── DMX bars (U1) — layout from site notes; order/addresses to be confirmed ──
n_pitch = (NORTH_LEN - 160) / 7
north_bars = [bar(WEST_X, Y_NORTH + 80 + i * n_pitch, NORTH, 2, f"N W bar {i + 1}") for i in range(7)]

S_PITCH = 200.0
south_east_bars = [bar(EAST_X, Y_HVAC - 80 - k * S_PITCH, SOUTH, 3, f"S E bar {k + 1}") for k in range(7)]
E = [None] + [bar_ends(b) for b in south_east_bars]           # E[k] = (north end, south end)
w_in = [E[4][1],                       # W1 between E4 and E5
        E[5][1],                       # W2 halfway after E5
        E[6][0] - BAR_LEN / 2,         # W3 overlaps back half of E6
        E[7][0] - BAR_LEN / 2]         # W4 overlaps back half of E7
w_in += [w_in[-1] - S_PITCH, w_in[-1] - 2 * S_PITCH]          # W5, W6
south_west_bars = [bar(WEST_X, y, SOUTH, 4, f"S W bar {k + 1}") for k, y in enumerate(w_in)]

# Bar fixture IDs from the site sheet (DMX address = 1 + 12 * (id - 1); 3 RGBW px = 12 ch).
# Each list is in data order (data-in first).
BAR_IDS = {
    "N W": [18, 8, 1, 2, 3, 4, 9],          # south -> north
    "S E": [5, 23, 27, 26, 6, 21, 22],      # north -> south (27, 26 had no data on site)
    "S W": [7, 17, 25, 24, 20, 19],         # north -> south
}
for prefix, bars in (("N W", north_bars), ("S E", south_east_bars), ("S W", south_west_bars)):
    for b, bid in zip(bars, BAR_IDS[prefix]):
        b["bar_id"] = bid
        b["name"] += f" #{bid}"


def u1_bars():
    """U1 is sent in strip order, so put bars in ID order and fill unused IDs with parked 3-px dummies."""
    by_id = {b["bar_id"]: b for b in north_bars + south_east_bars + south_west_bars}
    out = []
    for bid in range(1, max(by_id) + 1):
        out.append(by_id.get(bid) or strip(*PARK, 0.0, BAR_PX, 1.0, None, f"unused bar id {bid}"))
    return out


BARS = u1_bars()

# ── Strings ──────────────────────────────────────────────────────────────────
maumee = string_run(+50.0, bar_ends(north_bars[3])[0], NORTH, 6, "Maumee")      # south side of N bar 4
st_mary = string_run(+50.0, E[4][0] - 0.75 * BAR_LEN, SOUTH, 7, "St Mary")    # 3/4 through E bar 4
st_joe = string_run(-50.0, w_in[0] - 0.5 * BAR_LEN, SOUTH, 7, "St Joe")       # halfway along W bar 1

STRINGS = {7: ("ST JOE", st_joe), 8: ("ST MARY", st_mary), 16: ("MAUMEE", maumee)}


EXTRA_LABELS = ["PIXLITE EXTRA-1", "PIXLITE EXTRA-2", "PIXLITE EXTRA-3", "PIXLITE EXTRA-4", "EXTRA1", "EXTRA2"]


def pixlite(output):
    """Advatek output 1-16 -> the tool's 'PIXLITE receiver-port' name, e.g. 7 -> 'PIXLITE 2-3'."""
    return f"PIXLITE {(output - 1) // 4 + 1}-{(output - 1) % 4 + 1}"


def build():
    counts, rows, labels, groups, info = [], [], [], [], []
    for slot in range(UNIVERSE_COUNT):
        output = slot                                   # U(n+1) = output n
        if slot == 0:
            label, run, kind = "DMX BARS", BARS, "bar"
        elif output in STRINGS:
            name, run = STRINGS[output]
            label, kind = f"{pixlite(output)} {name} STRINGS", "string"
        elif output == SPOT_OUTPUT:
            gap = WIDTH / (SPOT_COUNT + 1)
            run = [strip(WEST_X + gap * (k + 1), SPOT_Y, 0.0, 0.0, 1, 1.0, 5, f"North spot {k + 1}")
                   for k in range(SPOT_COUNT)]
            label, kind = f"{pixlite(output)} NORTH SPOTS", "spot"
        elif output <= 16:                              # nothing connected: one parked pixel
            run = [strip(*PARK, 0.0, 1, 1.0, None, "unused")]
            label, kind = f"{pixlite(output)} UNUSED", "spare"
        else:
            run = [strip(*PARK, 0.0, 1, 1.0, None, "spare")]
            label, kind = EXTRA_LABELS[slot - 17], "spare"
        counts.append(len(run))
        labels.append(label)
        for s in run:
            rows.append([round(s["x"], 1), round(s["y"], 1), round(s["z"], 1), s["az"],
                         0.0, 0.0, float(s["px"]), round(s["d"], 2), 0.0, 0.0])
            groups.append([s["group"] == g for g in range(8)])
            info.append((output, kind, s))
    mapping = dict(stripCounts=counts, strips=rows, universeLabels=labels,
                   universeRgbw=[True] * UNIVERSE_COUNT)
    return mapping, {"membership": groups}, info


def pixels(s):
    a = math.radians(-s["az"])                          # MikeyShow: rotateZ(-az)
    return [(s["x"] + math.cos(a) * s["d"] * i, s["y"] + math.sin(a) * s["d"] * i) for i in range(s["px"])]


def write_svg(info, path):
    # Map view: NORTH UP, EAST RIGHT, WEST LEFT.  Across-alley stretched 2x vs along.
    sa, sx, pad = 0.2, 0.8, 70
    W = WIDTH * sx + 2 * pad + 230
    H = Y_END * sa + 2 * pad

    def P(x, y):
        return pad + (x - WEST_X) * sx, pad + (Y_END - y) * sa

    colors = {"bar": "#2e7d32", "spot": "#9e9e9e"}
    scol = {16: "#4363d8", 8: "#f032e6", 7: "#bfa600"}
    o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W:.0f}" height="{H:.0f}" font-family="Helvetica" '
         f'font-size="10"><rect width="100%" height="100%" fill="#fff"/>']
    for x, lab, anchor, dx in ((WEST_X, "WEST", "end", -8), (EAST_X, "EAST", "start", 8)):
        a, top = P(x, Y_END)
        _, bot = P(x, 0)
        o.append(f'<line x1="{a}" y1="{top}" x2="{a}" y2="{bot}" stroke="#bbb" stroke-width="2"/>')
        o.append(f'<text x="{a + dx}" y="{top + 4}" text-anchor="{anchor}" font-weight="bold" fill="#666">{lab}</text>')
    cx, _ = P(0, 0)
    o.append(f'<text x="{cx}" y="{pad - 30}" text-anchor="middle" font-weight="bold">▲ NORTH entrance</text>')
    o.append(f'<text x="{cx}" y="{H - pad + 40}" text-anchor="middle" font-weight="bold">SOUTH ▼</text>')
    for y, lab in ((Y_HVAC, "HVAC starts"), (Y_NORTH, "North section starts")):
        a, b = P(WEST_X, y)
        c, _ = P(EAST_X, y)
        o.append(f'<line x1="{a - 10}" y1="{b}" x2="{c + 10}" y2="{b}" stroke="#ccc" stroke-dasharray="4 3"/>')
        o.append(f'<text x="{c + 14}" y="{b + 3}" fill="#999">{lab}</text>')
    labelled = set()
    for output, kind, s in info:
        if kind == "spare" or (kind == "bar" and s["group"] is None):
            continue
        c = scol[output] if kind == "string" else colors[kind]
        pts = [P(x, y) for x, y in pixels(s)]
        if len(pts) > 1:
            o.append(f'<polyline points="{" ".join(f"{a:.1f},{b:.1f}" for a, b in pts)}" fill="none" stroke="{c}" stroke-width="2"/>')
        for a, b in pts:
            o.append(f'<circle cx="{a:.1f}" cy="{b:.1f}" r="2.2" fill="{c}"/>')
        a, b = pts[0]
        o.append(f'<circle cx="{a:.1f}" cy="{b:.1f}" r="4" fill="none" stroke="#000"/>')   # data in
        if kind == "bar":
            n = s["name"].split()
            txt = f'{n[0]}{n[1]}{n[3]} {n[4]}'
            off = -10 if s["x"] < 0 else 10
            o.append(f'<text x="{a + off:.1f}" y="{b + 3:.1f}" font-size="9" fill="{c}" text-anchor="{"end" if off < 0 else "start"}">{txt}</text>')
        elif output not in labelled:
            labelled.add(output)
            tag = f"{pixlite(output)} {s['name'].split()[0]}" if kind == "string" else f"{pixlite(output)} spots"
            ty = b + 3 if kind == "string" else b - 7
            tx = a + 8 if kind == "string" else a - 4
            o.append(f'<text x="{tx:.1f}" y="{ty:.1f}" font-size="9" fill="{c}">{tag}</text>')
    lx = pad + WIDTH * sx + 80
    for i, (c, t) in enumerate((("#2e7d32", "DMX bars (U1)"), ("#4363d8", "Maumee, PIXLITE 4-4"), ("#f032e6", "St Mary, PIXLITE 2-4"),
                                ("#bfa600", "St Joe, PIXLITE 2-3"), ("#9e9e9e", "North spots, PIXLITE 4-1"))):
        o.append(f'<rect x="{lx}" y="{pad + i * 16}" width="10" height="10" fill="{c}"/><text x="{lx + 15}" y="{pad + 9 + i * 16}">{t}</text>')
    o.append(f'<text x="{lx}" y="{pad + 96}" fill="#666">○ = pixel 1</text>')
    o.append('</svg>')
    open(path, "w").write("\n".join(o))


def main():
    mapping, groups, info = build()
    out_map = os.path.join(ROOT, "data", "mikey-mapping-flow.json")
    out_grp = os.path.join(ROOT, "data", "mikey-groups-flow.json")
    svg = os.path.join(ROOT, "tools", "flow_mapping", "preview.svg")
    json.dump(mapping, open(out_map, "w"))
    json.dump(groups, open(out_grp, "w"))
    write_svg(info, svg)
    for slot, label in enumerate(mapping["universeLabels"][:17]):
        print(f"  U{slot + 1:<2} {label:<24} {mapping['stripCounts'][slot]} strips")
    print(f"{len(mapping['strips'])} strips -> {os.path.relpath(out_map, ROOT)}; preview -> {os.path.relpath(svg, ROOT)}")
    if "--install" in sys.argv:
        stamp = time.strftime("%Y%m%d-%H%M%S")
        for live, new in (("mikey-mapping.json", out_map), ("mikey-groups.json", out_grp)):
            p = os.path.join(ROOT, "data", live)
            if os.path.exists(p):
                shutil.copy2(p, f"{p}.{stamp}.bak")
            shutil.copy2(new, p)
            print(f"installed data/{live} (backup .{stamp}.bak)")


if __name__ == "__main__":
    main()
