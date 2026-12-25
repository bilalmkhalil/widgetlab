# Changelog

Every release of WidgetLab, newest first. How the version number is chosen: [docs/VERSIONING.md](docs/VERSIONING.md).

## 0.7.5 (2026-12-25)

- What's new: the first time WidgetLab opens after an update, it shows what has changed, once. Swipe it down to put it away
- On a new install WidgetLab asks for the permissions the widgets need, one after the other, and says what each is for. You can say no to any of them
- Settings has a Permissions page that shows what is allowed
- New versions are looked for every hour, no longer every minute
- Fixed: a new version could be announced before its file was on GitHub, and tapping the notification then said there was nothing new

## 0.7.4 (2026-12-25)

- WidgetLab keeps itself up to date: it looks for a new release while it is closed and when you open it, and tells you with a notification and a pop-up
- The pop-up shows what's new, downloads the update and hands it to Android to install, so there is no need to go to GitHub
- The widget helper does the looking while WidgetLab is closed, so it asks to be updated once
- About WidgetLab has Check for updates
- This first version looks every minute, to try it out; the next one goes over to every hour

## 0.7.3 (2026-12-25)

- The Add to Home screen button on a widget's page is now ColorOS's own: hold it and move your finger, and it follows and springs back
- The app's other hand-made controls are COUI-Kit's too: size switch, cards and rows, chips, plus and minus, section titles, the picker's selection
- Fixed: searching in slider view while on a later widget could close the app
- The picker's Cancel button is readable over the pictures

## 0.7.2 (2026-12-25)

- The screens use the newest ColorOS components (COUI-Kit 17.0.3-alpha2): dragging a button no longer scrolls the page behind it, and floating bars keep the theme's colour in dark mode

## 0.7.1 (2026-12-25)

- The Add to Home screen pop-up shows the widget you picked, at the size you picked, and adds it at that size
- Settings shows whether WidgetLab Helper is installed, what it is for, and installs it if you skipped it

## 0.7.0 (2026-12-25)

- WidgetLab is now two apps in one file, so it has its own icon and shows in recent apps. The widgets are drawn by a small helper with no icon of its own, which WidgetLab asks to install the first time it opens
- Your widgets, settings and options carry over from 0.6.1

## 0.6.1 (2026-12-25)

- Toggles: one tap on Wi-Fi or Bluetooth switches it straight away, with no pop-up and no question. The app is now built for Android 9's rules, the only ones under which Android allows that

## 0.6.0 (2026-12-25)

- Widgets come in 2×2 and 4×2: one-row sizes can no longer be reached by resizing, and the app no longer offers them or 3×2
- Toggles: a tap on Wi-Fi or Bluetooth asks Android's own Allow or Deny question and switches it, on or off, instead of opening a settings page

## 0.5.2 (2026-12-25)

- Network speed: the graph is always a full line. It lies flat until readings come in, then moves with them, and it no longer starts over each time the screen has been off

## 0.5.1 (2026-12-25)

- The eight new widgets are easier to read: their small text was 7 to 8 dp on the phone and is now 10 dp at the least, figures and names are larger, and every layout is re-spaced so less of it is empty
- Toggles: every button is a true circle, on or off; only its fill changes
- Network speed shows Kbps when the line is quiet, instead of 0.0 Mbps

## 0.5.0 (2026-12-25)

- Eight new widgets, each at 2x1, 4x1, 2x2 and 4x2 in Live Blur, Dynamic Color and Solid: Rain and hours, Countdown, Next up, Data usage, Network speed, World clock, Steps and Toggles
- Toggles is the first widget with buttons: Sound (ring, vibrate, silent) and the flashlight switch at a tap; Wi-Fi opens Android's Wi-Fi panel and Bluetooth asks to switch on, or opens its page to switch off
- A widget's own page now has its options: your dates for Countdown, the cities for World clock, a data limit and reset day, a step goal, and which buttons the 2x1 Toggles shows. It also asks there for the access a widget needs, and says why
- Network speed updates every second on the Home screen, like Cores and System
- The location note on the weather widgets now gives the real interval, every five minutes

## 0.4.0 (2026-12-17)

- Preview mode button beside the navigation bar, in the brand blue and showing the current view's COUI icon: it opens COUI's pop-up menu with List, Canvas and Slider, each with its icon, the current one ticked; picking one switches straight away
- Canvas view: a board you can drag in any direction and pinch to zoom. One tile per widget in a tight grid with even gaps (a 4x2 is exactly two 2x2s and a gap), repeating without end, so dragging far one way brings the other side back round. Dragging up folds the title away as the list does. The tiles run under the title and the search bar from the start, behind a progressive blur that is strongest at the top and fades just below the search bar; once the title folds, the bar's own blur takes over. The app remembers which view you chose
- Slider view: three widgets in view on a rounded patch of the wallpaper, the middle one life size and lifted, its neighbours smaller, lower and faded, with three dots in a frosted capsule at its foot. Below, a card for the middle widget: its name, a Live mark on the ones that update every second, where you are (2 of 9), its description, its sizes and an Add to Home screen button. Swipe one at a time, or tap a neighbour to bring it to the middle
- A widget's own page is redrawn: under the app's usual header (back button and the widget's name), the widget on a rounded panel of wallpaper, swiped through every size it comes in, with COUI's segmented switch to preview it as Live Blur, Dynamic Color or Solid (the saved look is unchanged). Below, a card with its description and size chips that follow the swipe, with Add to Home screen pinned to the foot of the screen
- About WidgetLab opens on the ColorOS About film from the COUI-Kit demo, played once and held on its last frame, under the name and version (the film is kept out of the repository; without it the page paints its own picture)
- About WidgetLab: a new page from Settings, laid out like ColorOS 17's about pages, with the version, the developer and their GitHub, the source code, and the credits
- COUI-Kit updated from 17.0.0 to 17.0.2-alpha2, from JitPack (limited to COUI-Kit's own packages): smoother springs on 120 Hz screens, a faster floating bar and search bar, top-bar fixes and a refined menu. Buttons and icons moved to its new Button content and Icon component

## 0.3.2 (2026-12-15)

- Fixed: with a material that draws a lit edge (Folder), the Today widget's sky band stopped short of the left and right edges; it now runs edge to edge under the lit line

## 0.3.1 (2026-12-15)

- Design pages no longer show 4x3, 4x4 and tall sizes, which the Home screen never let you place; their layouts are gone too

## 0.3.0 (2026-12-15)

- Fixed: the battery's time left read too short after using the phone while charging; the drain rate now counts only time off the charger
- Fixed: the Today widget's sun and sky followed the phone's time zone instead of the place's, so they were off after travelling
- Fixed: on a very narrow 2x1 the Today widget could draw its figures at no size; they are now left out instead
- Fixed: a rare race when the phone's location arrived late

## 0.2.0 (2026-12-15)

- Today widget: the day as a dial, with live weather, humidity and air quality
- Battery widget: time left and screen-on time over the last day
- Live Blur settings: a live preview of the Today widget over a mountain wallpaper, with the five glass materials as lenses
- Home page and design pages: Live Blur previews sit on the same wallpaper, blurred under the glass
- System widget redrawn: every size wears the dial; 2x1 and 4x1 set the readings beside it, 2x2 names each quarter around the rim, 4x2 lists what each is out of
- System widget now goes up to 4x2; the 4x3, 4x4 and tall sizes are gone
- Cores and System update every second on the Home screen; Today fetches the weather every 5 minutes
- Fixed: the glass tint bleeding past the widget's corners on the Home screen
- Fixed: the Today dial band stopping short of the widget's edges
- Brand blue throughout the app
