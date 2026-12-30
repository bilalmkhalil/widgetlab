package com.widgetlab.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.helper.HelperInstaller
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.update.AppUpdate
import com.widgetlab.app.update.UpdateCheckWorker
import com.widgetlab.app.update.WhatsNew
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.tr

/** Everything the app and its widgets ask for, in the order it is asked. */
internal enum class Access(private val english: String, private val reason: String, val permission: String?) {
    NOTIFICATIONS(phrase("Notifications"), phrase("Tells you when a new version is out"), "android.permission.POST_NOTIFICATIONS"),
    LOCATION(
        phrase("Approximate location"), phrase("Weather in Today, Rain\u00A0and\u00A0hours and the clocks. Sent only to the weather service."),
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ),
    CALENDAR(phrase("Calendar"), phrase("Your events in Month and Next\u00A0up. Stays on this phone."), Manifest.permission.READ_CALENDAR),
    STEPS(phrase("Physical activity"), phrase("The step count in Steps. Stays on this phone."), Manifest.permission.ACTIVITY_RECOGNITION),

    NEARBY(phrase("Nearby devices"), phrase("Your earbuds and watch in Battery"), Manifest.permission.BLUETOOTH_CONNECT),

    // Android has no question for these three, only a switch in its Settings.
    MEDIA(phrase("Notification access"), phrase("What is playing, in Music. No notification is read. Opens Android's Settings."), null),
    USAGE(phrase("Usage access"), phrase("Your mobile data in Data\u00A0usage, and what fills the phone in Storage. Opens Android's Settings."), null),
    SILENCE(phrase("Do Not Disturb"), phrase("Lets Toggles silence the phone. Opens Android's Settings."), null);

    val title get() = tr(english)
    val why get() = tr(reason)

    /** Notifications come from WidgetLab; the rest is for the widgets, which the helper draws. */
    val own get() = this == NOTIFICATIONS

    fun held(ctx: Context) = when (this) {
        NOTIFICATIONS -> UpdateCheckWorker.mayNotify(ctx)
        MEDIA -> WidgetHelper.hasMedia(ctx)
        USAGE -> WidgetHelper.hasUsageAccess(ctx)
        SILENCE -> WidgetHelper.canSilence(ctx)
        else -> WidgetHelper.holds(ctx, permission!!)
    }

    companion object {
        /** Those this phone knows. Not for the main thread: three of them are the helper's to say. */
        fun all(ctx: Context) = entries.filter { it != NOTIFICATIONS || Build.VERSION.SDK_INT >= 33 }.associateWith { it.held(ctx) }
    }
}

/** When the permissions page is up: by itself once on a new install, and from Settings. */
internal object Permissions {
    /** Left out of Android's backups, so that installing again asks again. */
    private fun mark(ctx: Context) = File(ctx.noBackupFilesDir, "permissions_asked")

    fun due(ctx: Context) = !mark(ctx).exists() && WhatsNew.newInstall(ctx)

    fun asked(ctx: Context) {
        runCatching { mark(ctx).writeText("") }
        // This page asks for notifications too, so nothing else needs to.
        AppUpdate.prefs(ctx).edit().putBoolean("asked_notify", true).apply()
    }

    /** Counts up when the page is asked for in Settings. */
    var requests by mutableIntStateOf(0)
        private set

    fun open() { requests++ }
}

/**
 * What WidgetLab needs access to and why, once the helper is on the phone. Continue has Android ask
 * its own questions one after the other; a row asks for that one alone. Nothing here is needed to
 * use the app: without an access, only the widget named beside it goes without. True while it is
 * up or about to be.
 */
