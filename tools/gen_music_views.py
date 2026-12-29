#!/usr/bin/env python3
"""Writes the Music widget's moving parts: layouts, animations and icons for the helper.

A widget's own app cannot move anything on the Home screen: it hands over a layout and the launcher
shows it. What the launcher does play by itself is an animation that is part of a layout, once, when
that layout first comes up (android:layoutAnimation), and what a view does while it is pressed
(android:stateListAnimator). So every change has a layout of its own that begins with how things
were and ends with how they are; MusicViews.kt picks it and names the two.

How each one moves is read off a recording of ColorOS 17's music alert.

    python3 tools/gen_music_views.py
"""
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "app/src/helper/res"
NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'
MADE = "<!-- Made by tools/gen_music_views.py. -->"
EASE = "@android:interpolator/fast_out_slow_in"
FILL = 'android:layout_width="match_parent" android:layout_height="match_parent"'

# The steps a glide of the bar comes in, in % of its length. MusicViews.GLIDES has the same ones.
GLIDES = [2, 4, 7, 11, 16, 22, 30, 40, 50, 60, 70, 80, 90, 100]


def write(kind, name, body):
    path = RES / kind / f"{name}.xml"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(f'<?xml version="1.0" encoding="utf-8"?>\n{MADE}\n{body.strip()}\n')


def anim(name, moves, ease=EASE):
    """An animation and the controller that has a layout play it."""
    write("anim", f"music_{name}", f'<set {NS} android:fillAfter="true" android:fillBefore="true" android:interpolator="{ease}">\n{moves}\n</set>')
    write("anim", f"music_play_{name}", f'<layoutAnimation {NS} android:animation="@anim/music_{name}" android:delay="0" />')


def alpha(a, b, ms, wait=0):
    return f'    <alpha android:fromAlpha="{a}" android:toAlpha="{b}" android:duration="{ms}" android:startOffset="{wait}" />'


def scale(x0, x1, y0, y1, ms, wait=0):
    return (f'    <scale android:fromXScale="{x0}" android:toXScale="{x1}" android:fromYScale="{y0}" android:toYScale="{y1}" '
            f'android:pivotX="50%" android:pivotY="50%" android:duration="{ms}" android:startOffset="{wait}" />')


anim("fade_out", alpha(1, 0, 200))
anim("fade_in", alpha(0, 1, 260))
anim("light_out", alpha(1, 0, 520))
anim("light_in", alpha(0, 1, 520))
# The cover turns over like a card: the old one to its edge, the new one on from there.
anim("flip_out", scale(1, 0, 1, 1.04, 190), "@android:interpolator/fast_out_linear_in")
anim("flip_in", scale(0, 1, 1.04, 1, 300, 190), "@android:interpolator/linear_out_slow_in")
anim("burst", scale(.25, 1, .25, 1, 760) + "\n" + alpha(0, 1, 170) + "\n" + alpha(1, 0, 560, 200))
for step in GLIDES:
    for sign, name in ((-1, "on"), (1, "back")):
        anim(f"glide_{name}_{step}", f'    <translate android:fromXDelta="{sign * step}%" android:toXDelta="0%" android:duration="420" />')


# On its way out from the bar's start the light would lie over the time beside it, so it comes up as it goes.
for step in GLIDES:
    anim(f"glow_on_{step}", f'    <translate android:fromXDelta="-{step}%" android:toXDelta="0%" android:duration="420" />\n' + alpha(0, 1, 300, 120))


def image(id_, extra=""):
    return f'<ImageView android:id="@+id/{id_}" {FILL} android:scaleType="fitXY" android:importantForAccessibility="no" {extra}/>'


def group(inside, play=None, extra=""):
    a = f' android:layoutAnimation="@anim/music_play_{play}"' if play else ""
    return f'<FrameLayout {FILL}{a} android:clipChildren="false" {extra}>\n        {inside}\n    </FrameLayout>'


def layout(name, *parts, extra=""):
    write("layout", name, f'<FrameLayout {NS} {FILL} android:clipChildren="false" {extra}>\n    ' + "\n    ".join(parts) + "\n</FrameLayout>")


