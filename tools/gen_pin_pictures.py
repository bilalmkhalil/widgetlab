#!/usr/bin/env python3
"""What the launcher's "Add to Home screen" pop-up shows for each widget and size.

The pop-up can only show the picture and size a widget is declared with, so the helper declares
one of each per widget and size, and switches to the right one before asking (WidgetUpdater.requestPin).
Run this when a widget is added or its drawing changes:

    1. run the helper's debug build and send it .debug.PinPictureReceiver, which fills files/pins
    2. python3 tools/gen_pin_pictures.py <that pins folder>

Writes res/drawable[-night]-nodpi/pin_*.webp and res/xml/pin_*.xml, and the list of them between
the "pin pictures" marks in the helper's manifest. Everything else it leaves alone, and it says so
if there are files left over from a widget that is gone.
"""
import pathlib
import re
import sys
from concurrent.futures import ThreadPoolExecutor

from PIL import Image

HELPER = pathlib.Path(__file__).resolve().parent.parent / "app/src/helper"
RES = HELPER / "res"
MARK = re.compile(r"(<!-- pin pictures: .*?-->\n)(.*?)([ \t]*<!-- /pin pictures -->)", re.S)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    pins = pathlib.Path(sys.argv[1])
    found = sorted(p.name[: -len(".light.png")] for p in pins.glob("*.light.png"))
    if not found or (pins / "done.txt").read_text() != "ok":
        sys.exit(f"{pins} holds no finished set of pictures")

    info = (RES / "xml/widget_frosted_info.xml").read_text()
    info = info[info.index("<appwidget-provider"):]
    manifest = HELPER / "AndroidManifest.xml"
    text = manifest.read_text()
    if not MARK.search(text):
        sys.exit("the helper's manifest has no pin pictures marks")

    tags, wrote, jobs = [], set(), []
    for key in found:  # battery_zones.2
        design, cols = key.rsplit(".", 1)
        name = f"pin_{design}_{cols}"
        for mode, folder in (("light", "drawable-nodpi"), ("dark", "drawable-night-nodpi")):
            out = RES / folder / f"{name}.webp"
            jobs.append((pins / f"{key}.{mode}.png", out))
            wrote.add(out)
        xml = info.replace('targetCellWidth="2"', f'targetCellWidth="{cols}"')
        xml = xml.replace("@drawable/widget_preview_image", f"@drawable/{name}")
        out = RES / "xml" / f"{name}.xml"
        out.write_text('<?xml version="1.0" encoding="utf-8"?>\n<!-- Written by tools/gen_pin_pictures.py from widget_frosted_info.xml. -->\n' + xml)
        wrote.add(out)
        tags.append(f'            <meta-data android:name="pin.{key}" android:resource="@xml/{name}" />\n')

    with ThreadPoolExecutor(4) as pool:
        list(pool.map(lambda j: Image.open(j[0]).save(j[1], quality=88), jobs))
    manifest.write_text(MARK.sub(lambda m: m[1] + "".join(tags) + m[3], text))
    print(f"{len(found)} pictures, {sum(p.stat().st_size for p in wrote) // 1024} KB")
    for p in sorted(set(RES.glob("*/pin_*")) - wrote):
        print("left over:", p.relative_to(HELPER))


if __name__ == "__main__":
    main()
