#!/usr/bin/env python3
"""Builds the design canvas's boards from the app's own drawing.

  build_boards.py SVG_DIR OUT_DIR

SVG_DIR is files/svg, as the debug build's BoardSvgReceiver writes it. Every tile on a board is
the SVG the app drew, so the canvas cannot say one thing and the phone another. Send the files
in OUT_DIR to the canvas after any change to the boards.
"""
import sys
from pathlib import Path

WALL = "/_blob/9a9def328e5cda6eda4a9990d7cd210e"
H = 1460
TILE = {"dark": "background: #000000", "light": "background: #FFFFFF",
        "blur": "backdrop-filter: blur(18px) saturate(1.25); -webkit-backdrop-filter: blur(18px) saturate(1.25); background: rgba(16,34,60,0.30)"}
SHADOW = {"blur": "inset 0 0 0 1px rgba(255,255,255,0.20)"}

# file, id, title, intro, card, the 2x2 row (state, mode, caption)
BOARDS = [
    ("HoursWidget", "hours", "Rain and hours",
     "The next twelve hours. The line is the temperature, and each bar is an hour’s chance of rain: the taller and brighter it is, the likelier the rain. The words say when it starts and when it stops.",
     ["In the app", "Open-Meteo, as the Today widget", "Updates with the weather"],
     [(0, "dark", "2 × 2 dark"), (0, "light", "2 × 2 light"), (1, "dark", "A dry day"), (2, "dark", "Before access is allowed")]),
    ("CountdownWidget", "countdown", "Countdown",
     "The days to a date you choose. Every tick on the ring is a day; the lit ones are still to come, and one goes out each night. The 4 × 2 has room for the two dates after it.",
     ["In the app", "A name and a date you type in the app", "No permission"],
     [(0, "dark", "2 × 2 dark"), (0, "light", "2 × 2 light"), (3, "dark", "The last day counts in hours"), (1, "dark", "The day itself")]),
    ("NextUpWidget", "next_up", "Next up",
     "Your next event and how long you have. Below it is the rest of the day: the next event in blue, the others in grey, and a line for now. Empty space is free time.",
     ["In the app", "Calendar permission (read only)", "Events stay on the phone"],
     [(0, "dark", "2 × 2 dark"), (0, "light", "2 × 2 light"), (1, "dark", "During an event"), (2, "dark", "Nothing left today")]),
    ("DataWidget", "data_usage", "Data usage",
     "Mobile data used this month. The line climbs through the month, the dots carry it on to the last day at your usual rate, and the dashed line is your limit.",
     ["In the app", "Usage access, switched on in Settings", "You set the limit and the reset day"],
     [(0, "dark", "2 × 2 dark"), (0, "light", "2 × 2 light"), (1, "dark", "Heading over the limit"), (2, "dark", "No limit set")]),
    ("SpeedWidget", "net_speed", "Network speed",
     "What the connection is doing right now. Download rises above the middle and upload hangs below it. The line always runs edge to edge: flat until readings come in, then moving with them.",
     ["In the app", "Android’s own traffic counters", "Every second, like Cores"],
     [(0, "dark", "2 × 2 dark"), (0, "light", "2 × 2 light"), (4, "dark", "The first readings"), (5, "dark", "Offline")]),
    ("StepsWidget", "steps", "Steps",
     "Today’s steps and the week behind them. Each column is a day filling up to your goal, today in full blue, with a tick once a day gets there.",
     ["In the app", "Physical activity permission", "The phone’s own step sensor"],
     [(0, "dark", "2 × 2 dark"), (0, "light", "2 × 2 light"), (1, "dark", "Goal met"), (2, "dark", "The first day")]),
    ("WorldClockWidget", "world_clock", "World clock",
     "Each city under its own sky, in the Today widget’s colours: orange morning, blue day, navy night. The sun or moon sits where it is along that city’s day or night.",
     ["In the app", "Cities you pick in the app", "Every minute, on the minute"],
     [(0, "dark", "2 × 2, two cities"), (1, "dark", "2 × 2, four cities")]),
]


def captioned(t, cap):
    return f'<div style="display: flex; flex-direction: column; gap: 10px">\n{t}\n<div style="font-size: 14px; color: #5C5C66">{cap}</div>\n</div>' if cap else t


