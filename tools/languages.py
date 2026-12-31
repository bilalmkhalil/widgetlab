#!/usr/bin/env python3
"""Checks the app's languages against the texts in the code.

    python3 tools/languages.py            # what each language is missing, and mistakes in it
    python3 tools/languages.py pl         # one language only
    python3 tools/languages.py --new de   # starts a file for a new language, with every text to fill in
    python3 tools/languages.py --fill pl  # adds the texts a language does not have yet, empty

The English text in the code is the key. This reads every tr("..."), trAbout("...", "..."),
trCount(n, "...", "...") and phrase("...") in the Kotlin files, and the changes in CHANGELOG.md,
which the app shows as What's new. Exits with 1 when something is missing or wrong.
See docs/TRANSLATING.md.
"""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
FOLDER = ROOT / "app/src/main/assets/languages"
SOURCES = [ROOT / "app/src" / s / "java" for s in ("main", "studio", "helper")]

# The plural forms a language needs, by Unicode's rules. One that is not here gets one and other.
FORMS = {
    "ar": ["zero", "one", "two", "few", "many", "other"],
    "be": ["one", "few", "many", "other"], "cs": ["one", "few", "many", "other"],
    "ga": ["one", "two", "few", "many", "other"], "he": ["one", "two", "other"],
    "hr": ["one", "few", "other"], "id": ["other"], "ja": ["other"], "ko": ["other"],
    "lt": ["one", "few", "many", "other"], "lv": ["zero", "one", "other"],
    "pl": ["one", "few", "many", "other"], "ro": ["one", "few", "other"],
    "ru": ["one", "few", "many", "other"], "sk": ["one", "few", "many", "other"],
    "sl": ["one", "two", "few", "other"], "sr": ["one", "few", "other"], "th": ["other"],
    "uk": ["one", "few", "many", "other"], "vi": ["other"], "zh": ["other"],
}
SLOT = re.compile(r"\{[A-Za-z0-9_.]+\}")
CALL = re.compile(r"(?<![\w.])(tr|trAbout|trCount|phrase)\(")
CONST = re.compile(r'const val (\w+) = "((?:[^"\\]|\\.)*)"')


def literal(code, i):
    """The string literal at [i], or None, and where it ends."""
    if code[i : i + 1] != '"':
        return None, i
    j = i + 1
    while code[j] != '"':
        j += 2 if code[j] == "\\" else 1
    raw = code[i + 1 : j]
    raw = re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m.group(1), 16)), raw)
    return raw.replace("\\n", "\n").replace('\\"', '"').replace("\\'", "'").replace("\\$", "$").replace("\\\\", "\\"), j + 1


def arguments(code, i):
    """The arguments of the call whose bracket opens just before [i]: text where it is only literals, else None."""
    args, depth, text, plain, start = [], 0, "", True, True
    while True:
        c = code[i]
        if c == '"':
            said, i = literal(code, i)
            if depth == 0:
                text += said
            start = False
            continue
        if c in "([{":
            depth += 1
        elif c in ")]}":
            if depth == 0:
                args.append(text if plain and not start else None)
                return args
            depth -= 1
        elif c == "," and depth == 0:
            args.append(text if plain and not start else None)
            text, plain, start = "", True, True
            i += 1
            continue
        if not c.isspace() and c != "+":
            plain = False if depth == 0 or c in "([{" else plain
        i += 1


def strip_comments(code):
    return re.sub(r'("(?:[^"\\\n]|\\.)*")|/\*.*?\*/|//[^\n]*', lambda m: m.group(1) or " ", code, flags=re.S)


