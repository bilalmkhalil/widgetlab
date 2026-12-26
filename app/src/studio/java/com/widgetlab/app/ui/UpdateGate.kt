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
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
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
    val colors = CouiPageDefaults.themeColors()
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
    Dialog(
        visible = visible,
        onDismissRequest = later,
        title = if (problem == null) tr("Update WidgetLab") else tr("WidgetLab was not updated"),
        confirmAction = CouiDialogAction(
            when {
                stage == Stage.DOWNLOADING -> tr("Downloading…")
                stage == Stage.INSTALLING -> tr("Installing…")
                AppUpdate.unusable -> tr("Open GitHub")
                problem != null -> tr("Try again")
                else -> tr("Update")
            },
            {
                when {
                    AppUpdate.unusable -> {
                        AppUpdate.putOff(ctx)
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES))) }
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
            },
            enabled = stage == Stage.IDLE,
        ),
        dismissAction = CouiDialogAction(if (stage == Stage.IDLE) tr("Not now") else tr("Hide"), later),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (problem != null) {
                SummaryText(problem, colors)
            } else if (release != null) {
                val size = if (release.size > 0) " · ${release.size / 1_000_000} MB" else ""
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TitleText(tr("Version {0}", release.version) + size, colors)
                    SummaryText(tr("You have {0}", BuildConfig.VERSION_NAME), colors)
                }
                if (stage == Stage.IDLE) {
                    if (release.notes.isNotBlank()) {
                        Lines(release.notes, colors)
                    }
                    if (!allowed) SummaryText(tr("Android first asks you to let WidgetLab install apps. Switch that on, then come back."), colors)
                } else ProgressBar(
                    modifier = Modifier.fillMaxWidth(),
                    progress = if (stage == Stage.INSTALLING) 1f else AppUpdate.progress,
                    playing = false,
                    showConicLight = false,
                    color = brandBlue(),
                )
            }
        }
    }
}

/** The brand blue that reads on the page in front: the deeper one on light, the brighter on dark. */
@Composable
internal fun brandBlue() = Color(android.graphics.Color.parseColor(if (CouiTheme.isDark) Brand.BLUE else Brand.BLUE_LIGHT))

/** tr("Check for updates") on the About page: how things stand, and a tap to look again. */
@Composable
internal fun UpdateRow(colors: CouiPageColors) {
    val ctx = LocalContext.current
    val release = AppUpdate.release
    val value = when {
        AppUpdate.checking -> tr("Checking…")
        AppUpdate.stage == Stage.DOWNLOADING -> "${(AppUpdate.progress * 100).toInt()}%"
        release != null -> tr("{0} available", release.version)
        AppUpdate.checkFailed -> tr("Couldn't check")
        AppUpdate.pending != null -> tr("{0} coming soon", AppUpdate.pending!!)
        AppUpdate.checkedAt > 0 -> tr("Up to date")
        else -> ""
    }
    val now = System.currentTimeMillis()
    val summary = when {
        AppUpdate.checkedAt == 0L -> null
        now - AppUpdate.checkedAt < DateUtils.MINUTE_IN_MILLIS -> tr("Last checked just now")
        else -> tr("Last checked {0}", ago(now - AppUpdate.checkedAt))
    }
    LinkRow(tr("Check for updates"), value, colors, summary) {
        if (AppUpdate.stage != Stage.IDLE) AppUpdate.show() else if (!AppUpdate.checking) AppUpdate.checkNow(ctx)
    }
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
