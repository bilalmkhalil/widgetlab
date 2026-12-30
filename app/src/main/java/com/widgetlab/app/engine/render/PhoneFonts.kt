package com.widgetlab.app.engine.render

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.core.graphics.PathParser
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.math.min

/**
 * The fonts and digits ColorOS's own clocks are set in, read from the phone and never packed with the app.
 * On a phone without them each has something to stand in for it.
 */
object PhoneFonts {
    private const val CLOCK = "com.coloros.alarmclock"
    private const val CARDS = "com.alarmclock.quick.rpk"
    private val DIGIT = Regex("""^cards/(card[456])/common17/OS17/(icon-number(?:-duoble)?)/num-(\d|risk)\.svg$""")
    /** The outline of a digit; the clip round it is a path too, but has no `d` of its own to match. */
    private val OUTLINE = Regex("""<path[^>]*?\sd="([^"]+)"""")

    @Volatile private var app: Context? = null

    /** What all widget text is set in where it is not the phone's default: the test build's stand-in for ColorOS. */
    @Volatile internal var plain: Typeface? = null

    fun start(context: Context) {
        app = context.applicationContext
        // Read ahead: a drawing that needs them would have to wait for it.
        Thread { digits }.apply { priority = Thread.MIN_PRIORITY }.start()
    }

    /**
     * What widget text is set in, at [weight]. ColorOS takes 200 off all that is bold in an app that
     * is not of its own style. That is WidgetLab, not the helper, so without this a preview would be
     * thinner than its widget.
     */
    internal fun sans(weight: Int): Typeface {
        val w = if (weight < 600 || !thinned) weight else if (weight < 700) 599 else min(weight + 200, 1000)
        return Typeface.create(plain ?: Typeface.DEFAULT, w, false)
    }

    /** Whether it does so here: 599 is not bold yet and is left alone, so 600 would come out narrower than it. */
    private val thinned: Boolean by lazy {
        fun wide(w: Int) = Paint().apply { textSize = 1000f; typeface = Typeface.create(Typeface.DEFAULT, w, false) }.measureText("Hamburg 0123")
        wide(600) < wide(599) * 0.995f
    }

    /** Android's own serif, from its file: asked for by name, ColorOS gives its plain font instead. */
    internal val roman: Typeface by lazy {
        runCatching { Typeface.Builder(File("/system/fonts/NotoSerif-Bold.ttf")).build() }.getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }

    /** Android's own typeface with every letter of one width, from its file for the same reason. It comes in one weight. */
    internal val mono: Typeface by lazy {
        runCatching { Typeface.Builder(File("/system/fonts/DroidSansMono.ttf")).build() }.getOrNull() ?: Typeface.MONOSPACE
    }

    /**
     * The tall digits of the Weather clock at one of its sizes, "0" to "9" and ":", in the units of
     * their own pictures. They are drawings in a card inside the phone's Clock app, not a font.
     * Null where there is no such app or it no longer has them.
     */
    internal fun tall(set: String): Map<Char, Path>? = digits?.get(set)?.takeIf { it.size == 11 }

    private val digits: Map<String, Map<Char, Path>>? by lazy {
        runCatching {
            val sets = HashMap<String, HashMap<Char, Path>>()
            ZipInputStream(app!!.createPackageContext(CLOCK, 0).assets.open(CARDS).buffered()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { e ->
                    val (card, set, name) = DIGIT.find(e.name)?.destructured ?: return@forEach
                    val shape = Path()
                    OUTLINE.findAll(zip.readBytes().decodeToString()).forEach { shape.addPath(PathParser.createPathFromPathData(it.groupValues[1])) }
                    sets.getOrPut("$card/$set") { HashMap() }[if (name == "risk") ':' else name[0]] = shape
                }
            }
            sets
        }.getOrNull()
    }
}