layout("music_still", group(image("music_new")))
layout("music_light_swap", group(image("music_old"), "light_out"), group(image("music_new"), "light_in"))
layout("music_flip", group(image("music_old"), "flip_out"), group(image("music_new"), "flip_in"))
layout("music_burst", group('<ImageView android:id="@+id/music_new" android:layout_width="1dp" android:layout_height="1dp" android:layout_gravity="top|start" '
                            'android:src="@drawable/music_light" android:scaleType="fitXY" android:importantForAccessibility="no" />', "burst"))


def words(id_, old, halo, runs):
    shade = ' android:shadowColor="#66000000" android:shadowRadius="6"' if halo else ""
    def line(name, weight, run):
        # A name too long for its line runs past once or twice, then stands with its end faded.
        # Android only moves the line that has the focus, so it is given that from the start.
        move = (' android:focusable="true" android:focusableInTouchMode="true" android:marqueeRepeatLimit="2"', "<requestFocus />") if run else (' android:focusable="false"', "")
        return (f'<TextView android:id="@+id/{name}{old}" android:layout_width="1dp" android:layout_height="wrap_content" android:layout_gravity="top|start" '
                f'android:singleLine="true" android:ellipsize="marquee" android:includeFontPadding="false" android:fallbackLineSpacing="false" '
                f'android:textFontWeight="{weight}" android:letterSpacing="-0.0125"{shade}{move[0]}>{move[1]}</TextView>')
    return line("music_title", 500, runs) + "\n        " + line("music_artist", 400, False)


for halo in (False, True):
    h = "_halo" if halo else ""
    for runs in (False, True):
        r = "_long" if runs else ""
        layout(f"music_words{h}{r}", group(words("", "", halo, runs)))
        layout(f"music_words{h}{r}_swap", group(words("", "_old", halo, False), "fade_out"), group(words("", "", halo, runs), "fade_in"))


# ------------------------------------------------------------------ what the launcher fetches (MusicFeed.kt)


def three(key, out, in_):
    """One part of the song: as it stands, and the old and the new of it on their way out and in. Of these only what is to be seen has a picture."""
    return (image(f"music_feed_{key}s") + "\n        " + "\n        ".join(
        f'<FrameLayout {FILL} android:layoutAnimation="@anim/music_play_{play}" android:clipChildren="false">{image(f"music_feed_{key}{w}")}</FrameLayout>' for w, play in (("o", out), ("n", in_))))


PLACE = 'android:layout_width="1dp" android:layout_height="1dp" android:layout_gravity="top|start"'
layout("music_feed_back",
       f'<FrameLayout {FILL} android:clipChildren="false">\n        {three("e", "light_out", "light_in")}\n    </FrameLayout>',
       f'<FrameLayout android:id="@+id/music_feed_burst" {FILL} android:clipToOutline="true" android:layoutAnimation="@anim/music_play_burst">\n        <ImageView android:id="@+id/music_feed_b" {PLACE} android:scaleType="fitXY" android:importantForAccessibility="no" />\n    </FrameLayout>')
for halo in (False, True):
    # A name too long for its line runs past, so that one is a text view. The picture before it pushes it out of sight once another song plays.
    name = words("", "", halo, True).split("\n")[0]
    layout("music_feed_front" + ("_halo" if halo else ""),
           f'<FrameLayout android:id="@+id/music_feed_cover" {PLACE} android:clipChildren="false">\n        {three("c", "flip_out", "flip_in")}\n    </FrameLayout>',
           f'<FrameLayout android:id="@+id/music_feed_words" {PLACE}>\n        {three("w", "fade_out", "fade_in")}\n    </FrameLayout>',
           f'<FrameLayout android:id="@+id/music_feed_long" android:layout_width="1dp" android:layout_height="match_parent" android:layout_gravity="top|start" android:clipChildren="true">\n        <LinearLayout {FILL} android:orientation="horizontal" android:baselineAligned="false">\n'
           f'            <ImageView android:id="@+id/music_feed_push" android:layout_width="wrap_content" android:layout_height="1px" android:scaleType="matrix" android:importantForAccessibility="no" />\n            {name}\n        </LinearLayout>\n    </FrameLayout>')


