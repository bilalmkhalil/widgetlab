# WidgetLab

Android home-screen widgets with **real live blur** — the ColorOS launcher's own, not a blurred
screenshot of your wallpaper.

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

**What this costs.** The same identity is on the launcher's widget-optimisation *disable* list, so
these widgets cannot be stacked, and no name appears under them on the home screen
(`WidgetAlignUtils.shouldShowWidgetName` gates both). Blur and caption are mutually exclusive.

**What to watch out for.** It takes over the package name `com.heytap.quicksearchbox`. On a ROM
that ships HeyTap's own search app under that name, expect a conflict. It installed cleanly on the
Reno 15 this was built against, but that is one device.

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
| **Month** | Every day of the month as a dot: gone, today, still to come |
| **Phone** | Your phone at a glance: name, system, chip, memory, screen and uptime |

Each one is a single design that carries a different layout at every size, from 2×1 up to 4×4 —
not one layout scaled up and down. A 2×1 System widget is a figure and a bar; the 4×4 is the full
dial with curved labels around the rim.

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
engine/model/     Presets.kt — the nine designs
engine/render/    WidgetRenderer — measure, then draw to a Canvas
engine/render/    GlassMaterial — the launcher's own glass numbers
engine/data/      Battery, memory, storage, CPU, moon maths
widget/           AppWidget plumbing, live updates, blur target
ui/               The app itself, in Compose
```

Graphics are drawn, not composed: `BATTERY`, `SUN_ARC`, `DOT_GRID`, `SEGMENTS`, `TICKS`, `MOON`,
`MOON_STAGE`, `DAY_RULER`, `CORE_BARS`, `LINE_CHART`, `DIAL`.

Under Live Blur the content is coloured against what the blur will look like, so text stays legible
over whatever the wallpaper is doing. Under the other looks a light and a dark bitmap are both
built, and the layout picks the one matching the system.

## Build

```bash
./gradlew :app:assembleDebug
```

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

AGP 9.4.1, Kotlin 2.4.20, Compose 1.13, `compileSdk` 37.2, `minSdk` 31, `targetSdk` 36.

Permissions requested: network state, foreground service (for live updates) and boot-completed.
Nothing is uploaded anywhere; every reading is local.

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
