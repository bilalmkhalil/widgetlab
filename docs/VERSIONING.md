# Versioning

WidgetLab's version is `MAJOR.MINOR.PATCH`, for example `0.2.0`. It lives in
[`version.properties`](../version.properties) at the root of the repository, and
`app/build.gradle.kts` reads it from there. Change it with the script, never by hand:

```bash
python3 tools/bump_version.py minor "Live Blur settings preview with a real wallpaper"
```

The script raises the right number, resets the ones after it, adds one to `versionCode`, and writes
the release into [`CHANGELOG.md`](../CHANGELOG.md). Run it with `--dry-run` to see what it would do.

## Which number goes up

Pick the biggest kind of change in the release. Only one number goes up per release.

| Kind of change | Examples | Bump | `0.1.3` becomes |
|---|---|---|---|
| **Small fix** | Text cut off, a gap or radius a few dp off, a colour, a typo, a preview not matching the Home screen | `patch` | `0.1.4` |
| **Major fix** | A widget that stopped updating, wrong figures, a crash, blur bleeding past the edges, a fix that changes what you see on every widget | `minor` | `0.2.0` |
| **Feature or change** | A new widget, size, look or material, a redesign of a widget or screen, new settings, different update timing | `minor` | `0.2.0` |
| **Breaking change** | A widget or size taken away, saved settings that no longer carry over, a new permission the app can't work without, a change of package name | `major` | `1.0.0` |

How to decide:

- **Patch** means nothing new and nothing gone. Someone who never noticed the bug would not notice the
  release.
- **Minor** means someone would notice: something new, something redrawn, or something that was
  broken now works. A fix this big is announced like a feature, so it goes up like one.
- **Major** means something someone relied on is gone or works differently, and they have to do
  something about it, such as placing a widget again, choosing a setting again or granting a
  permission.

### While the version starts with 0

The app is still taking shape, so a breaking change bumps `minor`, not `major`. `0.x` already says
"things can still change". The first `major` bump, to `1.0.0`, is a deliberate choice that the app
is finished enough to promise stability. Make it with `python3 tools/bump_version.py major`. The
script will ask you to confirm that step.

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

## The changelog

Each release in `CHANGELOG.md` gets a heading with its version and date. Each line of the message
you pass becomes one line under that heading. Write them for the person using the app: what they
will see, not which file changed.

## When a widget is added or redrawn

The launcher's Add pop-up shows a picture stored in the helper, one per widget and size. Remake them
with `tools/gen_pin_pictures.py` (its first lines say how), then bump with `--helper`.
