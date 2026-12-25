# WidgetLab

Android home-screen widgets with **real live blur** — the ColorOS launcher's own, not a blurred
screenshot of your wallpaper.

<p align="center">
  <img src="docs/screenshots/home-demo.webp" width="300"><br>
  <sub>The blur tracking the wallpaper as the page scrolls, while the dial and the processor graph
  keep updating. Recorded with an early version; the widgets have been redrawn since ·
  <a href="docs/screenshots/home-demo.mp4">full-quality video</a></sub>
</p>

That scroll is the part a screenshot cannot show and a fake cannot do. A blurred snapshot of the
wallpaper is correct in exactly one position; move the page and it slides out of register. Here the
glass stays locked to what is behind it, because the launcher is doing the blurring. Compare any
widget against the folder beside it: same blur, same frost, same hairline edge, same code.

Every other widget app fakes the glass look: it reads the wallpaper, blurs the bitmap itself, and
draws that behind the content. It falls apart the moment the wallpaper scrolls, the page changes
or the system dims it, because the blur is a photograph of a moment. WidgetLab gets the launcher
to do the blurring, the same way it blurs a folder — so the widget blurs what is actually behind
it, live, and moves with the wallpaper.

WidgetLab is two apps in one file: **WidgetLab**, where you browse, set up and add widgets, and
**WidgetLab Helper**, which draws them on the Home screen. See [Two apps, one file](#two-apps-one-file).

Status: personal project, built and tuned against one phone. See
[What it runs on](#what-it-runs-on). The latest changes are under [Changelog](#changelog).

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

Wearing that name has a price of its own, which is why WidgetLab is
[two apps](#two-apps-one-file).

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

## Two apps, one file

ColorOS takes any app named `com.heytap.quicksearchbox` for its own search app: it draws the search
icon over the app's own and leaves it out of recent apps. Up to 0.6.1 WidgetLab was a single app and
had to live with that. Since 0.7.0 the name is worn by a helper, and WidgetLab is an ordinary app
with its own icon.

| | WidgetLab | WidgetLab Helper |
| --- | --- | --- |
| Package | `com.widgetlab.app` | `com.heytap.quicksearchbox` |
| What it does | The catalog, each widget's options, the settings, updates | Draws the widgets, reads their data, handles the Toggles buttons, looks for new releases while WidgetLab is closed |
| What you see | Its own icon, and a place in recent apps | No icon and no screens of its own, only the widgets |
| Permissions | Internet, notifications, installing its updates | The ones the widgets need |
| Built for | Android 16 (`targetSdk` 36) | Android 9 (`targetSdk` 28), so that Wi-Fi and Bluetooth switch with one tap |

You download one APK. The helper is packed inside it, and WidgetLab asks to install it the first time
it opens; without it there are no widgets. Settings shows whether it is installed. The two talk only
to each other: each turns away any app that is not signed with the same key.

## The app

The app's own screens are built with [COUI-Kit](https://github.com/ItosEO/COUI-Kit), so they look and
move like ColorOS 17.

| | | |
|:--:|:--:|:--:|
| <img src="docs/screenshots/app-list.webp" width="250"> | <img src="docs/screenshots/app-canvas.webp" width="250"> | <img src="docs/screenshots/app-slider.webp" width="250"> |
| **List** | **Canvas**: drag any way, pinch to zoom | **Slider**: one widget at a time |
| <img src="docs/screenshots/app-widget-page.webp" width="250"> | <img src="docs/screenshots/app-settings.webp" width="250"> | <img src="docs/screenshots/app-permissions.webp" width="250"> |
| A widget's page | Settings, with the glass types | Permissions, on the first run |
| <img src="docs/screenshots/app-whats-new.webp" width="250"> | | |
| What's new, once after an update | | |

<sub>Taken in a simulator, which has no location or battery history to show.</sub>

- **Three ways to browse.** The blue button beside the navigation bar switches between them, and the
  app remembers your choice. Search works in all three.
- **A page for each widget.** Swipe through its sizes, preview it in each look, set its options, and
  add it to the Home screen at the size you picked. If a widget needs access to something, its page
  asks for it and says why.
- **Permissions on the first run.** One page lists what the widgets need access to and why, and
  Android asks about each in turn. It stays in Settings for later.
- **What's new.** The first opening after an update shows its changes, once. Swipe it down to close it.
- **Settings** has the look of all widgets, the glass, the helper, the permissions, and About WidgetLab.
- **Updates itself.** See [Updates](#updates).

## Widgets

| Widget | What it shows |
| --- | --- |
| **System** | Heat or processor, memory, storage and battery on one dial, updated every second |
| **Cores** | How hard every CPU core is working, as a live line of the last few minutes, updated every second |
| **Moon phase** | Tonight's moon at its real phase, the next full or new moon, and a day ruler |
| **Battery** | The last 24 hours of charge and drain, a bar for every stretch, with time left and screen-on time |
| **Memory** | How busy memory is, in a word and a row of ticks |
| **Storage** | Free space, and how full the phone is, on a capacity bar |
| **Today** | The day as a dial, the sun crossing by day and the moon by night, with the weather, humidity and air quality |
| **Rain and hours** | The next twelve hours: temperature as a line, chance of rain as bars, and when it starts or stops |
| **Countdown** | Days to a date you choose, one lit tick for each |
| **Next up** | The next calendar event, how long until it, and the rest of the day |
| **Data usage** | Mobile data this month, and where it is heading |
| **Network speed** | Download and upload over the last minute |
| **World clock** | Up to four cities, each under its own sky |
| **Steps** | Today's steps and the week, each day filling up to your goal |
| **Toggles** | Wi-Fi, Bluetooth, sound and flashlight buttons; one tap switches |
| **Month** | Every day of the month as a dot: gone, today, still to come |
| **Phone** | Your phone at a glance: name, system, chip, memory, screen and uptime |

Each one is a single design with its own layout for 2×2 and for 4×2, not one layout scaled up and
down. You drag between the two on the Home screen.

The System dial is a polar-area chart rather than a pie: the four readings share no whole, so
each quarter gets an equal slice of the circle and the radius carries the value.

## Looks

One setting, applied to every widget:

- **Live Blur** — the launcher's folder material, blurring your wallpaper live. Pick the glass:
  Clear, Frosted, Smoked, Obsidian, or the launcher's own Folder recipe.
- **Dynamic Color** — colour taken from the current wallpaper, following the system between dark
  and light.
- **Solid** — pure black in dark mode, pure white in light.

## How it works

Widgets are not `RemoteViews` trees. Each design is a small declarative document — rows, columns,
text, icons, bars and graphics — that a renderer draws to a bitmap, which is then handed to the
launcher in a single `ImageView`. That buys layout freedom `RemoteViews` will not give you:
arbitrary drawing, real typography, and a layout of its own for each size.

```
app/src/main/      What both apps draw with
  engine/model/      The design document, and Presets.kt with the designs built from it
  engine/render/     WidgetRenderer (measure, then draw to a Canvas), the glass, BoardPainter
                     for the eight widgets drawn as one piece
  engine/data/       Battery, memory, storage, CPU, moon, weather, cities
  bridge/            What the two apps say to each other
  update/            Which release is the latest

app/src/studio/    WidgetLab
  ui/                The app's screens, in Compose with COUI-Kit
  helper/            Installing the helper and talking to it
  update/            Checking for, downloading and installing updates

app/src/helper/    WidgetLab Helper
  widget/            AppWidget plumbing, live updates, blur target, Toggles, ReleaseWatch
  bridge/            Answering WidgetLab, and asking for permissions
```

Under Live Blur the content is coloured against what the blur will look like, so text stays legible
over whatever the wallpaper is doing. Under the other looks a light and a dark bitmap are both
built, and the layout picks the one matching the system.

## Install

A signed APK is attached to each [release](https://github.com/bilalmkhalil/widgetlab/releases).
Read the package-name warning above first — it is the one thing that can go wrong on install.

1. Download `widgetlab-<version>.apk` and open it. It is signed with a personal key, not a Play
   Store one, so Android will want you to allow installation from wherever you downloaded it.
2. Open WidgetLab. It asks to install its helper; Android will want the same permission once for
   WidgetLab itself.
3. WidgetLab then shows what the widgets need access to and why, and Android asks about each. You can
   say no to any of them; only the widget it is for goes without. The page stays in Settings, under
   Permissions.
4. Pick a widget and tap **Add to Home screen**.

Uninstalling it means removing both apps, under Settings → Apps.

## Updates

From 0.7.4 on, WidgetLab updates itself from the releases here:

- **While it is closed**, the helper looks every hour, as long as you have a widget on the Home
  screen. When there is a new release and its file is ready, WidgetLab sends a notification; tap it to
  open the update.
- **When you open it**, it looks again, and shows a pop-up only if there is something new.
- **Any time**, under Settings → About WidgetLab → Check for updates.

The pop-up shows what is new, downloads the file, checks it, and hands it to Android to install. If
the helper has changed too, WidgetLab asks to update it next. A copy older than 0.7.4 has to be
updated by hand once.

The first time WidgetLab opens after an update, it shows what has changed. Swipe it down and it stays
away until the next update.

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

AGP 9.4.1, Kotlin 2.4.20, Compose 1.13, COUI-Kit 17.0.3-alpha2, `compileSdk` 37.2, `minSdk` 31,
`targetSdk` 36 for WidgetLab and 28 for the helper. The low target is deliberate: Android lets only
apps built for Android 9 or older switch Wi-Fi without asking, and Android 12 or older for Bluetooth,
which is what the Toggles widget does. Raising it breaks both buttons.

WidgetLab itself asks to install the helper and its own updates, and to send a notification when an
update is out. The helper's permissions: network and Wi-Fi state, foreground service (for live updates) and
boot-completed. These are asked for on the first run, and on the page of the widget that needs them: approximate
location (Today, Rain and hours), calendar (Next up), physical activity (Steps), usage access (Data
usage), and Bluetooth and Do Not Disturb access (Toggles). The approximate location goes to
Open-Meteo for the weather. WidgetLab and the helper ask GitHub whether there is a newer release. Nothing else
leaves the phone.

## Changelog

<!-- changelog:start (filled in from CHANGELOG.md by tools/bump_version.py; edit it there) -->

### Latest: 0.7.5 (2026-12-25)

- What's new: the first time WidgetLab opens after an update, it shows what has changed, once. Swipe it down to put it away
- On a new install WidgetLab asks for the permissions the widgets need, one after the other, and says what each is for. You can say no to any of them
- Settings has a Permissions page that shows what is allowed
- New versions are looked for every hour, no longer every minute
- Fixed: a new version could be announced before its file was on GitHub, and tapping the notification then said there was nothing new

<details>
<summary>Earlier releases</summary>

### 0.7.4 (2026-12-25)

- WidgetLab keeps itself up to date: it looks for a new release while it is closed and when you open it, and tells you with a notification and a pop-up
- The pop-up shows what's new, downloads the update and hands it to Android to install, so there is no need to go to GitHub
- The widget helper does the looking while WidgetLab is closed, so it asks to be updated once
- About WidgetLab has Check for updates
- This first version looks every minute, to try it out; the next one goes over to every hour

### 0.7.3 (2026-12-25)

- The Add to Home screen button on a widget's page is now ColorOS's own: hold it and move your finger, and it follows and springs back
- The app's other hand-made controls are COUI-Kit's too: size switch, cards and rows, chips, plus and minus, section titles, the picker's selection
- Fixed: searching in slider view while on a later widget could close the app
- The picker's Cancel button is readable over the pictures

### 0.7.2 (2026-12-25)

- The screens use the newest ColorOS components (COUI-Kit 17.0.3-alpha2): dragging a button no longer scrolls the page behind it, and floating bars keep the theme's colour in dark mode

### 0.7.1 (2026-12-25)

- The Add to Home screen pop-up shows the widget you picked, at the size you picked, and adds it at that size
- Settings shows whether WidgetLab Helper is installed, what it is for, and installs it if you skipped it

</details>

Every release is in [CHANGELOG.md](CHANGELOG.md).

<!-- changelog:end -->

The version goes up by 0.0.1 for a feature and 0.0.0.1 for a fix. How that works, and how to put
out a release, is in [docs/VERSIONING.md](docs/VERSIONING.md).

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

The app's controls and icons are [COUI-Kit](https://github.com/ItosEO/COUI-Kit)'s (MPL-2.0). Weather
comes from [Open-Meteo](https://open-meteo.com). Moon surface imagery is NASA's.

The glass numbers are the ColorOS
launcher's own values, read off the device, and are used to make a widget sit next to a folder as
the same kind of object — no OPPO code is included or redistributed here.
