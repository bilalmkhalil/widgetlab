"""Generates the launcher icon, an adaptive icon (run from the project root):

    python3 tools/gen_app_icon.py

The design ("Add"): a tall accent tile with the crescent moon, a solid tile, and an empty dashed
slot with a plus, on a plain background. The launcher cuts the background to whatever icon
shape it is set to (squircle, circle, ...), so the shape follows the launcher; the tiles sit in
the middle 52 of the 108 dp canvas, inside the 66 dp circle every shape keeps.

Tiles have smooth corners like the launcher's folders: the curve eases in instead of switching
from straight to a circle. 60% of the turn is eased (like Figma's corner smoothing 0.6), and the
bend rises and falls smoothly instead of jumping, so there is no kink anywhere.

Writes
  res/drawable/ic_launcher_background.xml  the background colour
  res/drawable/ic_launcher_foreground.xml  the tiles (colours from res/values*/ic_launcher_colors.xml)
  res/drawable/ic_launcher_monochrome.xml  one colour, for themed icons
  res/values/ic_launcher_colors.xml, res/values-night/ic_launcher_colors.xml
The same paths are used for the design canvas (see svg_parts()).
"""
import math
import os

SMOOTH = 0.6
ACCENT = "#C2183C"
# Design units: a 100 x 100 box, tiles between 18 and 82 (as on the canvas).
TALL = (18, 18, 29, 64, 9)
SOLID = (53, 18, 29, 29, 9)
SLOT = (54.5, 54.5, 26, 26, 8)  # stroke centre line
MOON = (32.5, 50, 9.5)           # lit disc; cover disc offset (+r*0.48, -r*0.38), radius 0.9 r
PLUS = (67.5, 67.5, 6)           # centre, half length

# Icon canvas: 108 dp; the 64-unit design scaled to 52 dp, centred.
SCALE = 52 / 64
SHIFT = 54 - 50 * SCALE


def f(v):
    s = f"{v:.3f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def _unit_corner(s=SMOOTH, pieces=6, steps=4000):
    """One corner with radius 1, in local terms: it starts on an edge heading along it (u) and
    turns toward the next edge (v). Its bend (curvature) eases up from 0 to 1 with a smoothstep,
    holds on a circular arc, then eases back down, so it never jumps or overshoots (Figma's
    smoothing overshoots by about 50% where its curve meets the arc). `s` is the share of each
    half's 45 degree turn done while easing, as in Figma's corner smoothing.
    Returns (extent, cubics): how far the corner reaches along each edge, and ((c1, c2, end), ...)."""
    ramp = s * math.pi / 2          # length of the ease (its mean bend is 1/2, so it turns s * 45 deg)
    half = ramp + (1 - s) * math.pi / 4

    def bend(t):
        if t >= ramp:
            return 1.0
        x = t / ramp
        return x * x * (3 - 2 * x)

    ds = half / steps
    u = v = th = 0.0
    trace = [(u, v, th)]
    for i in range(steps):
        th1 = th + bend((i + 0.5) * ds) * ds
        u += math.cos((th + th1) / 2) * ds
        v += math.sin((th + th1) / 2) * ds
        th = th1
        trace.append((u, v, th))
    extent = u + v  # the half ends on the corner's bisector
    first = [trace[round(k * steps / pieces)] for k in range(pieces + 1)]
    second = [(extent - pv, extent - pu, math.pi / 2 - pt) for pu, pv, pt in reversed(first)]
    knots = first + second[1:]
    seg = half / pieces / 3
    cubics = []
    for (u0, v0, t0), (u1, v1, t1) in zip(knots, knots[1:]):
        cubics.append(((u0 + seg * math.cos(t0), v0 + seg * math.sin(t0)),
                       (u1 - seg * math.cos(t1), v1 - seg * math.sin(t1)), (u1, v1)))
    return extent, cubics


_UNIT = _unit_corner()


def corner_extent(r, w, h):
    """(radius used, how far each corner reaches along its edges) on a w x h box."""
    r = min(r, min(w, h) / 2 / _UNIT[0])
    return r, r * _UNIT[0]


