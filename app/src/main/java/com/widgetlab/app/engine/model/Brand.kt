package com.widgetlab.app.engine.model

/**
 * The one accent every widget is drawn in.
 *
 * Before this there was no such thing: a design's accent defaulted to "auto", which meant the
 * colour was read off whatever wallpaper happened to be set, so the same widget was salmon on
 * one phone and green on another and the set had no look of its own. The Cores widget was the
 * exception, naming this blue outright, and it was the one that looked designed. So the
 * exception became the rule.
 *
 * Two weights, because one colour cannot carry on both backgrounds. [BLUE] is for the dark
 * tile and for live blur, where the ROM keeps the wallpaper dark behind the glass. [BLUE_LIGHT]
 * is the same hue with the weight it needs on a white tile: 5.7:1 against white, where [BLUE]
 * manages 3.7:1 and is fine for a bar or a dial but thin for a line of text.
 *
 * A design can still set `accent = "auto"` to follow the wallpaper. None do, and a new one
 * should not without a reason -- that is the setting it is now the exception to.
 */
object Brand {
    /** On dark tiles and on live blur. */
    const val BLUE = "#FF3380FF"

    /** The same blue at the weight it needs to carry on a white tile. */
    const val BLUE_LIGHT = "#FF1A62D6"

    /** The track a dial or a bar is drawn on, under [BLUE]. */
    const val TRACK = "#FF8CA6C4"

    /** The same, under [BLUE_LIGHT]. */
    const val TRACK_LIGHT = "#FF64748B"
}
