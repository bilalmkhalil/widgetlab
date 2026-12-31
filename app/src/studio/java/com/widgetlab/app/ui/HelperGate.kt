package com.widgetlab.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import com.itos.coui.sheet.BottomSheet
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.helper.Adding
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.HelperInstaller
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.helper.WidgetHelper.State
import kotlinx.coroutines.launch

/**
 * The pop-up that gets the widget helper onto the phone: over the catalog the first time WidgetLab
 * opens, when an update brings a newer helper, and whenever something needs one that is not there.
 * [hold] keeps it back while something else is in front, and with [welcomed], where the first page has just said it, it waits to be asked for. [onReady] is called when the helper has just come in with choices saved in it.
 */
@Composable
internal fun HelperGate(resumeTick: Int, hold: Boolean, welcomed: Boolean, onReady: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(resumeTick, HelperInstaller.reports) { WidgetHelper.state(ctx) }
    // Put away until something asks for the helper again.
    var put by rememberSaveable { mutableStateOf(welcomed) }
    var woken by rememberSaveable { mutableStateOf(false) }
    val nudges = HelperInstaller.nudges
    LaunchedEffect(nudges) { if (nudges > 0) put = false }

    LaunchedEffect(state, resumeTick) {
        if (state == State.READY) {
            val came = WidgetHelper.import(ctx)
            if (!came && WidgetHelper.needsImport(ctx)) {
                // Coming back from the wake runs this again, so it is tried once and then said.
                if (!woken) {
                    woken = true
                    WidgetHelper.wake(ctx)
                } else toast(ctx, tr("WidgetLab Helper isn't answering. Allow it to auto launch in the phone's settings."))
                return@LaunchedEffect
            }
            WidgetHelper.updateAll(ctx)
            if (came) onReady()
            // A widget that was waiting for the helper goes on its way.
            Adding.resume(ctx)
        }
    }
    // Back from Android's "install unknown apps" page: carry on with what was asked for.
    LaunchedEffect(resumeTick) {
        HelperInstaller.returned()
        if (waiting(ctx) && HelperInstaller.allowed(ctx)) {
            wait(ctx, false)
            if (WidgetHelper.state(ctx) != State.READY) HelperInstaller.install(ctx)
        }
    }
    val question = HelperInstaller.question
    LaunchedEffect(question) {
        if (question != null) {
            HelperInstaller.asked()
            runCatching { ctx.startActivity(question) }.onFailure { HelperInstaller.returned() }
        }
    }

    val allowed = remember(resumeTick) { HelperInstaller.allowed(ctx) }
    val up = !hold && state != State.READY && !put
    val visible = remember { mutableStateOf(false) }
    LaunchedEffect(up) { visible.value = up }
    fun close() {
        put = true
        Adding.drop(ctx)
    }
    // What was said stays on the sheet while it slides away, with the helper already there.
    var said by remember { mutableStateOf(state) }
    if (state != State.READY && said != state) said = state
    var wish by remember { mutableStateOf(Adding.waiting) }
    if (up) wish = Adding.waiting
    val wanted = wish?.let { Presets.find(it.design)?.title }
    BottomSheet(
        visible = visible, onDismissRequest = { close(); visible.value = false }, showDragHandle = true, colors = sheetColors(cardColor()), material = null,
    ) {
        Column(Modifier.padding(top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            when (said) {
                State.FOREIGN -> SheetHead(
                    Glyphs.Widgets, tr("The helper can't be installed"),
                    tr("Another app on this phone already uses the helper's name, so Android won't install it.\n" + "You can look around, but not add widgets."),
                    tones().amberBg, tones().amber,
                )
                State.OUTDATED -> SheetHead(
                    Glyphs.Widgets, tr("Update the widget helper"),
                    tr("This version of WidgetLab brings a newer WidgetLab Helper, the small app that draws your widgets.\n" + "Your widgets and settings stay as they are."),
                )
                else -> SheetHead(
                    Glyphs.Widgets, if (wanted != null) tr("Install the helper to add {0}", wanted) else tr("Add the widget helper"),
                    tr("WidgetLab Helper is a small app that draws your widgets. Without it you can look around, but not add any."),
                )
            }
            if (said != State.FOREIGN) {
                val steps = buildList {
                    if (!allowed) add(tr("Let WidgetLab install apps") to tr("Android asks this once. Switch it on, then come back."))
                    add(
                        if (said == State.OUTDATED) tr("Update WidgetLab Helper") to tr("It comes with WidgetLab, so nothing is downloaded.")
                        else tr("Install WidgetLab Helper") to tr("It comes with WidgetLab, so nothing is downloaded."),
                    )
                    if (wanted != null) add(tr("Add {0}", wanted) to tr("Your style and size are kept."))
                }
                Column(Modifier.padding(horizontal = TEXT_PAD), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    steps.forEachIndexed { i, (what, how) -> Numbered(i + 1, what, how) }
                    HelperInstaller.problem?.let { Words(it, 14, color = tones().amber) }
                }
            }
            Column(Modifier.padding(horizontal = EDGE_PAD), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (said == State.FOREIGN) MainButton(tr("OK")) { close() }
                else {
                    MainButton(
                        when {
                            HelperInstaller.working -> tr("Preparing…")
                            said == State.OUTDATED -> tr("Update helper")
                            else -> tr("Install helper")
                        }, enabled = !HelperInstaller.working,
                    ) { scope.launch { startInstall(ctx) } }
                    QuietButton(tr("Not now")) { close() }
                }
            }
        }
    }
}

@Composable
private fun Numbered(n: Int, what: String, how: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val t = tones()
    Box(Modifier.size(28.dp).background(t.tint, CircleShape), contentAlignment = Alignment.Center) { Words("$n", 14, color = t.blue, bold = true) }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Words(what, 14, bold = true)
        Words(how, 12, color = t.sub)
    }
}

/** Hands the helper to Android, by way of its page for letting WidgetLab install apps where that is needed first. */
internal suspend fun startInstall(ctx: Context) {
    if (!HelperInstaller.allowed(ctx)) {
        wait(ctx, true)
        if (runCatching { ctx.startActivity(HelperInstaller.allowIntent()) }.isSuccess) return
        // No such page on this phone; Android's own question covers it then.
        wait(ctx, false)
    }
    HelperInstaller.install(ctx)
}

// Kept on disk, not in memory: Android may close WidgetLab while its own page is in front.
private fun flags(ctx: Context) = ctx.getSharedPreferences("helper", Context.MODE_PRIVATE)
private fun wait(ctx: Context, on: Boolean) =
    flags(ctx).edit().putLong("install_asked", if (on) System.currentTimeMillis() else 0L).apply()
private fun waiting(ctx: Context) =
    System.currentTimeMillis() - flags(ctx).getLong("install_asked", 0L) in 0..10 * 60_000L