def _corners(x, y, w, h, r):
    """For each corner, clockwise from the top right: (start point, cubics in absolute terms)."""
    r, p = corner_extent(r, w, h)
    frames = [((x + w - p, y), (1, 0), (0, 1)), ((x + w, y + h - p), (0, 1), (-1, 0)),
              ((x + p, y + h), (-1, 0), (0, -1)), ((x, y + p), (0, -1), (1, 0))]
    out = []
    for (sx, sy), du, dv in frames:
        def at(q):
            return (sx + (du[0] * q[0] + dv[0] * q[1]) * r, sy + (du[1] * q[0] + dv[1] * q[1]) * r)
        out.append(((sx, sy), [tuple(at(q) for q in c) for c in _UNIT[1]]))
    return out


def smooth_rect(x, y, w, h, r):
    """SVG / VectorDrawable path of a rounded rectangle with smooth corners."""
    parts = []
    for i, ((sx, sy), cubics) in enumerate(_corners(x, y, w, h, r)):
        parts.append(f"{'M' if i == 0 else 'L'}{f(sx)},{f(sy)}")
        parts += [f"C{f(c1[0])},{f(c1[1])} {f(c2[0])},{f(c2[1])} {f(e[0])},{f(e[1])}" for c1, c2, e in cubics]
    return " ".join(parts) + " Z"


def smooth_rect_points(x, y, w, h, r, n=8):
    """Dense points along the same outline (clockwise from the top edge), for the dashes."""
    pts = []
    for (sx, sy), cubics in _corners(x, y, w, h, r):
        pts.append((sx, sy))
        p0 = (sx, sy)
        for p1, p2, p3 in cubics:
            for i in range(1, n + 1):
                t = i / n
                mt = 1 - t
                pts.append((mt ** 3 * p0[0] + 3 * mt * mt * t * p1[0] + 3 * mt * t * t * p2[0] + t ** 3 * p3[0],
                            mt ** 3 * p0[1] + 3 * mt * mt * t * p1[1] + 3 * mt * t * t * p2[1] + t ** 3 * p3[1]))
            p0 = p3
    pts.append(pts[0])
    return pts


def dashes(x, y, w, h, r, dash=5.0, gap=4.0):
    """Open paths, one per dash, along the smooth outline."""
    pts = smooth_rect_points(x, y, w, h, r)
    segs, cur, run, on = [], [pts[0]], 0.0, True
    for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
        L = math.hypot(x1 - x0, y1 - y0)
        pos = 0.0
        while L - pos > 1e-9:
            left = (dash if on else gap) - run
            step = min(left, L - pos)
            pos += step
            run += step
            t = pos / L
            pt = (x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)
            if on:
                cur.append(pt)
            if run >= (dash if on else gap) - 1e-9:
                if on:
                    segs.append(cur)
                on, run, cur = not on, 0.0, [pt]
    if on and len(cur) > 1:
        segs.append(cur)
    return " ".join("M" + " L".join(f"{f(px)},{f(py)}" for px, py in s) for s in segs)


def circle(cx, cy, r):
    return (f"M{f(cx - r)},{f(cy)} a{f(r)},{f(r)} 0 1 1 {f(2 * r)},0 "
            f"a{f(r)},{f(r)} 0 1 1 {f(-2 * r)},0 Z")


def crescent_path():
    """The lit part of the moon (lit disc minus cover disc) as one closed path."""
    cx, cy, r = MOON
    ox, oy, rc = cx + r * 0.48, cy - r * 0.38, r * 0.9
    dx, dy = ox - cx, oy - cy
    dist = math.hypot(dx, dy)
    # Intersection points of the two circles.
    aa = (r * r - rc * rc + dist * dist) / (2 * dist)
    hh = math.sqrt(r * r - aa * aa)
    mx, my = cx + aa * dx / dist, cy + aa * dy / dist
    p1 = (mx + hh * dy / dist, my - hh * dx / dist)
    p2 = (mx - hh * dy / dist, my + hh * dx / dist)
    # Outer arc on the lit circle (the long way, away from the cover), inner on the cover.
    return (f"M{f(p1[0])},{f(p1[1])} A{f(r)},{f(r)} 0 1 0 {f(p2[0])},{f(p2[1])} "
            f"A{f(rc)},{f(rc)} 0 0 1 {f(p1[0])},{f(p1[1])} Z")


