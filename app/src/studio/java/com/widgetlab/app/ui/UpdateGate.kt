package com.widgetlab.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.Divider
import com.itos.coui.sheet.BottomSheet
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.itos.coui.progressbar.ProgressBar
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.BuildConfig
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.model.Brand
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.HelperInstaller
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.update.AppUpdate
import com.widgetlab.app.update.AppUpdate.Stage
import com.widgetlab.app.update.UpdateCheckWorker

internal const val RELEASES = "https://github.com/bilalmkhalil/widgetlab/releases"

/**
 * The pop-up that a newer WidgetLab is out: by itself when the app opens, from the notification,
 * and from tr("Check for updates"). It downloads the update and hands it to Android's own question.
 * [hold] keeps it back while something else is in front.
 */
@Composable
internal fun UpdateGate(resumeTick: Int, hold: Boolean) {
    val ctx = LocalContext.current
    val colors = pageColors()
    val release = AppUpdate.release
    val ready = remember(resumeTick, HelperInstaller.reports) { WidgetHelper.state(ctx) == WidgetHelper.State.READY }

    LaunchedEffect(resumeTick) {
        AppUpdate.returned()
        // Back from Android's "install unknown apps" page: carry on with what was asked for.
        if (waiting(ctx)) {
            wait(ctx, false)
            if (HelperInstaller.allowed(ctx)) AppUpdate.install(ctx)
        }
        AppUpdate.checkOnOpen(ctx)
    }
    val question = AppUpdate.question
    LaunchedEffect(question) {
        if (question != null) {
            AppUpdate.asked()
            runCatching { ctx.startActivity(question) }.onFailure { AppUpdate.returned() }
        }
    }

    // The helper's pop-up goes first, so this one waits for it unless it was asked for.
    val visible = !hold && release != null && AppUpdate.showing && (ready || AppUpdate.requests > 0)
    LaunchedEffect(visible, release) { if (visible && release != null) UpdateCheckWorker.seen(ctx, release.version) }

    // Asked once, when nothing else is in front: without it the notification can't be shown.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(ready, visible, hold) {
        val flags = flags(ctx)
        if (Build.VERSION.SDK_INT >= 33 && !hold && ready && !visible && !UpdateCheckWorker.mayNotify(ctx) && !flags.getBoolean("asked_notify", false)) {
            flags.edit().putBoolean("asked_notify", true).apply()
            runCatching { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    // After a tap on the notification: something to look at until the release has been read, and
    // an answer when there is nothing to show.
    val notice = AppUpdate.notice
    val looking = AppUpdate.looking
    val failed = AppUpdate.checkFailed && !looking
    Dialog(
        visible = !hold && (looking || notice != null) && !visible,
        onDismissRequest = { AppUpdate.dismissNotice() },
        title = tr("Update WidgetLab"),
        confirmAction = if (failed) CouiDialogAction(tr("Try again"), { AppUpdate.openFromNotification(ctx) })
            else CouiDialogAction(if (looking) tr("Close") else tr("OK"), { AppUpdate.dismissNotice() }),
        dismissAction = if (failed) CouiDialogAction(tr("Not now"), { AppUpdate.dismissNotice() }) else null,
    ) {
        SummaryText(notice ?: tr("Getting the new version's details…"), colors, Modifier.padding(horizontal = 24.dp))
    }

    val stage = AppUpdate.stage
    val problem = AppUpdate.problem
    val allowed = remember(resumeTick) { HelperInstaller.allowed(ctx) }
    val later = { if (stage == Stage.IDLE) AppUpdate.putOff(ctx) else AppUpdate.hide() }
    val sheet = remember { mutableStateOf(false) }
    LaunchedEffect(visible) { sheet.value = visible }
    // The release stays on the sheet while that slides away, though it has been put off by then.
    var said by remember { mutableStateOf(release) }
    if (release != null && said != release) said = release
    BottomSheet(
        visible = sheet, onDismissRequest = { later(); sheet.value = false }, showDragHandle = true, colors = sheetColors(cardColor()), material = null,
    ) {
        val r = said ?: return@BottomSheet
        val t = tones()
        val size = if (r.size > 0) "${r.size / 1_000_000} MB" else ""
        Column(Modifier.padding(top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            if (problem != null) {
                SheetHead(if (AppUpdate.offline) Glyphs.NoSignal else Glyphs.Down, tr("WidgetLab was not updated"), problem, t.amberBg, t.amber)
                Column {
                    Line(tr("Nothing has changed"), tr("You still have {0}, with all your widgets", BuildConfig.VERSION_NAME), sides = TEXT_PAD, lead = { Disc(Glyphs.Check) })
                    Divider()
                    if (size.isNotEmpty() && !AppUpdate.unusable) {
                        Line(tr("{0} to download", size), tr("It starts from the beginning"), sides = TEXT_PAD, lead = { Disc(Glyphs.Down) })
                        Divider()
                    }
                    Line(
                        tr("Download it from GitHub"), tr("Opens {0} in your browser", r.version), sides = TEXT_PAD, lead = { Disc(Glyphs.Out) }, tail = { Arrow() },
                        onClick = { openReleases(ctx) },
                    )
                }
            } else {
                Row(Modifier.padding(horizontal = TEXT_PAD), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    AppIcon(56.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PartName(tr("WidgetLab {0} is ready", r.version))
                        Reading((if (size.isEmpty()) "" else "$size. ") + tr("You have {0}.", BuildConfig.VERSION_NAME))
                    }
                }
                Column(Modifier.padding(horizontal = TEXT_PAD), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (stage == Stage.IDLE) {
                        for (line in points(r.notes)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Glyph(Glyphs.Check, null, Modifier.size(20.dp), tint = t.blue)
                                Words(line, 14, Modifier.weight(1f), maxLines = 3)
                            }
                        }
                        Words(
                            tr("Your widgets and settings stay as they are.") +
                                if (allowed) "" else " " + tr("Android first asks you to let WidgetLab install apps. Switch that on, then come back."),
                            12, color = t.sub,
                        )
                    } else ProgressBar(
                        modifier = Modifier.fillMaxWidth(),
                        progress = if (stage == Stage.INSTALLING) 1f else AppUpdate.progress,
                        playing = false,
                        showConicLight = false,
                        color = t.button,
                    )
                }
            }
            Column(Modifier.padding(horizontal = EDGE_PAD), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MainButton(
                    when {
                        stage == Stage.DOWNLOADING -> tr("Downloading…") + " ${(AppUpdate.progress * 100).toInt()}%"
                        stage == Stage.INSTALLING -> tr("Installing…")
                        AppUpdate.unusable -> tr("Open GitHub")
                        problem != null -> tr("Try again")
                        else -> tr("Update now")
                    }, enabled = stage == Stage.IDLE,
                ) {
                    when {
                        AppUpdate.unusable -> {
                            AppUpdate.putOff(ctx)
                            openReleases(ctx)
                        }
                        HelperInstaller.allowed(ctx) -> AppUpdate.install(ctx)
                        else -> {
                            wait(ctx, true)
                            if (runCatching { ctx.startActivity(HelperInstaller.allowIntent()) }.isFailure) {
                                wait(ctx, false)
                                // No such page on this phone; Android's own question covers it then.
                                AppUpdate.install(ctx)
                            }
                        }
                    }
                }
                QuietButton(if (stage == Stage.IDLE) tr("Not now") else tr("Hide")) { later() }
            }
        }
    }
}

/** How many of a release's notes the sheet has room for; the rest are in What's new. */
private const val NOTES = 5

/** The points of a release's notes, without the headings over them; every line where there are none. */
private fun points(notes: String): List<String> {
    val lines = notes.lines().map { it.trim() }.filter { it.isNotEmpty() }
    return lines.filter { it.startsWith("•") }.ifEmpty { lines }.take(NOTES).map { it.removePrefix("•").trim() }
}

private fun openReleases(ctx: Context) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES))) }
}

