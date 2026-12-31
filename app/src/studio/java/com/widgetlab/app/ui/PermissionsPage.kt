package com.widgetlab.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.scroll.couiVerticalScroll
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.phrase
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.HelperInstaller
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.update.AppUpdate
import com.widgetlab.app.update.UpdateCheckWorker
import com.widgetlab.app.update.WhatsNew
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Everything the app and its widgets ask for, in the order it is asked: what for, what Android
 * calls it, and the widget that shows it. Without a permission Android has no question for it,
 * only a switch in its Settings.
 */
internal enum class Access(private val what: String, private val says: String, val widget: String?, val permission: String?) {
    LOCATION(phrase("Weather where you are"), phrase("Approximate location, sent only to the weather service"), "day_arc", Manifest.permission.ACCESS_COARSE_LOCATION),
    CALENDAR(phrase("Events in Month and Next\u00A0up"), phrase("Calendar, stays on this phone"), "month_dots", Manifest.permission.READ_CALENDAR),
    STEPS(phrase("Today's steps"), phrase("Physical activity, stays on this phone"), "steps", Manifest.permission.ACTIVITY_RECOGNITION),
    NEARBY(phrase("Earbuds and watch in Battery"), phrase("Nearby devices"), "battery_zones", Manifest.permission.BLUETOOTH_CONNECT),
    NOTIFICATIONS(phrase("New versions"), phrase("Notifications"), null, "android.permission.POST_NOTIFICATIONS"),

    MEDIA(phrase("What is playing, in Music"), phrase("Notification access, no notification is read"), "music", null),
    USAGE(phrase("Storage and mobile data"), phrase("Usage access, only the totals"), "storage_ruler", null),
    SILENCE(phrase("Silent mode in Toggles"), phrase("Do Not Disturb"), "toggles", null);

    val title get() = tr(what)
    val why get() = tr(says)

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
internal fun permissionsPage(resumeTick: Int, hold: Boolean): Boolean {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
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
    if (visible.value) {
        BackHandler { visible.value = false }
        var foot by remember { mutableIntStateOf(0) }
        val act: (Access) -> Unit = { access ->
            when {
                access == Access.MEDIA -> openMediaAccess(ctx)
                access == Access.USAGE -> openUsageAccess(ctx)
                access == Access.SILENCE -> openSilenceAccess(ctx)
                // Android stops asking after a second no; its page for the app still can.
                access.name in refused -> openAppInfo(ctx, if (access.own) ctx.packageName else Bridge.HELPER)
                else -> ask(listOf(access))
            }
        }
        Box(Modifier.fillMaxSize().background(pageColors().background).swallow()) {
            Column(Modifier.fillMaxSize().couiVerticalScroll(rememberScrollState()).padding(top = topInset() + 8.dp)) {
                Column(Modifier.padding(horizontal = TEXT_PAD), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PageName(tr("What your widgets need"))
                    Reading(tr("Say no to any of these and only that widget goes without."))
                }
                Part(tr("Android will ask"), held.filterKeys { it.permission != null }, refused, act)
                Part(tr("Switched on in Android's Settings"), held.filterKeys { it.permission == null }, refused, act)
                Gap(with(LocalDensity.current) { foot.toDp() })
            }
            FootBar(Modifier.align(Alignment.BottomCenter).onSizeChanged { foot = it.height }, gap = 0.dp) {
                if (askable.isEmpty()) MainButton(tr("Done")) { visible.value = false }
                else {
                    MainButton(tr("Continue")) { ask(askable) }
                    QuietButton(tr("Not now")) { visible.value = false }
                }
            }
        }
    }
    return visible.value || (due && ready)
}

@Composable
private fun Part(title: String, held: Map<Access, Boolean>, refused: List<String>, onAct: (Access) -> Unit) {
    if (held.isEmpty()) return
    Over(title, Modifier.padding(start = 32.dp, top = 16.dp))
    Group(colors = pageColors()) {
        held.entries.forEachIndexed { i, (access, yes) ->
            if (i > 0) Divider()
            AccessRow(access, yes, access.name in refused) { onAct(access) }
        }
    }
}

@Composable
private fun AccessRow(access: Access, held: Boolean, refused: Boolean, onClick: () -> Unit) {
    val t = tones()
    Line(
        access.title, access.why, onClick = if (held) null else onClick,
        lead = { access.widget?.let { Thumb(it, 40.dp) } ?: Disc(Glyphs.Bell) },
        tail = {
            if (held) {
                Glyph(Glyphs.Check, null, Modifier.size(18.dp), tint = t.green)
                Words(tr("Allowed"), 14, Modifier.padding(start = 4.dp), t.green, bold = true, maxLines = 1)
            } else Words(if (access.permission == null || refused) tr("Open") else tr("Allow"), 14, color = t.blue, bold = true, maxLines = 1)
        },
    )
}

private fun openAppInfo(ctx: Context, pkg: String) {
    runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))) }
}