def plus_path():
    cx, cy, hl = PLUS
    return f"M{f(cx)},{f(cy - hl)} V{f(cy + hl)} M{f(cx - hl)},{f(cy)} H{f(cx + hl)}"


def svg_parts():
    """Paths in design units (100 x 100) for the canvas."""
    return dict(tall=smooth_rect(*TALL), solid=smooth_rect(*SOLID), crescent=crescent_path(),
                slot=dashes(*SLOT), plus=plus_path())


def foreground():
    P = svg_parts()
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/gen_app_icon.py: the "Add" icon's tiles, centred in the 66 dp safe zone. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <group android:scaleX="{f(SCALE)}" android:scaleY="{f(SCALE)}" android:translateX="{f(SHIFT)}" android:translateY="{f(SHIFT)}">
        <path android:fillColor="@color/ic_launcher_accent" android:pathData="{P['tall']}" />
        <path android:fillColor="#FFFFFFFF" android:pathData="{P['crescent']}" />
        <path android:fillColor="@color/ic_launcher_tile" android:pathData="{P['solid']}" />
        <path android:strokeColor="@color/ic_launcher_slot" android:strokeWidth="2.4" android:strokeLineCap="round" android:pathData="{P['slot']}" />
        <path android:strokeColor="@color/ic_launcher_accent" android:strokeWidth="3" android:strokeLineCap="round" android:pathData="{P['plus']}" />
    </group>
</vector>
'''


def monochrome():
    P = svg_parts()
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/gen_app_icon.py: one colour, for themed icons (the launcher tints it). -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <group android:scaleX="{f(SCALE)}" android:scaleY="{f(SCALE)}" android:translateX="{f(SHIFT)}" android:translateY="{f(SHIFT)}">
        <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd" android:pathData="{P['tall']} {P['crescent']}" />
        <path android:fillColor="#FFFFFFFF" android:pathData="{P['solid']}" />
        <path android:strokeColor="#99FFFFFF" android:strokeWidth="2.4" android:strokeLineCap="round" android:pathData="{P['slot']}" />
        <path android:strokeColor="#FFFFFFFF" android:strokeWidth="3" android:strokeLineCap="round" android:pathData="{P['plus']}" />
    </group>
</vector>
'''


BACKGROUND = '''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/gen_app_icon.py: the plain background the launcher cuts to its icon shape. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="@color/ic_launcher_bg" android:pathData="M0,0h108v108h-108z" />
</vector>
'''


def colors(dark):
    bg, tile, slot = ("#FF16161A", "#FFFFFFFF", "#80FFFFFF") if dark else ("#FFFFFFFF", "#FF141416", "#80141416")
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/gen_app_icon.py: launcher icon colours, {"dark" if dark else "light"} mode. -->
<resources>
    <color name="ic_launcher_bg">{bg}</color>
    <color name="ic_launcher_tile">{tile}</color>
    <color name="ic_launcher_slot">{slot}</color>
    <color name="ic_launcher_accent">#FF{ACCENT[1:]}</color>
</resources>
'''


if __name__ == "__main__":
    res = os.path.join("app", "src", "main", "res")
    os.makedirs(os.path.join(res, "values-night"), exist_ok=True)
    out = {
        os.path.join(res, "drawable", "ic_launcher_background.xml"): BACKGROUND,
        os.path.join(res, "drawable", "ic_launcher_foreground.xml"): foreground(),
        os.path.join(res, "drawable", "ic_launcher_monochrome.xml"): monochrome(),
        os.path.join(res, "values", "ic_launcher_colors.xml"): colors(False),
        os.path.join(res, "values-night", "ic_launcher_colors.xml"): colors(True),
    }
    for path, text in out.items():
        with open(path, "w") as fh:
            fh.write(text)
    print("wrote", len(out), "files")