@Composable
internal fun permissionsSheet(resumeTick: Int, hold: Boolean): Boolean {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = pageColors()
    val ready = remember(resumeTick, HelperInstaller.reports) { WidgetHelper.state(ctx) == WidgetHelper.State.READY }
    val visible = rememberSaveable { mutableStateOf(false) }
    var due by rememberSaveable { mutableStateOf(Permissions.due(ctx)) }
    var answers by remember { mutableIntStateOf(0) }
    var held by remember { mutableStateOf<Map<Access, Boolean>>(emptyMap()) }
    // Those still to be asked, and those that were answered no. By name, to outlive a restart:
    // Android may close WidgetLab while its own page is in front.
    var queue by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var refused by rememberSaveable { mutableStateOf(arrayListOf<String>()) }

    LaunchedEffect(resumeTick, ready, answers, visible.value) {
        if (visible.value || (due && ready)) held = withContext(Dispatchers.IO) { Access.all(ctx) }
    }
    LaunchedEffect(due, ready, hold, held) {
        if (!due || !ready || hold || held.isEmpty()) return@LaunchedEffect
        // A helper that was here before may have everything already.
        if (held.values.any { !it }) visible.value = true
        due = false
        Permissions.asked(ctx)
    }
    val requests = Permissions.requests
    var opened by rememberSaveable { mutableIntStateOf(requests) }
    LaunchedEffect(requests) {
        if (requests != opened) visible.value = true
        opened = requests
    }

    val answered: (Boolean) -> Unit = { yes ->
        queue.firstOrNull()?.let { name ->
            queue = ArrayList(queue.drop(1))
            refused = ArrayList(if (yes) refused - name else refused + name)
            if (yes && !Access.valueOf(name).own) scope.launch { WidgetHelper.granted(ctx) }
        }
        answers++
    }
    val askOwn = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), answered)
    val askHelper = rememberLauncherForActivityResult(WidgetHelper.Ask(), answered)
    fun ask(names: List<Access>) {
        queue = ArrayList(names.map { it.name })
        answers++
    }
    // One question at a time; its answer brings the next. Not again when the screen is made anew
    // with a question still up: its answer is on the way.
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(answers) {
        val next = queue.firstOrNull()
        if (next == null) {
            asking = null
            return@LaunchedEffect
        }
        if (next == asking) return@LaunchedEffect
        asking = next
        val access = Access.valueOf(next)
        val asked = runCatching { if (access.own) askOwn.launch(access.permission!!) else askHelper.launch(access.permission!!) }
        if (asked.isFailure) answered(false)
    }

    val missing = held.filterValues { !it }.keys
    val askable = missing.filter { it.permission != null && it.name !in refused }
    BottomSheet(
        visible = visible,
        sheetHeight = FULL_SHEET,
        nestedScrollEnabled = true,
        showDragHandle = true,
        colors = CouiSheetDefaults.colors(CouiTheme.isDark).copy(surface = colors.background, title = colors.title),
        material = null,
        titleContent = { CouiText(text = tr("Permissions"), kind = CouiTextKind.SheetTitle) },
        trailingButton = CouiSheetButton(label = if (askable.isEmpty()) tr("Done") else tr("Not now"), onClick = { visible.value = false }),
    ) {
        SummaryText(
            tr("Every one of these is optional. Say no, and only the widget it names goes without. You can change " +
                "your mind in Settings."),
            colors,
            modifier = Modifier.padding(horizontal = CouiPageDefaults.horizontalMargin + CouiPageDefaults.rowPadding, vertical = 8.dp),
        )
        Group(colors = colors) {
            held.entries.forEachIndexed { i, (access, yes) ->
                if (i > 0) Divider()
                AccessRow(access, yes, access.name in refused, colors) {
                    when {
                        access == Access.MEDIA -> openMediaAccess(ctx)
                        access == Access.USAGE -> openUsageAccess(ctx)
                        access == Access.SILENCE -> openSilenceAccess(ctx)
                        // Android stops asking after a second no; its page for the app still can.
                        access.name in refused -> openAppInfo(ctx, if (access.own) ctx.packageName else Bridge.HELPER)
                        else -> ask(listOf(access))
                    }
                }
            }
        }
        if (askable.isNotEmpty()) CouiButton(
            modifier = Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 16.dp),
            onClick = { ask(askable) },
            style = CouiButtonStyle.Primary,
            colors = CouiButtonDefaults.primaryColors(accent = brandBlue()),
        ) { CouiText(text = tr("Continue"), kind = CouiTextKind.Button) }
        Spacer(Modifier.height(BOTTOM_CLEARANCE))
    }
    return visible.value || (due && ready)
}

@Composable
private fun AccessRow(access: Access, held: Boolean, refused: Boolean, colors: CouiPageColors, onClick: () -> Unit) = Item(
    onClick = if (held) null else onClick,
    title = { TitleText(access.title, colors) },
    summary = { SummaryText(access.why, colors) },
    trailing = {
        Row {
            Spacer(Modifier.width(TRAILING_GAP))
            CouiText(
                text = when {
                    held -> tr("Allowed")
                    access.permission == null || refused -> tr("Open")
                    else -> tr("Allow")
                },
                kind = CouiTextKind.ItemValue,
                color = if (held) colors.summary else brandBlue(),
            )
        }
    },
)

private fun openAppInfo(ctx: Context, pkg: String) {
    runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))) }
}
