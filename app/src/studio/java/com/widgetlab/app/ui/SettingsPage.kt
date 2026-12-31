package com.widgetlab.app.ui

import com.itos.coui.layout.CouiPageDefaults
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.BuildConfig
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.SystemMaterial
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.HelperInstaller
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.update.AppUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * How every widget looks, seen on the wallpaper as it is picked, then what keeps them going: each
 * row says how things stand, and has a button only where something needs doing.
 */
@Composable
internal fun SettingsPage(resumeTick: Int, scroll: ScrollState, padding: PaddingValues, onAbout: () -> Unit, onLanguage: (String) -> Unit) {
    val ctx = LocalContext.current
    val helper = remember(resumeTick, HelperInstaller.reports) { WidgetHelper.state(ctx) }
    val ready = helper == WidgetHelper.State.READY
    Column(
        Modifier.fillMaxSize().couiVerticalScroll(scroll)
            .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + BOTTOM_CLEARANCE),
    ) {
        LookSettings(resumeTick)
        Group(colors = pageColors()) {
            // First while it needs something doing.
            if (!ready) {
                HelperLine(helper)
                Divider()
            }
            // About the helper's own work and access, so there is nothing to say without one.
            if (ready || helper == WidgetHelper.State.OUTDATED) {
                UpdatesLine(resumeTick)
                Divider()
            }
            if (ready) {
                PermissionsLine(resumeTick)
                Divider()
                HelperLine(helper)
                Divider()
            }
            LanguageLine(onLanguage)
            Divider()
            val newer = AppUpdate.release
            Line(
                tr("About WidgetLab"),
                when {
                    newer != null -> tr("{0} available", newer.version)
                    AppUpdate.checkedAt > 0 && !AppUpdate.checkFailed -> tr("Version {0}, up to date", BuildConfig.VERSION_NAME)
                    else -> tr("Version {0}", BuildConfig.VERSION_NAME)
                },
                onClick = onAbout, lead = { Disc(Glyphs.Spark) }, tail = { Arrow() },
            )
        }
    }
}

// ---------------------------------------------------------------- the look

/** The three looks and, for Live Blur, its glass, under a widget that wears what is picked. */
@Composable
private fun LookSettings(resumeTick: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var look by remember { mutableStateOf(AppSettings.look(ctx)) }
    var variation by remember { mutableStateOf(AppSettings.variation(ctx)) }
    val blur = remember(resumeTick) { SystemMaterial.blurState(ctx) }
    val values by produceState(SAMPLES) { value = withContext(Dispatchers.Default) { WidgetHelper.values(ctx) } }
    val system = remember { Presets.all.first { it.id == "system_stats" } }
    val size = remember { sizeOf(ctx, 2, 2) }
    Column(Modifier.padding(horizontal = EDGE_PAD), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CompositionLocalProvider(LocalWallDrop provides WALL_DROP) {
            Box(
                Modifier.fillMaxWidth().height(152.dp).clip(RoundedCornerShape(24.dp)).wallpaperBehind().clearAndSetSemantics { }, contentAlignment = Alignment.Center,
            ) { OnWall(system, 2, 132f / size.heightDp, Shown(values, look, variation)) }
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in WidgetLook.entries) LookCard(option, option == look, Modifier.weight(1f)) {
                if (option == look) return@LookCard
                view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                look = option
                AppSettings.setLook(ctx, option)
                scope.launch { WidgetHelper.updateAll(ctx) }
            }
        }
        AnimatedVisibility(look == WidgetLook.LIVE_BLUR) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassRow(variation) { picked ->
                    variation = picked
                    AppSettings.setVariation(ctx, picked)
                    scope.launch { WidgetHelper.updateAll(ctx) }
                }
                if (blur != SystemMaterial.Reason.ON) BlurOffNotice(blur)
            }
        }
    }
}

@Composable
private fun LookCard(look: WidgetLook, on: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val ctx = LocalContext.current
    val dark = CouiTheme.isDark
    val t = tones()
    Card(modifier.border(2.dp, if (on) t.blue else Color.Transparent, CouiPageDefaults.shape)) { Column(
        Modifier.fillMaxWidth().choice(on, onPick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val inside = Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(16.dp))
        when (look) {
            WidgetLook.LIVE_BLUR -> LensPicture(GlassVariation.FOLDER, 12.dp, inside, 40.dp)
            WidgetLook.DYNAMIC_COLOR -> Box(inside.background(Color(0xFF3D74D9)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(40.dp).background(Color(AppSettings.tileColor(ctx, look, dark) ?: 0), RoundedCornerShape(12.dp)))
            }
            WidgetLook.SOLID -> Box(inside.background(if (dark) Color(0xFF3A3A3D) else Color(0xFFD5D7DB)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(40.dp).background(if (dark) Color.Black else Color.White, RoundedCornerShape(12.dp)))
            }
        }
        Words(look.title, 12, Modifier.padding(top = 6.dp), if (on) t.blue else t.ink, bold = true, align = TextAlign.Center, maxLines = 2)
    } }
}

/** Live Blur's materials, each over the same patch of wallpaper. */
@Composable
private fun GlassRow(selected: GlassVariation, onPick: (GlassVariation) -> Unit) = Row(Modifier.fillMaxWidth().selectableGroup()) {
    for (v in GlassVariation.entries) {
        val on = v == selected
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).choice(on) { onPick(v) }.padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Ringed(on, 16.dp) { LensPicture(v, 9.dp, Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)), 30.dp) }
            Words(v.title, 12, color = if (on) tones().blue else tones().ink, bold = on, maxLines = 1)
        }
    }
}

