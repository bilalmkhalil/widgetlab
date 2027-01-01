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
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.CouiPageDefaults
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.HelperInstaller
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.helper.WidgetHelper.State
import kotlinx.coroutines.launch

/**
 * The pop-up that gets the widget helper onto the phone: over the catalog the first time WidgetLab
 * opens, when an update brings a newer helper, and whenever something needs one that is not there.
 * [hold] keeps it back while something else is in front. [onReady] is called when the helper has just come in with choices saved in it.
 * True while it is up.
 */
@Composable
internal fun helperGate(resumeTick: Int, hold: Boolean, onReady: () -> Unit): Boolean {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = CouiPageDefaults.themeColors()
    val state = remember(resumeTick, HelperInstaller.reports) { WidgetHelper.state(ctx) }
    var put by rememberSaveable { mutableStateOf(false) }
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
            // Only what is not so already: drawing all of them each time WidgetLab opens kept the first choice waiting.
            WidgetHelper.updateAll(ctx, force = came)
            if (came) onReady()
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

    val update = state == State.OUTDATED
    val allowed = remember(resumeTick) { HelperInstaller.allowed(ctx) }
    val up = !hold && state != State.READY && !put
    Dialog(
        visible = up,
        onDismissRequest = { put = true },
        title = when (state) {
            State.OUTDATED -> tr("Update the widget helper")
            State.FOREIGN -> tr("The helper can't be installed")
            else -> tr("Add the widget helper")
        },
        confirmAction = if (state == State.FOREIGN) CouiDialogAction(tr("OK"), { put = true }) else CouiDialogAction(
            when {
                HelperInstaller.working -> tr("Preparing…")
                update -> tr("Update")
                else -> tr("Install")
            },
            {
                if (HelperInstaller.allowed(ctx)) scope.launch { HelperInstaller.install(ctx) }
                else {
                    wait(ctx, true)
                    if (runCatching { ctx.startActivity(HelperInstaller.allowIntent()) }.isFailure) {
                        wait(ctx, false)
                        // No such page on this phone; Android's own question covers it then.
                        scope.launch { HelperInstaller.install(ctx) }
                    }
                }
            },
            enabled = !HelperInstaller.working,
        ),
        dismissAction = if (state == State.FOREIGN) null else CouiDialogAction(tr("Not now"), { put = true }),
    ) {
        val what = when (state) {
            State.FOREIGN -> tr("Another app on this phone already uses the helper's name, so Android won't install it.\n" +
                "You can look around, but not add widgets.")
            State.OUTDATED -> tr("This version of WidgetLab brings a newer WidgetLab Helper, the small app that draws your widgets.\n" +
                "Your widgets and settings stay as they are.")
            else -> tr("WidgetLab Helper is a small app that comes with WidgetLab and draws your widgets.\n" +
                "Without it you can look around, but not add any. You can also install it later, in Settings.")
        }
        val next = if (state == State.FOREIGN || allowed) "" else
            "\n" + tr("Android first asks you to let WidgetLab install apps. Switch that on, then come back.")
        Column(Modifier.padding(horizontal = 24.dp)) { Lines(HelperInstaller.problem ?: (what + next), colors) }
    }
    return up
}

// Kept on disk, not in memory: Android may close WidgetLab while its own page is in front.
private fun flags(ctx: Context) = ctx.getSharedPreferences("helper", Context.MODE_PRIVATE)
private fun wait(ctx: Context, on: Boolean) =
    flags(ctx).edit().putLong("install_asked", if (on) System.currentTimeMillis() else 0L).apply()
private fun waiting(ctx: Context) =
    System.currentTimeMillis() - flags(ctx).getLong("install_asked", 0L) in 0..10 * 60_000L
