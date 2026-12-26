#!/usr/bin/env python3
"""Build the APK to attach to a GitHub release, into build/release/.

    python3 tools/make_release.py
    python3 tools/make_release.py --check-every 1     looks for updates every minute, for a test

Gradle builds and signs WidgetLab with the helper packed inside it. This signs both again with the
release key plus its "lineage": the proof, made with both keys, that the release key takes over from
this computer's debug key. Android then lets the release replace a debug build and keep its data.
The proof is made once and kept next to the release keystore. See docs/VERSIONING.md.
"""
import argparse
import os
import pathlib
import shutil
import subprocess
import sys
import zipfile

from bump_version import date_latest, released, sync_readme

ROOT = pathlib.Path(__file__).resolve().parent.parent
BUILT = ROOT / "app/build/outputs/apk/studio/release/app-studio-release.apk"
OUT = ROOT / "build/release"
DEBUG_KEY = pathlib.Path.home() / ".android/debug.keystore"


def props(path):
    if not path.exists():
        sys.exit(f"{path.name} is missing")
    lines = (line.split("=", 1) for line in path.read_text().splitlines() if "=" in line and not line.startswith("#"))
    return {k.strip(): v.strip() for k, v in lines}


def tools():
    home = os.environ.get("ANDROID_HOME") or pathlib.Path.home() / "Android/Sdk"
    versions = sorted((pathlib.Path(home) / "build-tools").iterdir(), key=lambda p: [int(n) for n in p.name.split("-")[0].split(".")])
    return versions[-1]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--check-every", type=int, metavar="MIN", help="minutes between update checks (default 60)")
    ap.add_argument("--no-build", action="store_true", help="sign what Gradle built last")
    ap.add_argument("--keep-helper", action="store_true", help="leave the signed helper beside it as well")
    args = ap.parse_args()

    version = props(ROOT / "version.properties")["versionName"]
    if f"## {version} (" not in (ROOT / "CHANGELOG.md").read_text():
        print(f"Note: CHANGELOG.md has no entry for {version}")
    # The date people read is the day it goes out, not the day the work began.
    elif released(version) is False and date_latest(version):
        print(f"CHANGELOG.md now has today's date for {version}; commit it with the release")
    if sync_readme():
        print("README.md now has the latest changelog; commit it with the release")
    key = props(ROOT / "keystore.properties")
    store = (ROOT / "app" / key["storeFile"]).resolve()  # absolute paths stay as they are
    lineage = store.with_name("widgetlab-lineage.bin")
    bt = tools()
    # Passwords go through the environment, so they show in no process list.
    env = {**os.environ, "WL_KS": key["storePassword"], "WL_KEY": key["keyPassword"], "WL_DEBUG": "android"}
    run = lambda *a: subprocess.run([str(x) for x in a], check=True, env=env, cwd=ROOT)
    release_key = ["--ks", store, "--ks-key-alias", key["keyAlias"], "--ks-pass", "env:WL_KS", "--key-pass", "env:WL_KEY"]
    debug_key = ["--ks", DEBUG_KEY, "--ks-key-alias", "androiddebugkey", "--ks-pass", "env:WL_DEBUG", "--key-pass", "env:WL_DEBUG"]

    if not args.no_build:
        every = [f"-PupdateEvery={args.check_every}"] if args.check_every else []
        run("./gradlew", "--offline", "-q", ":app:assembleStudioRelease", *every, *os.environ.get("GRADLE_ARGS", "").split())
    if not lineage.exists():
        run(bt / "apksigner", "rotate", "--out", lineage, "--old-signer", *debug_key, "--new-signer", *release_key)

    def sign(apk):
        # From Android 9 on (28), so every phone sees the release key as the app's own; only the
        # third signature scheme can carry the proof, and minSdk is past the older ones.
        run(bt / "apksigner", "sign", "--lineage", lineage, "--rotation-min-sdk-version", "28",
            "--v1-signing-enabled", "false", "--v2-signing-enabled", "false", "--v4-signing-enabled", "false",
            *debug_key, "--next-signer", *release_key, apk)

    shutil.rmtree(OUT, ignore_errors=True)
    OUT.mkdir(parents=True)
    helper, loose, done = OUT / "helper.apk", OUT / "loose.apk", OUT / f"widgetlab-{version}.apk"
    with zipfile.ZipFile(BUILT) as src, zipfile.ZipFile(loose, "w") as dst:
        for item in src.infolist():
            data = src.read(item)
            if b"ftyp" in data[4:12]:
                sys.exit(f"{item.filename} is a film; a release must not hold the ColorOS one")
            if item.filename == "assets/helper.apk":
                helper.write_bytes(data)
                sign(helper)
                data = helper.read_bytes()
            dst.writestr(item, data, compress_type=item.compress_type)
    run(bt / "zipalign", "-P", "16", "-f", "4", loose, done)
    sign(done)
    loose.unlink()
    if not args.keep_helper:
        helper.unlink()
    run(bt / "apksigner", "verify", "--min-sdk-version", "31", done)
    print(f"{done.relative_to(ROOT)}  {done.stat().st_size / 1e6:.0f} MB, WidgetLab {version}"
          + (f", checks every {args.check_every} min" if args.check_every else ""))


if __name__ == "__main__":
    main()