def bar(name, play, glow=None):
    a = f' android:layoutAnimation="@anim/music_play_{play}"' if play else ""
    g = f' android:layoutAnimation="@anim/music_play_{glow}"' if glow else a
    write("layout", name, f'''<!-- The played part and the light behind it, both as wide as the bar and shifted to where the song is. -->
<FrameLayout {NS} {FILL}>
    <FrameLayout {FILL}{g}>
        <FrameLayout android:id="@+id/music_glow_box" android:layout_width="1dp" android:layout_height="match_parent" android:layout_gravity="top|start" android:clipChildren="false">
            <ImageView android:id="@+id/music_glow" android:layout_width="1dp" android:layout_height="match_parent" android:layout_gravity="end" android:scaleType="fitXY" android:importantForAccessibility="no" />
        </FrameLayout>
    </FrameLayout>
    <FrameLayout android:id="@+id/music_track" android:layout_width="1dp" android:layout_height="1dp" android:layout_gravity="start|center_vertical" android:background="@drawable/music_round" android:clipToOutline="true"{a}>
        <FrameLayout android:id="@+id/music_fill" {FILL}>
            <ImageView android:id="@+id/music_done" {FILL} android:src="@drawable/music_round" android:scaleType="fitXY" android:importantForAccessibility="no" />
            <ImageView android:id="@+id/music_lit" android:layout_width="1dp" android:layout_height="match_parent" android:layout_gravity="end" android:src="@drawable/music_lit" android:scaleType="fitXY" android:importantForAccessibility="no" />
        </FrameLayout>
    </FrameLayout>
</FrameLayout>''')


bar("music_bar", None)
for step in GLIDES:
    for name in ("on", "back"):
        bar(f"music_bar_{name}_{step}", f"glide_{name}_{step}", f"glow_on_{step}" if name == "on" else None)

# ------------------------------------------------------------------ the whole of it

AT = 'android:layout_width="1dp" android:layout_height="1dp" android:layout_gravity="top|start"'


def button(key, glow):
    glyph = ("" if key == "app" else
             f'<ImageView android:id="@+id/music_{key}_icon" android:layout_width="1dp" android:layout_height="1dp" android:layout_gravity="center" android:src="@drawable/ic_music_{key}" '
             f'android:scaleType="fitXY" android:duplicateParentState="true" android:stateListAnimator="@animator/music_press_{"icon" if key == "out" else key}" android:importantForAccessibility="no" />')
    return f'''    <FrameLayout android:id="@+id/music_{key}" {AT} android:clipChildren="false">
        <ImageView android:id="@+id/music_{key}_light" android:layout_width="{glow}dp" android:layout_height="{glow}dp" android:layout_gravity="center" android:src="@drawable/music_light" android:alpha="0"
            android:duplicateParentState="true" android:stateListAnimator="@animator/music_press_light" android:importantForAccessibility="no" />
        {glyph}
    </FrameLayout>'''


# Play and pause is a switch: the launcher turns it over by itself the moment it is tapped, and
# tells the helper after. music_toggle and music_glow play what its two states and a finger do.
PLAY = f'''    <CheckBox android:id="@+id/music_play" {AT} android:minWidth="0dp" android:minHeight="0dp" android:padding="0dp" android:button="@null" android:text=""
        android:background="@drawable/music_toggle_box" android:foreground="@drawable/music_glow_box" android:stateListAnimator="@null" />'''

# The bar a finger moves. The launcher turns its pages with a sideways finger, but leaves one alone
# that a list has begun to scroll. So this is a list, lying on its side: its rows are the played part
# and the rest, and scrolling it moves the one along the other, right under the finger. It cannot be
# seen until that begins (MusicViews.kt, MusicDrag.kt).
write("layout", "music_list", f'''<ListView {NS} android:id="@+id/music_list" android:layout_width="1dp" android:layout_height="1dp" android:layout_gravity="center" android:rotation="-90"
    android:stackFromBottom="true" android:divider="@null" android:dividerHeight="0dp" android:listSelector="@android:color/transparent" android:cacheColorHint="@android:color/transparent"
    android:scrollbars="none" android:fadingEdge="none" android:overScrollMode="never" android:soundEffectsEnabled="false" />''')
