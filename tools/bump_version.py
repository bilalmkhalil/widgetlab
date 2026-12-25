#!/usr/bin/env python3
"""Raise WidgetLab's version and record the release. The rules are in docs/VERSIONING.md.

    python3 tools/bump_version.py patch "Battery label no longer cut off on 2x1"
    python3 tools/bump_version.py minor "New Moon widget" "System widget redrawn"
    python3 tools/bump_version.py patch --helper "Steps no longer resets at midnight"
    python3 tools/bump_version.py minor --dry-run

patch  small fix: nothing new, nothing gone
minor  feature, redesign or major fix (and, while the version starts with 0, a breaking change)
major  something someone relied on is gone or works differently

--helper  the change reaches the widget helper: its drawing, data, permissions or taps. The helper
          then takes the new version too, and WidgetLab asks the user to install it. Without
          the flag the helper stays as it is and nothing is asked.

Every bump also adds one to versionCode. Each message becomes one line in CHANGELOG.md.
"""
import argparse
import datetime
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
PROPS = ROOT / "version.properties"
CHANGELOG = ROOT / "CHANGELOG.md"
HEADER = (
    "# Changelog\n\n"
    "Every release of WidgetLab, newest first. How the version number is chosen: "
    "[docs/VERSIONING.md](docs/VERSIONING.md).\n"
)


def read_props():
    text = PROPS.read_text()
    name = re.search(r"^versionName=(\d+)\.(\d+)\.(\d+)\s*$", text, re.M)
    code = re.search(r"^versionCode=(\d+)\s*$", text, re.M)
    if not name or not code:
        sys.exit(f"{PROPS.name} needs versionName=X.Y.Z and versionCode=N lines")
    return text, tuple(int(n) for n in name.groups()), int(code.group(1))


def bumped(version, kind):
    major, minor, patch = version
    if kind == "major":
        return major + 1, 0, 0
    if kind == "minor":
        return major, minor + 1, 0
    return major, minor, patch + 1


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("kind", choices=["patch", "minor", "major"])
    ap.add_argument("changes", nargs="*", help="one line per change, for the changelog")
    ap.add_argument("--helper", action="store_true", help="the widget helper changes too")
    ap.add_argument("--dry-run", action="store_true", help="show the new version, change nothing")
    ap.add_argument("--yes", action="store_true", help="skip the question before leaving 0.x")
    args = ap.parse_args()

    text, old, code = read_props()
    new = bumped(old, args.kind)
    old_s, new_s = ".".join(map(str, old)), ".".join(map(str, new))
    print(f"{old_s} (code {code})  ->  {new_s} (code {code + 1})")
    if args.dry_run:
        return

    if args.kind == "major" and old[0] == 0 and not args.yes:
        print("This leaves 0.x for 1.0.0, the promise that the app is stable (docs/VERSIONING.md).")
        print("While the version starts with 0, a breaking change is a minor bump.")
        if input("Go to 1.0.0? [y/N] ").strip().lower() != "y":
            sys.exit("Nothing changed.")

    text = re.sub(r"^versionName=.*$", f"versionName={new_s}", text, flags=re.M)
    text = re.sub(r"^versionCode=.*$", f"versionCode={code + 1}", text, flags=re.M)
    if args.helper:
        text = re.sub(r"^helperVersionName=.*$", f"helperVersionName={new_s}", text, flags=re.M)
        text = re.sub(r"^helperVersionCode=.*$", f"helperVersionCode={code + 1}", text, flags=re.M)
    PROPS.write_text(text)

    today = datetime.date.today().isoformat()
    lines = [f"- {c.strip()}" for c in args.changes if c.strip()] or [f"- {args.kind} release"]
    entry = f"## {new_s} ({today})\n\n" + "\n".join(lines) + "\n"
    log = CHANGELOG.read_text() if CHANGELOG.exists() else HEADER
    if log.startswith(HEADER):
        log = HEADER + "\n" + entry + log[len(HEADER):]
    else:
        log = HEADER + "\n" + entry + "\n" + log
    CHANGELOG.write_text(log.rstrip("\n") + "\n")
    print(f"Wrote {PROPS.name} and {CHANGELOG.name}.")


if __name__ == "__main__":
    main()