/** The brand blue that reads on the page in front: the deeper one on light, the brighter on dark. */
@Composable
internal fun brandBlue() = Color(android.graphics.Color.parseColor(if (CouiTheme.isDark) Brand.BLUE else Brand.BLUE_LIGHT))

/** Whether this is the newest WidgetLab, on the About page, and a button to look again or get the newer one. */
@Composable
internal fun UpdateRow() {
    val ctx = LocalContext.current
    val t = tones()
    val release = AppUpdate.release
    val fine = release == null && !AppUpdate.checkFailed
    val since = System.currentTimeMillis() - AppUpdate.checkedAt
    Line(
        when {
            AppUpdate.checking -> tr("Checking…")
            AppUpdate.stage == Stage.DOWNLOADING -> tr("Downloading…") + " ${(AppUpdate.progress * 100).toInt()}%"
            release != null -> tr("{0} available", release.version)
            AppUpdate.checkFailed -> tr("Couldn't check")
            AppUpdate.pending != null -> tr("{0} coming soon", AppUpdate.pending!!)
            AppUpdate.checkedAt > 0 -> tr("Up to date")
            else -> tr("Check for updates")
        },
        when {
            AppUpdate.checkedAt == 0L -> tr("It looks by itself every hour.")
            since < DateUtils.MINUTE_IN_MILLIS -> tr("Checked just now. It looks again every hour.")
            else -> tr("Checked {0}. It looks again every hour.", ago(since))
        },
        lead = { if (fine) Disc(Glyphs.Check, t.greenBg, t.green) else Disc(Glyphs.Down, t.amberBg, t.amber) },
        tail = {
            PillButton(if (release != null) tr("Update") else tr("Check"), calm = release == null, enabled = !AppUpdate.checking) {
                if (release != null || AppUpdate.stage != Stage.IDLE) AppUpdate.show() else AppUpdate.checkNow(ctx)
            }
        },
    )
}

/** 5 minutes ago, in the app's language, which need not be the phone's. */
private fun ago(ms: Long): String {
    val (n, unit) = when {
        ms < DateUtils.HOUR_IN_MILLIS -> ms / DateUtils.MINUTE_IN_MILLIS to RelativeUnit.MINUTES
        ms < DateUtils.DAY_IN_MILLIS -> ms / DateUtils.HOUR_IN_MILLIS to RelativeUnit.HOURS
        else -> ms / DateUtils.DAY_IN_MILLIS to RelativeUnit.DAYS
    }
    return RelativeDateTimeFormatter.getInstance(Lang.locale).format(n.toDouble(), Direction.LAST, unit)
}

// Kept on disk, not in memory: Android may close WidgetLab while its own page is in front.
private fun flags(ctx: Context) = AppUpdate.prefs(ctx)
private fun wait(ctx: Context, on: Boolean) =
    flags(ctx).edit().putLong("install_asked", if (on) System.currentTimeMillis() else 0L).apply()
private fun waiting(ctx: Context) =
    System.currentTimeMillis() - flags(ctx).getLong("install_asked", 0L) in 0..10 * 60_000L
