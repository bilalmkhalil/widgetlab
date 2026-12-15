# Changelog

Every release of WidgetLab, newest first. How the version number is chosen: [docs/VERSIONING.md](docs/VERSIONING.md).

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