# One row beside the bar, which comes into view under a finger. The launcher asks for its picture then, which is how the helper hears of it.
write("layout", "music_row", f'<ImageView {NS} android:id="@+id/music_row_mark" android:layout_width="match_parent" android:layout_height="1px" android:background="@drawable/music_plain" android:importantForAccessibility="no" />')
# The bar itself, in one row: a widget's list is slow to fill, so at rest there is nothing else in it. A tap falls on one of its slices.
SLICES = 40
slices = "\n".join(f'            <FrameLayout android:id="@+id/music_slice_{i}" android:layout_width="match_parent" android:layout_height="0dp" android:layout_weight="1" />' for i in range(SLICES))
write("layout", "music_row_bar", f'''<FrameLayout {NS} android:layout_width="match_parent" android:layout_height="wrap_content">
    <FrameLayout android:id="@+id/music_row" android:layout_width="match_parent" android:layout_height="1px">
        <FrameLayout android:id="@+id/music_row_reach" android:layout_width="match_parent" android:layout_height="1px" android:layout_gravity="top">
            <ImageView android:id="@+id/music_row_glow" android:stateListAnimator="@animator/music_held_glow" android:layout_width="match_parent" android:layout_height="1px" android:layout_gravity="bottom" android:scaleType="fitXY" android:importantForAccessibility="no" />
        </FrameLayout>
        <FrameLayout android:id="@+id/music_row_fill" android:layout_width="1px" android:layout_height="1px" android:layout_gravity="top|center_horizontal" android:background="@drawable/music_cap">
            <ImageView android:id="@+id/music_row_lit" android:layout_width="match_parent" android:layout_height="1px" android:layout_gravity="bottom" android:src="@drawable/music_lit_down" android:scaleType="fitXY" android:importantForAccessibility="no" />
        </FrameLayout>
        <LinearLayout {FILL} android:orientation="vertical" android:baselineAligned="false">
{slices}
        </LinearLayout>
        <ImageView android:id="@+id/music_row_mark" android:layout_width="1px" android:layout_height="1px" android:importantForAccessibility="no" />
    </FrameLayout>
</FrameLayout>''')

write("layout", "music_live", f'''<!-- What moves on the Music widget, laid over its still picture. MusicViews.kt places and fills it. -->
<FrameLayout {NS} android:id="@+id/music_live" {FILL} android:clipChildren="false">
    <AdapterViewFlipper android:id="@+id/music_back" {FILL} android:visibility="gone" android:importantForAccessibility="no" />
    <FrameLayout android:id="@+id/music_edge" {FILL} />
    <FrameLayout android:id="@+id/music_burst" {FILL} android:clipToOutline="true" />
    <FrameLayout android:id="@+id/music_bar" {AT} />
    <FrameLayout android:id="@+id/music_slide" {AT} android:clipChildren="false" />
    <FrameLayout android:id="@+id/music_cover" {AT} android:clipChildren="false" />
    <FrameLayout android:id="@+id/music_words" {FILL} />
    <AdapterViewFlipper android:id="@+id/music_front" {FILL} android:visibility="gone" />
    <Chronometer android:id="@+id/music_now" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_gravity="top|start" android:singleLine="true" android:includeFontPadding="false" android:textFontWeight="400" />
    <TextView android:id="@+id/music_end" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_gravity="top|end" android:singleLine="true" android:includeFontPadding="false" android:textFontWeight="400" />
    <FrameLayout android:id="@+id/music_drag" {AT} android:alpha="0">
        <FrameLayout android:id="@+id/music_drag_track" android:layout_width="match_parent" android:layout_height="1dp" android:layout_gravity="center_vertical" android:background="@drawable/music_round" />
        <ImageView android:id="@+id/music_drag_cap" android:layout_width="1dp" android:layout_height="1dp" android:layout_gravity="start|center_vertical" android:src="@drawable/music_cap_left" android:scaleType="fitXY" android:importantForAccessibility="no" />
        <FrameLayout android:id="@+id/music_drag_list" android:layout_width="1dp" android:layout_height="match_parent" android:layout_gravity="end" />
        <FrameLayout android:id="@+id/music_drag_above" android:layout_width="match_parent" android:layout_height="1dp" android:layout_gravity="top" android:clickable="true" android:soundEffectsEnabled="false" android:importantForAccessibility="no" />
        <FrameLayout android:id="@+id/music_drag_below" android:layout_width="match_parent" android:layout_height="1dp" android:layout_gravity="bottom" android:clickable="true" android:soundEffectsEnabled="false" android:importantForAccessibility="no" />
    </FrameLayout>
{button("app", 84)}
{button("prev", 150)}
{button("next", 150)}
{button("out", 84)}
{PLAY}
</FrameLayout>''')