def texts():
    """Every text the code can show: {key: where}, and the counted ones."""
    single, counted, loose = {}, {}, []
    for src in SOURCES:
        for path in sorted(src.rglob("*.kt")):
            if path.name == "Lang.kt":
                continue
            code = strip_comments(path.read_text())
            consts = dict(CONST.findall(code))
            def whole(s):
                return re.sub(r"\$(\w+)", lambda m: consts.get(m.group(1), m.group(0)), s)
            for m in CALL.finditer(code):
                args = arguments(code, m.end())
                name = m.group(1)
                if name == "trCount":
                    if len(args) > 2 and args[2]:
                        counted[whole(args[2])] = path.name
                elif name == "trAbout":
                    if len(args) > 1 and args[1]:
                        single[f"{args[0]}|{whole(args[1])}" if args[0] else whole(args[1])] = path.name
                elif args and args[0]:
                    single[whole(args[0])] = path.name
            if path.name == "Cities.kt":
                for city in re.findall(r"^\s*([^;\n]+);\w+/", code, re.M):
                    single[f"city|{city}"] = path.name
            # Something shown on screen with its words written straight into it.
            for m in re.finditer(r'(?:(?<!measure)Text|text =|title =|label =|summary =|placeholder =|contentDescription =|Group|GroupButton|Note)\(?\s*"([^"]*[A-Za-z]{3}[^"]*)"', code):
                words = re.sub(r"\$\{[^}]*\}|\$\w+|WidgetLab( Helper)?", "", m.group(1))
                words = SLOT.sub("", words)
                if re.search(r"[A-Za-z]{3}", words) and not re.fullmatch(r"[a-z]\w*", words):
                    loose.append(f"{path.name}: {m.group(1)}")
            # The widgets are drawn, not built from the calls above: there every word counts.
            if path.parent.name == "render":
                for m in re.finditer(r'(.{0,24})"([A-Z][a-z]{2,}[^"]*)"(?=(.{0,4}))', code):
                    before, word, after = m.groups()
                    if not word.startswith("WidgetLab") and not re.search(r"(tr|phrase)\(\s*$|trAbout\(\"\w*\",\s*$|[!=]=\s*$|measureText\(\s*$", before) and not after.startswith(" ->"):
                        loose.append(f"{path.name}: {word}")
    for line in (ROOT / "CHANGELOG.md").read_text().splitlines():
        if line.startswith("- "):
            plain = lambda s: re.sub(r"\[([^]]*)]\([^)]*\)", r"\1", s).replace("**", "").replace("`", "")
            m = re.match(r"\*\*(.+?)\.?\*\*\s+(.+)$", line[2:].strip())
            for s in ([m.group(1), m.group(2)] if m else [line[2:].strip()]):
                single[plain(s)] = "CHANGELOG.md"
    return single, counted, loose


def forms(code):
    return FORMS.get(code.split("-")[0], ["one", "other"])


def check(code, single, counted):
    said = json.loads((FOLDER / f"{code}.json").read_text())
    missing, wrong = [], []
    for key in single:
        # Most cities are called the same, so one without an entry is no mistake.
        if key.startswith("city|"):
            continue
        # A word that is the same everywhere is enough without its meaning.
        if not said.get(key) and not ("|" in key and said.get(key.split("|", 1)[1])):
            missing.append(key)
    for key in counted:
        got = said.get(key)
        if not isinstance(got, dict) or any(not got.get(f) for f in forms(code)):
            missing.append(f"{key}  (needs {', '.join(forms(code))})")
    for key, value in said.items():
        if key not in single and key not in counted and not any(k.endswith("|" + key) for k in single):
            wrong.append(f"no longer in the code: {key}")
            continue
        for v in value.values() if isinstance(value, dict) else [value]:
            if v and sorted(SLOT.findall(key)) != sorted(SLOT.findall(v)):
                wrong.append(f"{{…}} differ: {key}  ->  {v}")
    return missing, wrong


def blank(code, single, counted):
    return {**{k: "" for k in single}, **{k: {f: "" for f in forms(code)} for k in counted}}


def write(code, said):
    FOLDER.mkdir(parents=True, exist_ok=True)
    (FOLDER / f"{code}.json").write_text(json.dumps(said, ensure_ascii=False, indent=2) + "\n")


def main():
    single, counted, loose = texts()
    args = sys.argv[1:]
    if args[:1] in (["--new"], ["--fill"]):
        code = args[1] if len(args) > 1 else ""
        if not re.fullmatch(r"[a-z]{2,3}(-[A-Z][A-Za-z]+)?", code):
            sys.exit("Say which language, by its code: python3 tools/languages.py --new de")
        path = FOLDER / f"{code}.json"
        if args[0] == "--new" and path.exists():
            sys.exit(f"{path.relative_to(ROOT)} is there already. Use --fill to add what it is missing.")
        old = json.loads(path.read_text()) if path.exists() else {}
        write(code, {**old, **{k: v for k, v in blank(code, single, counted).items() if k not in old}})
        print(f"{path.relative_to(ROOT)}: {len(single) + len(counted)} texts. Empty ones are shown in English.")
        return
    print(f"{len(single)} texts and {len(counted)} counted ones in the code")
    bad = bool(loose)
    for s in loose:
        print(f"  not translatable yet: {s}")
    for path in [FOLDER / f"{a}.json" for a in args] or sorted(FOLDER.glob("*.json")):
        missing, wrong = check(path.stem, single, counted)
        print(f"{path.stem}: {len(missing)} missing, {len(wrong)} wrong")
        for s in missing:
            print(f"  missing: {s!r}")
        for s in wrong:
            print(f"  {s}")
        bad = bad or missing or wrong
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
