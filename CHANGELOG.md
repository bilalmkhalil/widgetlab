# Changelog

Every release of WidgetLab, newest first. How the version number is chosen: [docs/VERSIONING.md](docs/VERSIONING.md).

## 0.7.6 (2026-12-26)

- **Six Battery styles.** Ribbon, Skyline, Day ring, Bands, Until and Figures. Choose one on the Battery page, or in the list when you add it.
- **Earbuds and watch in Battery.** Each joins with its own level when it connects, and leaves when it disconnects.
- **Every size from 2×1 to 4×2.** Hold a widget on the Home screen, then drag its edge.
- **Clearer one-row widgets.** Memory, Today, World clock and Battery are easier to read when they are one row high.
- **Changelog in About.** Every release so far with its pictures, newest first. What's new shows only the latest one.
- **Text that is easier to read.** Explanations across the app are larger, better spaced and shorter, and What's new has pictures.
- Fixed: What's new went blank when the phone turned or changed between light and dark while it was open

## 0.7.5 (2026-12-25)

- **What's new after an update.** The first time WidgetLab opens after an update, it shows what has changed, once.
- **Permissions, one at a time.** A new install asks for what the widgets need and says what each is for. You can say no to any of them.
- **Permissions page.** Settings shows what is allowed, and lets you allow the rest.
- **Hourly update checks.** New versions are looked for every hour, no longer every minute.
- Fixed: a new version could be announced before its file was on GitHub, and tapping the notification then said there was nothing new

## 0.7.4 (2026-12-25)

- **Eight new widgets.** Rain and hours, Countdown, Next up, Data usage, Network speed, World clock, Steps and Toggles, in all three looks.
- **Toggles at one tap.** Wi-Fi, Bluetooth, sound and the flashlight switch straight away, with no pop-up and no question.
- **Canvas view.** An endless board of all your widgets. Drag it any way you like and pinch to zoom.
- **Slider view.** One widget at a time at life size, with its description and sizes below. Swipe for the next.
- **A page for every widget.** Swipe through its sizes, and try it in Live Blur, Dynamic Color or Solid.
- **Add to Home screen.** The pop-up shows the widget you picked, at the size you picked, and adds it at that size.
- **Two sizes, 2×2 and 4×2.** Every widget comes in both. One-row sizes and 3×2 are no longer offered.
- **An app of its own.** WidgetLab has its own icon and shows in recent apps. A small helper without an icon draws the widgets.
- **Updates itself.** WidgetLab looks for new versions, tells you with a notification, then downloads the new one and hands it to Android to install.
- **ColorOS controls throughout.** Buttons, bars, switches, cards and menus now come from COUI-Kit and move like the system's own.
- **List, Canvas or Slider.** The blue button beside the navigation bar switches between them, and the app remembers your choice.
- **Options for each widget.** Dates for Countdown, cities for World clock, a data limit, a step goal and more, on the widget's own page.
- **Helper in Settings.** See whether WidgetLab Helper is installed and what it is for, or install it if you skipped it.
- **About WidgetLab.** A new page with the version, a check for updates, the developer, the source code and the credits.
- **Quick checks to begin with.** This version looks for updates every minute, the next one every hour.
- Fixed: with the Folder material, the Today widget's sky stopped short of the left and right edges
- Fixed: searching in Slider view while on a later widget could close the app
- Fixed: the note about location on the weather widgets now gives the real interval, every five minutes

## 0.3.2 (2026-12-15)

- **Today, as a dial.** The sun or the moon rides across the sky, with live weather, humidity and air quality.
- **Battery, over the last day.** Time left and screen-on time, with the day drawn as a ribbon.
- **System, redrawn.** Every size wears the dial, with each reading named beside or around it.
- **Live Blur on a wallpaper.** The app previews the glass over a mountain wallpaper, in all five materials.
- **Only sizes that fit.** Widgets go up to 4×2. The 4×3, 4×4 and tall sizes, which the Home screen never let you place, are gone.
- **Live readings.** Cores and System update every second on the Home screen, and Today fetches the weather every 5 minutes.
- **Brand blue.** The same blue throughout the app.
- Fixed: the glass tint bleeding past the widget's corners on the Home screen
- Fixed: the Today dial stopping short of the widget's edges
- Fixed: the battery's time left read too short after using the phone while charging
- Fixed: the Today widget's sun and sky were off after travelling, as they followed the phone's time zone
- Fixed: on a very narrow 2×1 the Today widget could draw its figures at no size
- Fixed: a rare race when the phone's location arrived late

## 0.1.0 (2026-12-11)

- **The first nine widgets.** System, Cores, Moon phase, Battery, Memory, Storage, Today, Month and Phone.
- **Real live blur.** Widgets wear the launcher's own blur, so they blur what is behind them and move with the wallpaper.
- **Three looks.** Live Blur, Dynamic Color or Solid, each with its own layout at every size.