# ------------------------------------------------------------------ under a finger


def pressed(name, down, up):
    write("animator", f"music_press_{name}", f'<selector {NS}>\n    <item android:state_pressed="true">\n{down}\n    </item>\n    <item>\n{up}\n    </item>\n</selector>')


def turn(together, *moves):
    return f'        <set android:ordering="{"together" if together else "sequentially"}">\n' + "\n".join(moves) + "\n        </set>"


def move(prop, to, ms, wait=0, start=None):
    f = f' android:valueFrom="{start}"' if start is not None else ""
    return (f'            <objectAnimator android:propertyName="{prop}"{f} android:valueTo="{to}" android:valueType="floatType" android:duration="{ms}" '
            f'android:startOffset="{wait}" android:interpolator="{EASE}" />')


# Under a finger the light is switched off, and goes out as the music alert's does. The bar stays as thick as it is (the user's choice).
def held(name, down, up):
    write("animator", f"music_held_{name}", f'<selector {NS}>\n    <item android:state_enabled="false">\n{turn(True, down)}\n    </item>\n    <item>\n{turn(True, up)}\n    </item>\n</selector>')


held("glow", move("alpha", 0, 140), move("alpha", 1, 420))

pressed("light", turn(True, move("alpha", 1, 90), move("scaleX", 1, 260, start=.35), move("scaleY", 1, 260, start=.35)),
        turn(True, move("alpha", 0, 460, 40), move("scaleX", 1.25, 500), move("scaleY", 1.25, 500)))
pressed("icon", turn(True, move("scaleX", .86, 110), move("scaleY", .86, 110)), turn(True, move("scaleX", 1, 240), move("scaleY", 1, 240)))
# Let go, a skip icon comes in anew from the side it points away from.
for key, side in (("next", "-14dp"), ("prev", "14dp")):
    slide = (f'            <objectAnimator android:propertyName="translationX" android:valueFrom="{side}" android:valueTo="0dp" android:valueType="floatType" android:duration="260" '
             f'android:interpolator="{EASE}" />')
    pressed(key, turn(True, move("scaleX", .8, 110), move("scaleY", .8, 110), move("alpha", .75, 110)),
            turn(True, move("scaleX", 1, 260, start=.35), move("scaleY", 1, 260, start=.35), move("alpha", 1, 240, start=.2), slide))

# ------------------------------------------------------------------ shapes

write("drawable", "music_round", f'<shape {NS} android:shape="rectangle">\n    <corners android:radius="100dp" />\n    <solid android:color="#FFFFFF" />\n</shape>')
write("drawable", "music_lit", f'<shape {NS} android:shape="rectangle">\n    <corners android:topRightRadius="100dp" android:bottomRightRadius="100dp" />\n'
      '    <gradient android:startColor="#00FFFFFF" android:endColor="#FFFFFFFF" android:angle="0" />\n</shape>')
write("drawable", "music_lit_down", f'<shape {NS} android:shape="rectangle">\n    <corners android:bottomLeftRadius="100dp" android:bottomRightRadius="100dp" />\n'
      '    <gradient android:startColor="#00FFFFFF" android:endColor="#FFFFFFFF" android:angle="270" />\n</shape>')
write("drawable", "music_light", f'<shape {NS} android:shape="oval">\n    <size android:width="200dp" android:height="200dp" />\n'
      '    <gradient android:type="radial" android:gradientRadius="50%p" android:startColor="#4DFFFFFF" android:centerColor="#26FFFFFF" android:endColor="#00FFFFFF" />\n</shape>')