def row(tiles):
    return '<div style="display: flex; gap: 32px; align-items: flex-start">\n' + "\n".join(tiles) + "\n</div>"


def wall(tiles):
    return ('<div class="nwWall" style="box-sizing: border-box; width: 1312px; height: 360px; border-radius: 36px; background-color: #1E4F7A; display: flex; align-items: center; justify-content: center; gap: 32px">\n'
            + "\n".join(tiles) + "\n</div>")


def sec(title, note, body):
    return (f'<section style="display: flex; flex-direction: column; gap: 18px">\n<div style="display: flex; align-items: baseline; gap: 16px">\n'
            f'<h2 style="margin: 0; font-size: 22px; font-weight: 600">{title}</h2>\n<span style="font-size: 15px; color: #5C5C66">{note}</span>\n</div>\n{body}\n</section>\n')


def page(name, height, body, css="", logic="  renderVals() { return {}; }"):
    return f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>{name} widget</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;600&amp;family=Roboto:wght@400;600&amp;display=swap" rel="stylesheet">
<style>
body{{margin:0}}
a{{color:#141416}}a:hover{{color:#5C5C66}}
{css}.nwWall{{background-image:url({WALL});background-repeat:no-repeat;background-size:cover;background-position:50% 62%}}
</style>
</helmet>
<div style="position: relative; width: 1440px; height: {height}px; box-sizing: border-box; padding: 64px; background: #F4F4F6; font-family: Inter, system-ui, sans-serif; color: #141416; display: flex; flex-direction: column; gap: 36px">

{body}
</div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":1440,"height":{height}}}}}'>
class Component extends DCLogic {{
{logic}
}}
</script>
</body>
</html>
'''


KEYS = [("wifi", "Wi-Fi", 2), ("bt", "Bluetooth", 2), ("sound", "Sound", 3), ("torch", "Flashlight", 2)]
HOW = [("Wi-Fi", "Switches at once", "On or off with one tap. No pop-up and no question."),
       ("Bluetooth", "Switches at once", "On or off with one tap. Needs the Nearby devices permission, once."),
       ("Sound", "Switches at once", "Ring, vibrate, silent. Silent needs Do Not Disturb access, once."),
       ("Flashlight", "Switches at once", "On or off with one tap. No permission.")]


def toggles(src: Path) -> str:
    '''The Toggles board. It can be tapped: each quarter of a tile is a window on the app's own
    drawing of that switch in the state it is in.'''
    height = 1660
    symbols = {}

    def tile(mode, size, named=False, cap=""):
        first = 3 if named else 0
        w = 0.0
        for v in range(3):
            svg = (src / f"toggles_{first + v}_{mode}_{size}.svg").read_text()
            w = float(svg.split('width="', 1)[1].split('"', 1)[0])
            body = svg.split(">", 1)[1].rsplit("</svg>", 1)[0]
            symbols[f"tg-{first + v}-{mode}-{size}"] = body
        qw, qh = w / 2, 144
        quarters = ""
        for i, (key, label, n) in enumerate(KEYS):
            x, y = (i % 2) * qw, (i // 2) * qh
            art = "".join(
                f'<svg width="{qw:.2f}" height="{qh}" viewBox="{x:.2f} {y} {qw:.2f} {qh}" style="position: absolute; left: 0; top: 0; display: {{{{{key}{v}}}}}" font-family="Roboto, sans-serif" aria-hidden="true"><use href="#tg-{first + v}-{mode}-{size}"></use></svg>'
                for v in range(n))
            quarters += f'<button type="button" class="tg" onClick="{{{{{key}Tap}}}}" aria-label="{{{{{key}Aria}}}}" style="left: {x:.2f}px; top: {y}px; width: {qw:.2f}px; height: {qh}px">{art}</button>\n'
        t = (f'<div style="position: relative; flex: 0 0 auto; width: {w}px; height: 288px; border-radius: 48px; overflow: hidden; '
             f'{TILE[mode]}; box-shadow: {SHADOW.get(mode, "0 6px 20px rgba(20,20,22,0.10)")}">\n{quarters}</div>')
        return captioned(t, cap)

    def trio(mode):
        return row([tile(mode, "4x2", cap="4 × 2"), tile(mode, "2x2", cap="2 × 2"), tile(mode, "2x2", True, "2 × 2 with names")])

    how = "\n".join(f'<div style="display: flex; flex-direction: column; gap: 6px"><div style="font-size: 16px; font-weight: 600">{a}</div><div style="font-size: 14px; font-weight: 600; color: #1A62D6">{b}</div><div style="font-size: 14px; line-height: 1.5; color: #5C5C66">{c}</div></div>' for a, b, c in HOW)
    body = "\n".join([
        sec("Live Blur", "white when on, clear glass when off", wall([tile("blur", "4x2"), tile("blur", "2x2")])),
        sec("Dark", "blue when on, grey when off; the circle never changes shape", trio("dark")),
        sec("Light", "the same in light mode", trio("light")),
        sec("What a tap does", "one tap, on or off; holding a widget opens the launcher’s own resize menu, so a hold does nothing here",
            f'<div style="display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 24px; width: 1312px">\n{how}\n</div>'),
    ])
    head = '''<header style="display: flex; flex-direction: column; gap: 8px; max-width: 800px">
<h1 style="margin: 0; font-size: 40px; font-weight: 600; letter-spacing: -0.8px">Toggles widget</h1>
<p style="margin: 0; font-size: 17px; line-height: 1.5; color: #5C5C66">Wi-Fi, Bluetooth, sound and the flashlight, as four circles. Quiet when off, filled with colour when on. Tap any circle to try it.</p>
</header>'''
    art = '<svg width="0" height="0" style="position: absolute" aria-hidden="true">' + "".join(f'<g id="{k}">{v}</g>' for k, v in symbols.items()) + "</svg>"
    css = ".tg{position:absolute;display:block;box-sizing:border-box;margin:0;padding:0;border:0;background:none;cursor:pointer}\n.tg:focus-visible{outline:3px solid #8FBBFF;outline-offset:-6px;border-radius:44px}\n"
    return page("Toggles", height, art + "\n" + head + "\n\n" + body, css, '''  constructor(props) {
    super(props);
    this.state = { wifi: 1, bt: 1, sound: 0, torch: 0 };
  }
  renderVals() {
    const names = { wifi: ['Wi-Fi', 'off', 'on'], bt: ['Bluetooth', 'off', 'on'], sound: ['Sound', 'ring', 'vibrate', 'silent'], torch: ['Flashlight', 'off', 'on'] };
    const out = {};
    for (const k of Object.keys(names)) {
      const n = names[k].length - 1;
      for (let v = 0; v < n; v++) out[k + v] = this.state[k] === v ? 'block' : 'none';
      out[k + 'Aria'] = names[k][0] + ', ' + names[k][this.state[k] + 1];
      out[k + 'Tap'] = () => this.setState((s) => ({ [k]: (s[k] + 1) % n }));
    }
    return out;
  }''')


def clocks(src: Path) -> str:
    '''City clock, Clock and Weather clock on one board, in every style.'''
    def tile(id_, mode, size, cap=""):
        svg = (src / f"{id_}_0_{mode}_{size}.svg").read_text()
        w = svg.split('width="', 1)[1].split('"', 1)[0]
        return captioned(f'<div style="position: relative; flex: 0 0 auto; width: {w}px; height: 288px; border-radius: 48px; overflow: hidden; '
                         f'{TILE[mode]}; box-shadow: {SHADOW.get(mode, "0 6px 20px rgba(20,20,22,0.10)")}">\n{svg}\n</div>', cap)

    def rows(*r):
        return '<div style="display: flex; flex-direction: column; gap: 24px">\n' + "\n".join(r) + "\n</div>"

    head = '''<header style="display: flex; flex-direction: column; gap: 8px; max-width: 800px">
<h1 style="margin: 0; font-size: 40px; font-weight: 600; letter-spacing: -0.8px">Clock widgets in the app</h1>
<p style="margin: 0; font-size: 17px; line-height: 1.5; color: #5C5C66">Three widgets after ColorOS 17’s own clocks. On the Home screen Android turns the hands, seconds too, so they move by themselves.</p>
</header>'''
    body = "\n".join([
        head,
        sec("City clock", "one dial on the 2 × 2, four on the 4 × 2; of several, those where it is night are dark",
            row([tile("city_clock", "dark", "4x2", "4 × 2 dark"), tile("city_clock", "dark", "2x2", "2 × 2 dark"), tile("city_clock", "light", "2x2", "2 × 2 light")])),
        sec("Clock", "five styles, chosen on its page", rows(
            row([tile("clock_weather", "dark", "4x2", "Weather"), tile("clock_marks", "dark", "2x2", "Marks"), tile("clock_roman", "dark", "2x2", "Roman")]),
            row([tile("clock_weather", "light", "4x2", "Weather, light"), tile("clock_digits", "light", "2x2", "Digits"), tile("clock_alarm", "light", "2x2", "Alarm: the next one and how long until it")]))),
        sec("Weather clock", "three styles; Sky takes its colours from the weather, by day and by night", rows(
            row([tile("weather_clock", "light", "4x2", "Plain, light"), tile("weather_clock", "dark", "2x2", "Plain, dark"), tile("weather_clock_sky", "dark", "2x2", "Sky")]),
            row([tile("weather_clock_two", "dark", "4x2", "Two cities"), tile("weather_clock_two", "dark", "2x2", "Two cities, dark"), tile("weather_clock_two", "light", "2x2", "Two cities, light")]))),
        sec("Live Blur", "in white, with the second hand blue; only the widget itself has a lit edge", rows(
            wall([tile("city_clock", "blur", "4x2"), tile("weather_clock_two", "blur", "2x2"), tile("weather_clock_sky", "blur", "2x2")]),
            wall([tile("weather_clock", "blur", "4x2"), tile("clock_weather", "blur", "2x2"), tile("clock_alarm", "blur", "2x2")]))),
    ])
    return page("Clock widgets", CLOCKS_H, body)


CLOCKS_H = 2960


def main(src: Path, out: Path):
    out.mkdir(parents=True, exist_ok=True)

    def tile(id_, state, mode, size, cap=""):
        svg = (src / f"{id_}_{state}_{mode}_{size}.svg").read_text()
        w = svg.split('width="', 1)[1].split('"', 1)[0]
        return captioned(f'<div style="position: relative; flex: 0 0 auto; width: {w}px; height: 288px; border-radius: 48px; overflow: hidden; '
                         f'{TILE[mode]}; box-shadow: {SHADOW.get(mode, "0 6px 20px rgba(20,20,22,0.10)")}">\n{svg}\n</div>', cap)

    for file, id_, name, intro, card, squares in BOARDS:
        wide = ([tile(id_, 0, "dark", "4x2", "4 × 2"), tile(id_, 1, "dark", "4x2", "4 × 2, five hours earlier")] if id_ == "world_clock"
                else [tile(id_, 0, "dark", "4x2", "4 × 2 dark"), tile(id_, 0, "light", "4x2", "4 × 2 light")])
        lines = "\n".join(f'<div style="margin-top: 4px; font-size: 15px; color: #5C5C66">{x}</div>' for x in card[1:])
        head = f'''<header style="display: flex; align-items: flex-start; justify-content: space-between; gap: 40px">
<div style="display: flex; flex-direction: column; gap: 8px; max-width: 800px">
<h1 style="margin: 0; font-size: 40px; font-weight: 600; letter-spacing: -0.8px">{name} widget</h1>
<p style="margin: 0; font-size: 17px; line-height: 1.5; color: #5C5C66">{intro}</p>
</div>
<div style="flex: 0 0 auto; border-radius: 16px; background: #FFFFFF; padding: 16px 20px; box-shadow: 0 6px 20px rgba(20,20,22,0.08)">
<div style="font-size: 15px; font-weight: 600">{card[0]}</div>
{lines}
</div>
</header>
'''
        body = "\n".join([head, sec("Four by two", "the full drawing", row(wide)),
                          sec("Two by two", "the same facts, laid out for the smaller tile", row([tile(id_, s, m, "2x2", c) for s, m, c in squares])),
                          sec("Live Blur", "on the wallpaper, drawn all in white", wall([tile(id_, 0, "blur", "4x2"), tile(id_, 0, "blur", "2x2")]))])
        (out / f"{file}.dc.html").write_text(page(name, H, body))
    (out / "TogglesWidget.dc.html").write_text(toggles(src))
    (out / "ClockWidgets.dc.html").write_text(clocks(src))
    print("built", len(BOARDS) + 2, "boards")


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]))
