# WidgetLab

Android home-screen widgets with **real live blur** — the ColorOS launcher's own, not a blurred
screenshot of your wallpaper.

<p align="center">
  <img src="docs/screenshots/home-demo.webp" width="300"><br>
  <sub>The blur tracking the wallpaper as the page scrolls, while the dial and the processor graph
  keep updating · <a href="docs/screenshots/home-demo.mp4">full-quality video</a></sub>
</p>

| | | |
|:--:|:--:|:--:|
| <img src="docs/screenshots/home-screen.webp" width="250"> | <img src="docs/screenshots/app-gallery.webp" width="250"> | <img src="docs/screenshots/moon-sizes.webp" width="250"> |
| Four widgets and a folder, all wearing the same glass | Browsing the widgets in the app | One design, a different layout at each size |

That scroll is the part a screenshot cannot show and a fake cannot do. A blurred snapshot of the
wallpaper is correct in exactly one position; move the page and it slides out of register. Here the
glass stays locked to what is behind it, because the launcher is doing the blurring. Compare any
widget against the folder beside it: same blur, same frost, same hairline edge, same code.

Every other widget app fakes the glass look: it reads the wallpaper, blurs the bitmap itself, and
draws that behind the content. It falls apart the moment the wallpaper scrolls, the page changes
or the system dims it, because the blur is a photograph of a moment. WidgetLab gets the launcher
to do the blurring, the same way it blurs a folder — so the widget blurs what is actually behind
it, live, and moves with the wallpaper.