write("drawable", "music_cap", f'<shape {NS} android:shape="rectangle">\n    <corners android:bottomLeftRadius="100dp" android:bottomRightRadius="100dp" />\n    <solid android:color="#FFFFFF" />\n</shape>')
write("drawable", "music_cap_left", f'<shape {NS} android:shape="rectangle">\n    <corners android:topLeftRadius="100dp" android:bottomLeftRadius="100dp" />\n    <solid android:color="#FFFFFF" />\n</shape>')
write("drawable", "music_plain", f'<shape {NS} android:shape="rectangle">\n    <solid android:color="#FFFFFF" />\n</shape>')
# The icons MusicGlyphs draws, in a box of 48 of the boards' units.
GLYPHS = {
    "play": ("M-12.2 -14.6L14.8 0L-12.2 14.6Z", 4, None, 0),
    "pause": ("M-14.3 -17.1H-6.5V17.1H-14.3ZM6.5 -17.1H14.3V17.1H6.5Z", 2.6, None, 0),
    "next": ("M-13.15 -11.7L5.5 0L-13.15 11.7ZM12.3 -13.2H14.05V13.2H12.3Z", 3.2, None, 0),
    "prev": ("M13.15 -11.7L-5.5 0L13.15 11.7ZM-12.3 -13.2H-14.05V13.2H-12.3Z", 3.2, None, 0),
    "out": ("M0 9.4L9.8 17.2Q5.4 20 0 20Q-5.4 20 -9.8 17.2Z", 3,
            "M-14.63 13.64A20 20 0 1 1 14.63 13.64M-8.78 8.18A12 12 0 1 1 8.78 8.18M3.95 0A3.95 3.95 0 1 1 -3.95 0A3.95 3.95 0 1 1 3.95 0Z", 2.9),
    "buds": ("M-6.07 -19.2A8.7 8.7 0 1 0 -15 -4.3A10 10 0 0 1 -6.07 -19.2ZM-11.73 -12.45A6.5 7.7 30 1 1 -0.47 -5.95A6.5 7.7 30 1 1 -11.73 -12.45ZM-6.27 -9.14A2 3.7 28 1 0 -2.73 -7.26A2 3.7 28 1 0 -6.27 -9.14ZM6 -9.3A8.7 8.7 0 1 1 14.7 5.4A10 10 0 0 0 6 -9.3ZM0.37 3.99A6.5 7.7 -30 1 1 11.63 -2.51A6.5 7.7 -30 1 1 0.37 3.99ZM2.53 2.84A2 3.7 -28 1 0 6.07 0.96A2 3.7 -28 1 0 2.53 2.84Z",
             0, None, 0),
    "phones": ("M-17 5H-12.5V14H-17ZM12.5 5H17V14H12.5Z", 4, "M-16.4 6V-1.5A16.4 16.4 0 0 1 16.4 -1.5V6", 3),
}
STEMS = "M-17.2 -2.2Q-13 0.4 -8.4 0.2V8.3A4.4 4.4 0 0 1 -17.2 8.3ZM8.4 10.2Q13 9.6 17.1 7.7V18.2A4.35 4.35 0 0 1 8.4 18.2Z"
for name, (fill, round_, lines, stroke) in GLYPHS.items():
    line = (f'\n        <path android:pathData="{lines}" android:strokeColor="#FFFFFF" android:strokeWidth="{stroke}" android:strokeLineCap="round" />' if lines else "")
    if name == "buds":
        line = f'\n        <path android:pathData="{STEMS}" android:fillColor="#40FFFFFF" />'
    write("drawable", f"ic_music_{name}", f'''<vector {NS} android:width="24dp" android:height="24dp" android:viewportWidth="48" android:viewportHeight="48">
    <group android:translateX="24" android:translateY="24">
        <path android:pathData="{fill}" android:fillColor="#FFFFFF" android:strokeColor="#FFFFFF" android:strokeWidth="{round_}" android:strokeLineJoin="round" />{line}
    </group>
</vector>''')

# ------------------------------------------------------------------ play and pause


def glyph(name, scale=1.0, alpha=1):
    d, _, _, _ = GLYPHS[name]
    return f'''            <group android:name="{name}" android:translateX="24" android:translateY="24" android:scaleX="{scale}" android:scaleY="{scale}">
                <path android:name="{name}_path" android:pathData="{d}" android:fillColor="#FFFFFF" android:strokeColor="#FFFFFF" android:strokeWidth="{GLYPHS[name][1]}" android:strokeLineJoin="round" android:fillAlpha="{alpha}" android:strokeAlpha="{alpha}" />
            </group>'''


def target(name, *moves):
    """What happens to one part of a vector: (property, from, to, ms, wait)."""
    sets = "\n".join(f'            <objectAnimator android:propertyName="{p}" android:valueFrom="{a}" android:valueTo="{b}" android:valueType="floatType" android:duration="{ms}" android:startOffset="{wait}" android:interpolator="{EASE}" />'
                     for p, a, b, ms, wait in moves)
    return f'''    <target android:name="{name}">
        <aapt:attr name="android:animation"><set>
{sets}
        </set></aapt:attr>
    </target>'''


