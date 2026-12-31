package com.widgetlab.app.ui

import com.itos.coui.progressbar.ProgressBar
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.itos.coui.scroll.couiVerticalScroll
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.HelperInstaller
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.update.WhatsNew
import kotlinx.coroutines.launch
import java.io.File

/** Left out of Android's backups, so that installing again welcomes again. */
private fun mark(ctx: Context) = File(ctx.noBackupFilesDir, "welcomed")

/** A new install that has not been past this page. Those from before there was one had chosen a language. */
private fun due(ctx: Context) = !mark(ctx).exists() && WhatsNew.newInstall(ctx) && !Lang.chosen(ctx)

/**
 * The first thing a new install shows: what WidgetLab does, the language, and the helper that has to
 * come first. It gives way by itself once that is there. True while it is up.
 */
@Composable
internal fun welcomePage(resumeTick: Int, onLanguage: (String) -> Unit): Boolean {
    val ctx = LocalContext.current
    var up by rememberSaveable { mutableStateOf(due(ctx)) }
    if (!up) return false
    val scope = rememberCoroutineScope()
    val state = remember(resumeTick, HelperInstaller.reports) { WidgetHelper.state(ctx) }
    val ready = state == WidgetHelper.State.READY
    var went by rememberSaveable { mutableStateOf(ready) }
    fun done() {
        runCatching { mark(ctx).writeText("") }
        // Never tapped, it stays with the phone's.
        if (!Lang.chosen(ctx)) Lang.choose(ctx, Lang.PHONE)
        up = false
    }
    // Straight on once the helper has come in; one that was there from the start is said first.
    LaunchedEffect(ready) { if (ready && !went) done() }
    BackHandler { done() }
    WallpaperUnderStatusBar()
    var foot by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(pageColors().background).swallow()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wall = (maxHeight * 0.45f).coerceIn(280.dp, 420.dp)
            Column(Modifier.fillMaxSize().couiVerticalScroll(rememberScrollState())) {
                CompositionLocalProvider(LocalWallDrop provides 120.dp) { Showpiece(Modifier.fillMaxWidth().height(wall)) }
                Languages(onLanguage)
                Column(Modifier.padding(horizontal = TEXT_PAD), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageName(tr("Live widgets for your Home screen"))
                    Reading(tr("A small helper draws them and keeps them up to date. It comes with WidgetLab and has no icon of its own."))
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(tr("Install helper"), tr("Permissions"), tr("First widget")).forEachIndexed { i, name ->
                            Step(i + 1, name, i == 0 || (i == 1 && ready), Modifier.weight(1f))
                        }
                    }
                    HelperInstaller.problem?.let { Words(it, 14, Modifier.padding(top = 8.dp), tones().amber) }
                }
                Gap(with(LocalDensity.current) { foot.toDp() })
            }
        }
        FootBar(Modifier.align(Alignment.BottomCenter).onSizeChanged { foot = it.height }, gap = 0.dp) {
            if (ready || state == WidgetHelper.State.FOREIGN) MainButton(tr("Continue")) { done() }
            else MainButton(if (HelperInstaller.working) tr("Preparing…") else tr("Install helper"), enabled = !HelperInstaller.working) {
                went = false
                scope.launch { startInstall(ctx) }
            }
            if (!ready) QuietButton(tr("Look around first")) { done() }
        }
    }
    return true
}

/** Three widgets as they would sit on a Home screen, from made-up readings. */
@Composable
private fun Showpiece(modifier: Modifier) {
    val ctx = LocalContext.current
    val shown = remember { Shown.of(ctx, emptyMap()) }.let { Shown(SAMPLES, it.look, it.variation) }
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).wallpaperBehind().clearAndSetSemantics { }
            .padding(top = topInset() + 8.dp, bottom = 20.dp, start = TEXT_PAD, end = TEXT_PAD),
        contentAlignment = Alignment.Center,
    ) {
        val (two, four) = remember { sizeOf(ctx, 2, 2) to sizeOf(ctx, 4, 2) }
        val gap = four.widthDp - 2 * two.widthDp
        val fit = minOf(maxWidth.value / four.widthDp, maxHeight.value / (four.heightDp + two.heightDp + gap))
        fun design(id: String) = Presets.find(id) ?: Presets.battery
        Column(verticalArrangement = Arrangement.spacedBy((gap * fit).dp)) {
            OnWall(design("day_arc"), 4, fit, shown)
            Row(horizontalArrangement = Arrangement.spacedBy((gap * fit).dp)) {
                OnWall(design("storage_ruler"), 2, fit, shown)
                OnWall(design("steps"), 2, fit, shown)
            }
        }
    }
}

/** The phone's own language, or any there is by its own name. A tap changes the app at once, this page with it. */
@Composable
private fun Languages(onLanguage: (String) -> Unit) {
    val ctx = LocalContext.current
    val all = remember { Lang.all(ctx) }
    if (all.size < 2) return Gap(20.dp)
    var choice by remember { mutableStateOf(Lang.choice(ctx)) }
    fun pick(code: String) {
        choice = code
        onLanguage(code)
    }
    Row(
        Modifier.selectableGroup().horizontalScroll(rememberScrollState()).padding(horizontal = EDGE_PAD, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Glyph(Glyphs.Language, tr("Language"), Modifier.padding(start = 8.dp, end = 4.dp).size(20.dp), tint = tones().sub)
        ChoiceChip(tr("Phone language"), choice == Lang.PHONE) { pick(Lang.PHONE) }
        for (code in all) ChoiceChip(Lang.nameOf(code), choice == code) { pick(code) }
    }
}

@Composable
private fun Step(n: Int, name: String, on: Boolean, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val t = tones()
    ProgressBar(modifier = Modifier.fillMaxWidth().clearAndSetSemantics { }, progress = if (on) 1f else 0f, playing = false, showConicLight = false, color = t.button)
    Words("$n. $name", 12, color = if (on) t.ink else t.sub, bold = true)
}