/**
 * Said under Live Blur when the phone is not drawing its blur. That is the launcher's, so without
 * it a widget still shows the wallpaper, just not blurred, which looks like a bug unless we say so.
 */
@Composable
private fun BlurOffNotice(reason: SystemMaterial.Reason) {
    val ctx = LocalContext.current
    val t = tones()
    val saving = reason == SystemMaterial.Reason.POWER_SAVING
    Card(fill = t.amberBg) { Row(
        Modifier.fillMaxWidth().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Words(
                when (reason) {
                    SystemMaterial.Reason.POWER_SAVING -> tr("Blur is paused by battery saver")
                    SystemMaterial.Reason.UNSUPPORTED -> tr("This phone's launcher does not blur widgets")
                    else -> tr("Blur is turned off on this phone")
                }, 14, bold = true,
            )
            Words(
                when (reason) {
                    SystemMaterial.Reason.POWER_SAVING -> tr("Your wallpaper shows sharp until battery saver ends.")
                    SystemMaterial.Reason.UNSUPPORTED ->
                        tr("Your wallpaper shows sharp, and there is nothing to switch on. Dynamic Color or Solid will look better here.")
                    else -> tr("Your wallpaper shows sharp. A heavier material covers more of it.")
                }, 12,
            )
        }
        if (saving) PillButton(tr("Open"), says = tr("Open battery saver")) {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
        }
    } }
}

// ---------------------------------------------------------------- what keeps the widgets going

/** Whether the helper is on the phone, and the way to install it. */
@Composable
private fun HelperLine(state: WidgetHelper.State) {
    val ctx = LocalContext.current
    val t = tones()
    val version = remember(state) { runCatching { ctx.packageManager.getPackageInfo(Bridge.HELPER, 0).versionName }.getOrNull().orEmpty() }
    val ready = state == WidgetHelper.State.READY
    Line(
        tr("Helper"),
        when (state) {
            WidgetHelper.State.READY -> tr("Version {0}, working. Removing it removes your widgets too.", version)
            WidgetHelper.State.MISSING -> tr("Draws your widgets. Without it you can only look around.")
            WidgetHelper.State.OUTDATED -> tr("Version {0} is too old. Your widgets stay, but you can't add more or change their look.", version)
            WidgetHelper.State.FOREIGN -> tr("Another app uses the helper's name, so it can't be installed.")
        },
        lead = { if (ready) Disc(Glyphs.Check, t.greenBg, t.green) else Disc(Glyphs.Widgets, t.amberBg, t.amber) },
        tail = when (state) {
            WidgetHelper.State.MISSING -> ({ PillButton(tr("Install"), says = tr("Install helper")) { HelperInstaller.nudge() } })
            WidgetHelper.State.OUTDATED -> ({ PillButton(tr("Update"), says = tr("Update the widget helper")) { HelperInstaller.nudge() } })
            else -> null
        },
    )
}

@Composable
private fun UpdatesLine(resumeTick: Int) {
    val ctx = LocalContext.current
    val t = tones()
    val free = remember(resumeTick) { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(Bridge.HELPER) }
    // ColorOS keeps "Allow background activity" and "Allow auto launch" under App info → Battery
    // usage. A phone (or simulator) with no App info screen gets nothing rather than a crash.
    val open = {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${Bridge.HELPER}"))) }
        Unit
    }
    if (free) Line(tr("Background updates"), tr("Widgets refresh on time"), onClick = open, lead = { Disc(Glyphs.Check, t.greenBg, t.green) }, tail = { Arrow() })
    else Line(
        tr("Background updates"), tr("ColorOS can hold them back. In Battery\u00A0usage, allow background activity and auto launch."),
        lead = { Disc(Glyphs.Bell, t.amberBg, t.amber) }, tail = { PillButton(tr("Fix"), says = tr("Fix background updates"), onClick = open) },
    )
}

@Composable
private fun PermissionsLine(resumeTick: Int) {
    val ctx = LocalContext.current
    val held by produceState<Map<Access, Boolean>>(emptyMap(), resumeTick) { value = withContext(Dispatchers.IO) { Access.all(ctx) } }
    Line(
        tr("Permissions"), if (held.isEmpty()) null else tr("{0} of {1} allowed", held.values.count { it }, held.size),
        onClick = { Permissions.open() }, lead = { Disc(Glyphs.Shield) }, tail = { Arrow() },
    )
}

@Composable
private fun LanguageLine(onLanguage: (String) -> Unit) {
    val ctx = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    val choice = remember(Lang.current, picking) { Lang.choice(ctx) }
    val phones = remember { Lang.ofPhone(ctx) }
    Line(
        tr("Language"), if (choice == Lang.PHONE) tr("Same as your phone, {0}", Lang.nameOf(phones)) else Lang.nameOf(choice),
        onClick = { picking = true }, lead = { Disc(Glyphs.Language) }, tail = { Arrow() },
    )
    SingleChoiceDialog(
        visible = picking, onDismissRequest = { picking = false }, title = tr("Language"),
        items = listOf(CouiSingleChoiceItem(Lang.PHONE, tr("Phone language ({0})", Lang.nameOf(phones)))) +
            Lang.all(ctx).map { CouiSingleChoiceItem(it, Lang.nameOf(it)) },
        selectedValue = choice,
        onItemSelected = {
            picking = false
            onLanguage(it)
        },
        material = null,
    )
}