def moving(name, vector, *targets):
    write("drawable", name, f'''<animated-vector {NS} xmlns:aapt="http://schemas.android.com/aapt">
    <aapt:attr name="android:drawable">
{vector}
    </aapt:attr>
{chr(10).join(targets)}
</animated-vector>''')


for old, new in (("play", "pause"), ("pause", "play")):
    moving(f"music_{old}_to_{new}", f'''        <vector android:width="24dp" android:height="24dp" android:viewportWidth="48" android:viewportHeight="48">
{glyph(old)}
{glyph(new, .35, 0)}
        </vector>''',
           target(old, ("scaleX", 1, .35, 170, 0), ("scaleY", 1, .35, 170, 0)), target(f"{old}_path", ("fillAlpha", 1, 0, 150, 0), ("strokeAlpha", 1, 0, 150, 0)),
           target(new, ("scaleX", .35, 1, 240, 50), ("scaleY", .35, 1, 240, 50)), target(f"{new}_path", ("fillAlpha", 0, 1, 170, 50), ("strokeAlpha", 0, 1, 170, 50)))
write("drawable", "music_toggle", f'''<animated-selector {NS}>
    <item android:id="@+id/music_on" android:drawable="@drawable/ic_music_pause" android:state_checked="true" />
    <item android:id="@+id/music_off" android:drawable="@drawable/ic_music_play" />
    <transition android:fromId="@id/music_off" android:toId="@id/music_on" android:drawable="@drawable/music_play_to_pause" />
    <transition android:fromId="@id/music_on" android:toId="@id/music_off" android:drawable="@drawable/music_pause_to_play" />
</animated-selector>''')
write("drawable", "music_toggle_box", f'<!-- The icon in the middle of the round button. -->\n<inset {NS} android:drawable="@drawable/music_toggle" android:inset="21.2%" />')
write("drawable", "music_toggle_box_panel", f'<!-- The same on the 2x2, where it is smaller and has no disc round it. -->\n<inset {NS} android:drawable="@drawable/music_toggle" android:inset="25.7%" />')


def light(alpha, scale):
    return f'''        <vector android:name="all" android:width="150dp" android:height="150dp" android:viewportWidth="100" android:viewportHeight="100" android:alpha="{alpha}">
            <group android:name="disc" android:pivotX="50" android:pivotY="50" android:scaleX="{scale}" android:scaleY="{scale}">
                <path android:pathData="M50 0A50 50 0 1 1 50 100A50 50 0 1 1 50 0Z">
                    <aapt:attr name="android:fillColor"><gradient android:type="radial" android:centerX="50" android:centerY="50" android:gradientRadius="50" android:startColor="#4DFFFFFF" android:centerColor="#26FFFFFF" android:endColor="#00FFFFFF" /></aapt:attr>
                </path>
            </group>
        </vector>'''


moving("music_glow_on", light(0, .35), target("all", ("alpha", 0, 1, 90, 0)), target("disc", ("scaleX", .35, 1, 260, 0), ("scaleY", .35, 1, 260, 0)))
moving("music_glow_off", light(1, 1), target("all", ("alpha", 1, 0, 460, 40)), target("disc", ("scaleX", 1, 1.25, 500, 0), ("scaleY", 1, 1.25, 500, 0)))
for name, a in (("music_glow_full", 1), ("music_glow_none", 0)):
    write("drawable", name, light(a, 1).strip().replace("<vector ", f'<vector {NS} xmlns:aapt="http://schemas.android.com/aapt" ', 1))
write("drawable", "music_glow", f'''<animated-selector {NS}>
    <item android:id="@+id/music_down" android:drawable="@drawable/music_glow_full" android:state_pressed="true" />
    <item android:id="@+id/music_up" android:drawable="@drawable/music_glow_none" />
    <transition android:fromId="@id/music_up" android:toId="@id/music_down" android:drawable="@drawable/music_glow_on" />
    <transition android:fromId="@id/music_down" android:toId="@id/music_up" android:drawable="@drawable/music_glow_off" />
</animated-selector>''')
write("drawable", "music_glow_box", f'<!-- The light under a finger, much larger than the button. -->\n<inset {NS} android:drawable="@drawable/music_glow" android:inset="-113%" />')
