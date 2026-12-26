# Versioning

WidgetLab's version is `MAJOR.MINOR.FEATURE`, for example `0.7.4`, with a fourth number once that
version has had fixes: `0.7.4.1`. It lives in [`version.properties`](../version.properties) at the
root of the repository, and `app/build.gradle.kts` reads it from there. Change it with the script,
never by hand:

```bash
python3 tools/bump_version.py feature "WidgetLab looks for its own updates"
```

The script raises the right number, resets the ones after it, adds one to `versionCode`, and writes
the release into [`CHANGELOG.md`](../CHANGELOG.md). Run it with `--dry-run` to see what it would do.

## Which number goes up

| Kind of change | Examples | Bump | Adds | `0.7.4.2` becomes |
|---|---|---|---|---|
| **Feature** | A new widget, size, look or setting, a redesign, different update timing | `feature` | 0.0.1 | `0.7.5` |
| **Fix or bug** | A crash, wrong figures, text cut off, a gap or colour that is off, a typo | `fix` | 0.0.0.1 | `0.7.4.3` |

Only one number goes up per release. A release with both a feature and fixes is a feature.

`minor` (to `0.8.0`) and `major` (to `1.0.0`) never follow from the kind of change. They are the
owner's call, for a release meant as a milestone; `1.0.0` is the promise that the app is stable,
and the script asks before going there.

This holds from 0.7.4 on. Before it, features raised the second number and fixes the third.

## versionCode

Android uses `versionCode`, not the name, to tell which build is newer. It goes up by one on
every bump, whatever the kind, and never goes down. A phone refuses to install a build whose code
is lower than the one installed, so a lowered code means uninstalling first, and that loses the
saved settings and placed widgets.

## The helper's version

The widget helper packed inside WidgetLab has its own `helperVersionName` and `helperVersionCode`.
WidgetLab compares the code with the helper on the phone and asks to install the packed one when it
is newer, so it goes up only when something in the helper changes: the drawing, the data, the
permissions or the taps. That is most of `app/src/main` and all of `app/src/helper`. Add `--helper`
to the bump then; without it the helper keeps its version and nothing is asked.

## Putting out a release

WidgetLab finds its own updates in this repository's GitHub releases, so a release reaches everyone
who has 0.7.4 or later. The app looks at the latest one, every hour and when it is opened,
and offers it when all of this is true:

1. **The tag is the version**: `v0.7.5` for `versionName=0.7.5`. Bump with the script first; the app
   compares this number with its own.
2. **It is a full release**, not a draft and not marked as a pre-release. Mark one as a pre-release
   to put it up without offering it to anyone.
3. **One `.apk` is attached**, built from that version. Until it is there, nothing is offered.
   Attach it before publishing: 0.7.4 announces a release without its file, and then has nothing to
   install. Its `versionCode` must be higher than the last one's.
4. **It is signed with the same key as the one before.** Android refuses an update signed with
   another key, and the app says so instead of installing it. Keep a copy of the keystore: without
   it no one's app can be updated again. A plain debug or
   Gradle release build does not carry the proof below, so use the script.

Build the file to attach with `python3 tools/make_release.py`; it ends up in `build/release/`. The
script signs WidgetLab and the helper inside it with the release key, together with the proof that
this key takes over from the debug key. That is what lets a phone with a debug build take the
release as an ordinary update.

While WidgetLab is closed it is the helper that looks for updates (`widget/ReleaseWatch`), as
ColorOS freezes WidgetLab; WidgetLab sends the notification.

Add `--check-every 1` for a build that looks every minute, to try the notification out. The release
after it must be bumped with `--helper`: the helper keeps the timing it was built with until a newer
helper replaces it.

The first part of the release's text is shown in the pop-up (12 lines at most), so start with what
is new.

The About film (`about_hero*`) is not ours to share. It is kept out of git and only goes into debug
builds (`app/src/studioDebug`); the script stops if it finds it in a release.

## The changelog

`CHANGELOG.md` has the releases that are on GitHub, each with the day it was published, and on top
the one being worked on. A version that was bumped but never released has no heading: the next bump
moves its lines into the new version. `tools/make_release.py` sets the new release's date to the day
it is built.

Each line of the message
you pass becomes one line under that heading. Write them for the person using the app: what they
will see, not which file changed. The app carries this file: What's new shows the current
version's lines once after an update, and Changelog in About shows every version's (both in
`ui/WhatsNewSheet`). So what is written here is what people read on their phone.

Begin a change with its name in bold: `- **Six Battery styles.** Ribbon, Skyline and four more.` The
app shows the name as a heading over the rest. To put a picture on it, add one under the same name to
`pictureOf` in `ui/WhatsNewPictures`. The Changelog page shows it too, for good.

The README's changelog section holds the latest release and the four before it. The script fills it
in from `CHANGELOG.md` on every bump, and `tools/make_release.py` does it again before it builds, so
edit `CHANGELOG.md` only.

## When a widget is added or redrawn

The launcher's Add pop-up shows a picture stored in the helper, one per widget and size. Remake them
with `tools/gen_pin_pictures.py` (its first lines say how), then bump with `--helper`.