Status: personal project, v0.1.0, built and tuned against one phone. See
[What it runs on](#what-it-runs-on).

---

## Why does it pretend to be OPPO's search app?

Because that is the only way in, and it is worth knowing before you read the manifest and assume
the worst.

The ColorOS launcher will only blur behind a widget whose provider is on a built-in allow-list.
That list holds exactly one entry:

```
com.heytap.quicksearchbox.ui.appwidgets.DesktopSearchWidgetProvider
```

The check (`CustomLauncherAppWidgetHostView.isNeedBlurWidgetClass`) compares the **class name**
only. So WidgetLab declares its widget receiver under that class name, in a matching Java package
inside its own APK, and tags a view `OplusBlurBg` for the launcher to find. The launcher then
draws its real folder material on that view: live blur, frost and the hairline outline.

The `applicationId` is `com.heytap.quicksearchbox` for a second reason — it is what makes the
launcher round the blur at the folder's corner radius rather than the widget's.

**Two apps, one file.** ColorOS takes any app by that name for its own search app: it draws the
search icon over the app's own and leaves it out of recent apps. So the name is worn by a helper
with no icon and no screens, which draws the widgets, reads their data and holds the permissions.
WidgetLab itself is an ordinary app, `com.widgetlab.app`, with the catalog and the settings. The
helper's APK is packed inside WidgetLab's, and WidgetLab asks to install it the first time it opens.

**What this costs.** The same identity is on the launcher's widget-optimisation *disable* list, so
these widgets cannot be stacked, and no name appears under them on the home screen
(`WidgetAlignUtils.shouldShowWidgetName` gates both). Blur and caption are mutually exclusive.

**What to watch out for.** It takes over the package name `com.heytap.quicksearchbox`. On the
Reno 15 this was built against, that name is free — ColorOS 17 ships its search app as
`com.oppo.quicksearchbox` — which is why it installs cleanly. On a ROM that does ship the HeyTap
name, expect the install to fail or to collide. Check before you install:

```bash
adb shell pm list packages | grep quicksearchbox
```

If that prints `com.heytap.quicksearchbox`, and you have not had WidgetLab before, this build is not
for your device.

No hidden APIs are called, nothing is rooted or patched, and no OPPO code is bundled. The whole
trick is a class name and a view tag. Everything above was established by reading a dump of the
launcher on the author's own device; those binaries are deliberately not in this repository.

## Widgets

| Widget | What it shows |
| --- | --- |
| **System** | Heat or processor, memory, storage and battery as four wedges on one dial — angle is the category, radius is the reading |
| **Cores** | How hard every CPU core is working, as a live line of the last few minutes |
| **Moon phase** | Tonight's moon at its real phase, the next full or new moon, and a day ruler |
| **Battery** | Charge level in a battery cell, with charging time and temperature |
| **Memory** | How busy memory is, in a word and a row of ticks |
| **Storage** | Free space, and how full the phone is, on a capacity bar |
| **Today** | How far through the day you are, as the sun crossing the sky |
| **Rain and hours** | The next twelve hours: temperature as a line, chance of rain as bars, and when it starts or stops |
| **Countdown** | Days to a date you choose, one lit tick for each |
| **Next up** | The next calendar event, how long until it, and the rest of the day |
| **Data usage** | Mobile data this month, and where it is heading |
| **Network speed** | Download and upload over the last minute |
| **World clock** | Up to four cities, each under its own sky |
| **Steps** | Today's steps and the week, each day filling up to your goal |
| **Toggles** | Wi-Fi, Bluetooth, sound and flashlight buttons |
| **Month** | Every day of the month as a dot: gone, today, still to come |
| **Phone** | Your phone at a glance: name, system, chip, memory, screen and uptime |

Each one is a single design with its own layout for 2×2 and for 4×2, not one layout scaled up and
down. You drag between the two on the Home screen.

The System dial is a polar-area chart rather than a pie: the four readings share no whole, so
each quarter gets an equal slice of the circle and the radius carries the value. Dotted rings mark
25, 50 and 75 per cent. The wedge colours are derived from the accent and deliberately steer clear
of amber and yellow, which on a dial already read as "watch out".


## Looks

One setting, applied to every widget:

- **Live Blur** — the launcher's folder material, blurring your wallpaper live. Pick the glass:
  Clear, Frosted, Smoked, or the launcher's own Folder recipe.
- **Dynamic Color** — colour taken from the current wallpaper, following the system between dark
  and light.
- **Solid** — pure black in dark mode, pure white in light.

## How it works

Widgets are not `RemoteViews` trees. Each design is a small declarative document — rows, columns,
text, icons, bars and graphics — that a renderer draws to a bitmap, which is then handed to the
launcher in a single `ImageView`. That buys layout freedom `RemoteViews` will not give you:
arbitrary drawing, real typography, and one description that answers at seven size classes.

```
engine/model/     Design, Element, SizeClass — the document and its vocabulary
engine/model/     Presets.kt — the seventeen designs
engine/render/    WidgetRenderer — measure, then draw to a Canvas
engine/render/    GlassMaterial — the launcher's own glass numbers
engine/render/    BoardPainter — the eight widgets drawn as one piece
engine/data/      Battery, memory, storage, CPU, moon maths
widget/           AppWidget plumbing, live updates, blur target
ui/               The app itself, in Compose
```

Graphics are drawn, not composed: `BATTERY`, `SUN_ARC`, `DOT_GRID`, `SEGMENTS`, `TICKS`, `MOON`,
`MOON_STAGE`, `DAY_RULER`, `CORE_BARS`, `LINE_CHART`, `DIAL`.

Under Live Blur the content is coloured against what the blur will look like, so text stays legible
over whatever the wallpaper is doing. Under the other looks a light and a dark bitmap are both
built, and the layout picks the one matching the system.

## Install

A signed APK is attached to each [release](https://github.com/bilalmkhalil/widgetlab/releases).
Read the package-name warning above first — it is the one thing that can go wrong on install.

It is signed with a personal key, not a Play Store one, so Android will want you to allow
installation from wherever you downloaded it. On its first run WidgetLab asks the same once for
itself, to install its helper. Uninstalling it means removing both, under Settings → Apps.

## Build

```bash
./gradlew :app:assembleStudioDebug
```

```bash
adb install -r app/build/outputs/apk/studio/debug/app-studio-debug.apk
```

That builds the helper too and packs it in. `app/src/studio` is WidgetLab, `app/src/helper` is the
helper, and `app/src/main` is what both draw with. Both must be signed with the same key.

For a signed release build, put a `keystore.properties` in the repo root pointing at your own
keystore (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); without one the release build
still assembles, just unsigned. Both that file and `*.jks` are gitignored.

AGP 9.4.1, Kotlin 2.4.20, Compose 1.13, `compileSdk` 37.2, `minSdk` 31, `targetSdk` 36 for
WidgetLab and 28 for the helper. The low target is deliberate: Android lets only apps built for Android 9 or older switch Wi-Fi without
asking, and Android 12 or older for Bluetooth, which is what the Toggles widget does. Raising it breaks
both buttons.

WidgetLab itself asks only to install the helper. The helper's permissions: network and Wi-Fi state, foreground service (for live updates) and
boot-completed. These are asked for only on the page of the widget that needs them: approximate
location (Today, Rain and hours), calendar (Next up), physical activity (Steps), usage access (Data
usage), and Bluetooth and Do Not Disturb access (Toggles). The approximate location goes to
Open-Meteo for the weather; nothing else leaves the phone.

## Versions

What changed in each release is in [CHANGELOG.md](CHANGELOG.md). How the version number goes up
(patch for small fixes, minor for features, redesigns and major fixes, major for breaking changes)
is in [docs/VERSIONING.md](docs/VERSIONING.md). Bump it with:

```bash
python3 tools/bump_version.py minor "What changed, one line per change"
```

## What it runs on

Built, measured and tuned on an **OPPO Reno 15 (CPH2825), ColorOS 17**, 1256×2760 at density 3.5.

The blur path is ColorOS-only by construction. On any other launcher the widgets still work and
still look like themselves — you get Dynamic Color or Solid instead of live blur.

Grid geometry is the part most likely to be wrong elsewhere. The launcher reports widget sizes that
do not match the box it actually draws, so the app predicts that box from the grid; those numbers
were measured on this phone, one size at a time. Other ColorOS devices may need them re-measured.
If a widget's content sits off-centre or its blur extends past its edges, that is this.

## Feedback

Issues and observations welcome, especially from other ColorOS devices — tell me the phone, the
ColorOS version, and what the widget looked like against what you expected. Screenshots help more
than descriptions.

## Notes

Moon surface imagery is NASA's and is credited in the widget. The glass numbers are the ColorOS
launcher's own values, read off the device, and are used to make a widget sit next to a folder as
the same kind of object — no OPPO code is included or redistributed here.
