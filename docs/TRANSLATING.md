# Languages

WidgetLab and its widgets speak English and Polish. The app follows the phone's language where it has
it. A new install asks on its first page, and Settings, Language changes it later, for the app and the
widgets together.

## Branches

Work on a language has its own kind of branch, so it is told apart from everything else by its name:

| Branch | For |
|---|---|
| `lng/<language>` | A language, by its English name in lower case: `lng/polish`, `lng/german`, `lng/brazilian-portuguese` |
| anything else | The app itself: `feature/<name>`, `fix/<name>` |

A branch starts from `main` and goes back into it when the language is ready. Leave the version alone
on the branch. It goes up on `main` after the merge, with `--helper`, because the helper is what draws
the words on the widgets:

```bash
python3 tools/bump_version.py feature --helper "WidgetLab in German"
```

## Adding a language

1. Start the branch, for German:

   ```bash
   git switch -c lng/german main
   ```

2. Start the file. The code is the language's own (`de`), with a region where it matters (`pt-BR`):

   ```bash
   python3 tools/languages.py --new de
   ```

3. Fill in `app/src/main/assets/languages/de.json`: English on the left, the translation on the right.
   An empty one is shown in English, so a half-finished language still works.

4. Check it:

   ```bash
   python3 tools/languages.py de
   ```

That is all. The app lists whatever files are in that folder, under each language's own name, so there
is no code to change.

## What to watch for

- **`{0}` and `{1}`** stand for a number, a time or a name. Keep every one; their order is free.
- **Counted texts** have one form for each plural the language has. Polish has
  `"one": "dzień", "few": "dni", "many": "dni", "other": "dnia"`. The tool puts in the right ones.
- **`sky|Clear`** is a word that needs its meaning: `Clear` as weather, not as glass. Translate the
  word, without the part before the bar. `short|…` is a shorter word for a narrow place.
- **City names** (`city|…`) are only needed where they differ from the English.
- **Widgets are small.** Text that is too long is set smaller and then cut, so choose the shorter word.
  Look at the 2×2 and the one-row sizes.
- **`CHANGELOG.md`** is shown in the app as What's new, so its lines are translated too.

## Text in the code

Write the English where it is used, inside one of these from `engine/Lang.kt`. The English is the key.

| Call | For |
|---|---|
| `tr("Add to Home screen")` | Any text |
| `tr("{0} left", time)` | A text with something in it. Never glue pieces together: other languages put them in another order |
| `trAbout("sky", "Clear")` | A word with more than one meaning |
| `trCount(n, "day left", "days left")` | Words that follow a number |
| `phrase("Live Blur")` | A text kept in a list or an enum, given to `tr` when it is shown |

Dates and numbers take `Lang.locale`. Something worked out once and kept needs `by PerLanguage { }`, or
it stays in the old language.

After changing a text, run the check. It lists what each language is missing, what is no longer used,
and words shown on screen that none of these calls covers. `--fill pl` adds the new texts to a file,
empty.

## What stays in another language

- The widget names and descriptions in the launcher's own widget list are English.
- Android's questions and buttons follow the phone's language.
- The notes of a new release come from GitHub as they were written, in English.
- Which day a week starts on, and °C or °F, follow the phone's region.
- A language written from right to left can be added, but the widgets are not mirrored for it yet.

## Seeing every widget in a language

The debug helper draws all of them at every size. With it running, in a simulator:

```bash
adb shell am broadcast -n com.heytap.quicksearchbox/com.widgetlab.app.debug.RenderDumpReceiver --es lang pl
```

The pictures are in the helper's `files/dump`. `BoardSheetReceiver` and `BatterySheetReceiver` take
`lang` too, and fill `files/sheets` and `files/battery`.
