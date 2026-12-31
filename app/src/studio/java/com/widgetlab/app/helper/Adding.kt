package com.widgetlab.app.helper

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.widgetlab.app.engine.tr
import com.widgetlab.app.ui.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * A widget on its way to the Home screen: from the tap, through the helper's install where that has
 * to come first, and the launcher's own question, until it is there. The launcher only ever tells
 * the helper, so WidgetLab looks at what is on the Home screen for a new one of the design asked for.
 */
object Adding {
    data class Wish(val design: String, val columns: Int)

    /** Waiting for the helper; added as soon as that is there. */
    var waiting by mutableStateOf<Wish?>(null)
        private set
    /** Asked of the launcher, and not seen on the Home screen yet. */
    var asked by mutableStateOf<Wish?>(null)
        private set
    /** On the Home screen just now, to be told so. */
    var added by mutableStateOf<WidgetHelper.Placed?>(null)
        private set
    private var before: Set<Int> = emptySet()

    /** Asks for [design] to be put on the Home screen, [columns] wide. */
    suspend fun add(ctx: Context, design: String, columns: Int) {
        val wish = Wish(design, columns)
        if (WidgetHelper.state(ctx) != WidgetHelper.State.READY) {
            keep(ctx, wish)
            HelperInstaller.nudge()
            return
        }
        keep(ctx, null)
        val there = withContext(Dispatchers.IO) { WidgetHelper.placed(ctx) }
        before = there.orEmpty().map { it.id }.toSet()
        asked = if (there == null) null else wish
        if (WidgetHelper.requestPin(ctx, design, columns)) return
        asked = null
        toast(ctx, tr("Long-press your Home screen → Widgets → WidgetLab Helper"))
    }

    /** Looks for the widget for as long as the launcher's question may be up. For the screen in front. */
    suspend fun watch(ctx: Context) {
        repeat(LOOKS) {
            val wish = asked ?: return
            val new = withContext(Dispatchers.IO) { WidgetHelper.placed(ctx) }.orEmpty().lastOrNull { it.id !in before && it.design == wish.design }
            if (new != null) {
                asked = null
                added = new.copy(columns = wish.columns)
                return
            }
            delay(LOOK_EVERY)
        }
        asked = null
    }

    fun seen() { added = null }

    /** The helper has come: goes on with what was waiting for it. */
    suspend fun resume(ctx: Context) {
        val wish = waiting ?: kept(ctx) ?: return
        keep(ctx, null)
        if (WidgetHelper.state(ctx) == WidgetHelper.State.READY) add(ctx, wish.design, wish.columns)
    }

    /** The helper was turned down, so nothing is waiting for it. */
    fun drop(ctx: Context) = keep(ctx, null)

    // On disk too: Android may close WidgetLab while its own install page is in front.
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("helper", Context.MODE_PRIVATE)

    private fun keep(ctx: Context, wish: Wish?) {
        waiting = wish
        prefs(ctx).edit().run {
            if (wish == null) remove("wish") else putString("wish", "${wish.design} ${wish.columns} ${System.currentTimeMillis()}")
        }.apply()
    }

    private fun kept(ctx: Context): Wish? {
        val (design, columns, at) = prefs(ctx).getString("wish", null)?.split(' ')?.takeIf { it.size == 3 } ?: return null
        return Wish(design, columns.toInt()).takeIf { System.currentTimeMillis() - at.toLong() in 0..KEPT_FOR }
    }

    /** What was waiting when WidgetLab was closed, for its first screen. */
    fun load(ctx: Context) { waiting = kept(ctx) }

    private const val LOOKS = 120
    private const val LOOK_EVERY = 600L
    private const val KEPT_FOR = 10 * 60_000L
}
