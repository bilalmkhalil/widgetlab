package com.widgetlab.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.data.PhoneCalendar
import com.widgetlab.app.engine.data.PhoneColour
import com.widgetlab.app.engine.data.PhonePicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import com.itos.coui.theme.CouiTheme
import com.itos.coui.layout.Item
import com.itos.coui.layout.Group
import com.itos.coui.layout.Divider
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.chip.Chip
import com.itos.coui.button.CouiButtonColors
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.picker.CalendarPicker
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.textfield.UnderlinedTextField
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.helper.HomeBehind
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.engine.data.Cities
import com.widgetlab.app.engine.data.MusicProvider
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.store.BoardOptions
import com.widgetlab.app.engine.store.CountdownDate
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr

/**
 * What a widget needs from the user, on its own page: the access it asks for, with what that is
 * for, and its options. Nothing at all for a widget that needs neither.
 */
@Composable
internal fun BoardOptionsCard(designId: String, resumeTick: Int, colors: CouiPageColors) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    /** The placed widgets follow every change at once; the preview above re-reads by itself. */
    val changed: () -> Unit = {
        HomeBehind.show(ctx)
        scope.launch { WidgetHelper.updateAll(ctx, force = false) }
    }
    when (designId) {
        in Presets.batteryStyles.map { it.second.id } -> {
            var allowed by remember(resumeTick) { mutableStateOf(WidgetHelper.holds(ctx, Manifest.permission.BLUETOOTH_CONNECT)) }
            if (!allowed) Group(colors = colors) {
                Permission(
                    Manifest.permission.BLUETOOTH_CONNECT, tr("Allow nearby devices"), colors,
                    tr("Show earbuds and a watch"), tr("The widget needs to see which are connected and how full they are."),
                ) { allowed = it; if (it) scope.launch { WidgetHelper.granted(ctx) } }
            }
        }
        "countdown" -> Group(colors = colors) { CountdownOptions(ctx, colors, changed) }
        "next_up", in Presets.monthStyles.map { it.second.id } -> {
            var allowed by remember(resumeTick) { mutableStateOf(WidgetHelper.holds(ctx, Manifest.permission.READ_CALENDAR)) }
            if (!allowed) Group(colors = colors) {
                Permission(
                    Manifest.permission.READ_CALENDAR, tr("Allow calendar access"), colors,
                    if (designId == "next_up") tr("Show your next event") else tr("Show your events"), tr("Your calendar is read on this phone and never sent anywhere."),
                ) { allowed = it; if (it) scope.launch { WidgetHelper.granted(ctx) } }
            } else if (designId != "next_up") CalendarOptions(ctx, resumeTick, colors, changed)
        }
        "data_usage" -> Group(colors = colors) {
            val allowed = remember(resumeTick) { WidgetHelper.hasUsageAccess(ctx) }
            if (!allowed) {
                Note(tr("Show your mobile data"), tr("Switch on Usage access in Android's Settings. The widget reads only the totals."), colors)
                GroupButton(tr("Open Usage access")) { openUsageAccess(ctx) }
                Divider()
            }
            var limit by remember { mutableStateOf(BoardOptions.dataLimitGb(ctx)) }
            var day by remember { mutableStateOf(BoardOptions.dataResetDay(ctx)) }
            Stepper(tr("Monthly limit"), if (limit == 0) tr("None") else "$limit GB", colors, limit > 0, limit < 999, { by ->
                // Whole gigabytes up to ten, then in fives: nobody taps their way to 100.
                limit = when {
                    by > 0 -> if (limit < 10) limit + 1 else limit / 5 * 5 + 5
                    limit <= 10 -> limit - 1
                    else -> (limit - 1) / 5 * 5
                }
                BoardOptions.setDataLimitGb(ctx, limit); changed()
            })
            Divider()
            Stepper(tr("Starts again on day"), "$day", colors, day > 1, day < 31, { by ->
                day += by
                BoardOptions.setDataResetDay(ctx, day); changed()
            })
        }
        in Presets.storageStyles.map { it.second.id } -> {
            val allowed = remember(resumeTick) { WidgetHelper.hasUsageAccess(ctx) }
            if (!allowed) Group(colors = colors) {
                Note(tr("Show what fills your storage"), tr("Switch on Usage access in Android's Settings. The widget reads how much apps, photos, videos, music and files take, never what they are."), colors)
                GroupButton(tr("Open Usage access")) { openUsageAccess(ctx) }
            }
        }
        in Presets.stepsStyles.map { it.second.id } -> Group(colors = colors) {
            var allowed by remember(resumeTick) { mutableStateOf(WidgetHelper.holds(ctx, Manifest.permission.ACTIVITY_RECOGNITION)) }
            if (!allowed) Permission(
                Manifest.permission.ACTIVITY_RECOGNITION, tr("Allow physical activity"), colors,
                tr("Count your steps"), tr("Steps stay on this phone, and the week fills in from today."),
            ) { allowed = it; if (it) scope.launch { WidgetHelper.granted(ctx) } }
            var goal by remember { mutableStateOf(BoardOptions.stepGoal(ctx)) }
            Stepper(tr("Daily goal"), String.format(Lang.locale, "%,d", goal), colors, goal > 1_000, goal < 50_000, { by ->
                goal += by * 500
                BoardOptions.setStepGoal(ctx, goal); changed()
            })
            if (designId == Presets.stepsStyles[0].second.id) {
                Divider()
                Note(tr("Distance, time and calories"), tr("Worked out from your steps, for a stride of 75 cm. Take them as a rough guide."), colors)
            }
        }
        "world_clock" -> Group(colors = colors) {
            CityOptions(ctx, colors, tr("Smaller sizes show the first two cities."), changed)
            Divider()
            var four by remember { mutableStateOf(BoardOptions.clockFour(ctx)) }
            SwitchRow(tr("Four cities on the 2×2"), tr("When off, it shows two with their skies"), colors, four) {
                four = it
                BoardOptions.setClockFour(ctx, it)
                changed()
            }
        }
        "city_clock" -> Group(colors = colors) {
            CityOptions(ctx, colors, tr("The 2×2 shows the first city. World clock and Weather clock use the same cities."), changed)
            Spacer(Modifier.height(4.dp))
        }
        Presets.WEATHER_CLOCK_TWO_ID -> Group(colors = colors) {
            CityOptions(
                ctx, colors,
                tr("It shows the first two cities. Their weather comes from Open-Meteo, which is sent the cities. World clock and City clock use the same cities."),
                changed,
            )
            Spacer(Modifier.height(4.dp))
        }
        Presets.MUSIC_ID -> {
            val allowed = remember(resumeTick) { WidgetHelper.hasMedia(ctx) }
            var tried by rememberSaveable { mutableStateOf(false) }
            if (!allowed) Group(colors = colors) {
                Note(
                    tr("Show what is playing"),
                    if (tried) {
                        tr("Is the switch grey? Open App settings, tap the three dots at the top, choose Allow restricted settings, then try again.")
                    } else tr("Android gives this together with notification access. WidgetLab never reads your notifications."),
                    colors,
                )
                GroupButton(tr("Open Notification access")) { openMediaAccess(ctx); tried = true }
                if (tried) GroupButton(tr("App settings")) { openHelperInfo(ctx) }
            }
        }
        Presets.PHONE_ID -> Group(colors = colors) { PhoneOptions(ctx, colors, changed) }
        Presets.TOGGLES_ID -> Group(colors = colors) { ToggleOptions(ctx, resumeTick, colors, changed) }
    }
}

/** A button as wide as its group, on the rows' own margins. */
@Composable
internal fun GroupButton(
    text: String,
    style: CouiButtonStyle = CouiButtonStyle.Secondary,
    colors: CouiButtonColors = CouiButtonDefaults.secondaryColors(),
    onClick: () -> Unit,
) = CouiButton(
    modifier = Modifier
        .fillMaxWidth()
        .padding(start = CouiPageDefaults.rowPadding, end = CouiPageDefaults.rowPadding, top = 6.dp, bottom = 16.dp),
    onClick = onClick,
    style = style,
    colors = colors,
) { CouiText(text = text, kind = CouiTextKind.Button) }

@Composable
private fun Permission(permission: String, button: String, colors: CouiPageColors, what: String, why: String, onAnswer: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(WidgetHelper.Ask()) {
        refused = !it
        onAnswer(it)
    }
    Note(what, if (refused) "$why " + tr("If Android no longer asks, switch it on in the helper's settings.") else why, colors)
    GroupButton(button) { WidgetHelper.ask(ctx, ask, permission) }
    if (refused) GroupButton(tr("App settings")) { openHelperInfo(ctx) }
}

private fun openHelperInfo(ctx: Context) {
    runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${Bridge.HELPER}"))) }
}

/** The helper's own switch for it where the phone has such a page, else the list of apps. */
internal fun openMediaAccess(ctx: Context) {
    val own = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(Bridge.HELPER, MusicProvider.LISTENER).flattenToString())
    if (runCatching { ctx.startActivity(own) }.isFailure) {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .onFailure { toast(ctx, tr("Settings → Notification access → WidgetLab Helper")) }
    }
}

internal fun openSilenceAccess(ctx: Context) {
    runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        .onFailure { toast(ctx, tr("Settings → Do Not Disturb access → WidgetLab Helper")) }
}

internal fun openUsageAccess(ctx: Context) {
    // Straight to this app's own switch where the phone supports it, else the list of apps.
    val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${Bridge.HELPER}"))
    if (runCatching { ctx.startActivity(own) }.isFailure) {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            .onFailure { toast(ctx, tr("Settings → Usage access → WidgetLab Helper")) }
    }
}

/** A label, and its value between a minus and a plus. */
@Composable
private fun Stepper(
    label: String, value: String, colors: CouiPageColors, canLess: Boolean, canMore: Boolean, onStep: (Int) -> Unit,
) = Item(
    title = { TitleText(label, colors) },
    trailing = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Round("−", tr("Less, {0}", label), canLess) { onStep(-1) }
            CouiText(
                text = value, kind = CouiTextKind.ItemTitle, color = colors.title, textAlign = TextAlign.Center,
                maxLines = 1, modifier = Modifier.widthIn(min = 76.dp).padding(horizontal = 8.dp),
            )
            Round("+", tr("More, {0}", label), canMore) { onStep(1) }
        }
    },
)

/** COUI's button as a circle, holding one sign. */
@Composable
private fun Round(sign: String, says: String, enabled: Boolean, onClick: () -> Unit) = CouiButton(
    modifier = Modifier.size(44.dp).semantics { contentDescription = says },
    onClick = onClick,
    enabled = enabled,
    contentPadding = PaddingValues(0.dp),
) { CouiText(text = sign, kind = CouiTextKind.TopBar) }

/** An option with COUI's switch; the whole row turns it. [dot] is a colour to know it by. */
@Composable
private fun SwitchRow(label: String, note: String?, colors: CouiPageColors, on: Boolean, dot: Color? = null, onChange: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    Item(
        modifier = Modifier
            .couiButtonFeedback(CouiTheme.isDark, source, true, list = true)
            .toggleable(on, source, null, true, Role.Switch, onChange),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (dot != null) Box(Modifier.size(12.dp).background(dot, CircleShape))
                Column {
                    TitleText(label, colors)
                    if (dot != null && note != null) SummaryText(note, colors, Modifier.padding(top = 2.dp))
                }
            }
        },
        summary = if (dot == null && note != null) ({ SummaryText(note, colors) }) else null,
        trailing = {
            Spacer(Modifier.width(TRAILING_GAP))
            Switch(checked = on, onCheckedChange = null, onDragCheckedChange = onChange, interactionSource = source)
        },
    )
}

/** A small action inside a row, as COUI's chip. */
@Composable
private fun Action(text: String, says: String, onClick: () -> Unit) = Chip(
    modifier = Modifier.semantics { contentDescription = says }, onClick = onClick,
) { CouiText(text = text, kind = CouiTextKind.Chip) }

// ---------------------------------------------------------------- countdown

@Composable
private fun CountdownOptions(ctx: Context, colors: CouiPageColors, changed: () -> Unit) {
    var list by remember { mutableStateOf(BoardOptions.countdowns(ctx).sortedBy { it.date }) }
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val today = remember { LocalDate.now() }
    var date by remember { mutableStateOf(today.plusDays(1)) }
    fun save(next: List<CountdownDate>) {
        list = next.sortedBy { it.date }
        BoardOptions.setCountdowns(ctx, list)
        changed()
    }
    if (list.isEmpty()) Note(tr("No dates yet"), tr("It counts to New Year until you add one. The nearest goes on the ring, and the 4×2 shows the next two as well."), colors)
    for (c in list) {
        val day = remember(c.date) { runCatching { LocalDate.parse(c.date) }.getOrNull() }
        Item(
            title = {
                CouiText(text = c.name, kind = CouiTextKind.ItemTitle, color = colors.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            summary = {
                SummaryText(
                    (day?.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Lang.locale)) ?: c.date) +
                        if (day != null && day.isBefore(today)) " · " + tr("passed") else "",
                    colors,
                )
            },
            trailing = {
                Spacer(Modifier.width(TRAILING_GAP))
                Action(tr("Remove"), tr("Remove {0}", c.name)) { save(list - c) }
            },
        )
        Divider()
    }
    if (list.isNotEmpty()) Spacer(Modifier.height(10.dp))
    GroupButton(tr("Add a date")) {
        name = ""
        date = today.plusDays(1)
        adding = true
    }

    Dialog(
        visible = adding, onDismissRequest = { adding = false }, title = tr("Add a date"),
        confirmAction = CouiDialogAction(tr("Save"), {
            save(list + CountdownDate(name.trim(), date.toString()))
            adding = false
        }, enabled = name.isNotBlank()),
        dismissAction = CouiDialogAction(tr("Cancel"), { adding = false }),
    ) {
        UnderlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, placeholder = tr("What is it?"),
            contentPadding = PaddingValues(vertical = 15.dp), modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(12.dp))
        CalendarPicker(
            value = date, onValueChange = { date = it }, minDate = today, maxDate = today.plusYears(20),
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

// ---------------------------------------------------------------- the cities of the clocks

@Composable
private fun CityOptions(ctx: Context, colors: CouiPageColors, note: String, changed: () -> Unit) {
    var cities by remember { mutableStateOf(BoardOptions.cities(ctx).filter { Cities.find(it) != null }.take(4)) }
    var picking by remember { mutableStateOf(-1) }
    fun save(next: List<String>) {
        cities = next
        BoardOptions.setCities(ctx, next)
        changed()
    }
    Note(note, colors)
    cities.forEachIndexed { i, id ->
        Divider()
        Item(
            title = { TitleText(Cities.find(id)?.shown ?: id, colors) },
            summary = if (id == "home") ({ SummaryText(tr("Where the phone is"), colors) }) else null,
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action(tr("Change"), tr("Change {0}", Cities.find(id)?.shown ?: id)) { picking = i }
                    if (cities.size > 2) Action(tr("Remove"), tr("Remove {0}", Cities.find(id)?.shown ?: id)) { save(cities.filterIndexed { k, _ -> k != i }) }
                }
            },
        )
    }
    if (cities.size < 4) {
        Divider()
        Spacer(Modifier.height(10.dp))
        GroupButton(tr("Add a city")) { picking = cities.size }
    }
    val items = remember(cities, picking, Lang.current) {
        // Not a city that is already up, under its own name or as the phone's own.
        val taken = cities.filterIndexed { k, _ -> k != picking }
        val names = taken.mapNotNull { Cities.find(it)?.name }
        (if ("home" in taken) emptyList() else listOf(CouiSingleChoiceItem("home", tr("Where the phone is")))) +
            Cities.all.filter { it.name !in names }.map { CouiSingleChoiceItem(it.name, it.shown) }
    }
    SingleChoiceDialog(
        visible = picking >= 0, onDismissRequest = { picking = -1 }, title = tr("Pick a city"),
        items = items, selectedValue = cities.getOrNull(picking) ?: "",
        onItemSelected = { v ->
            if (picking in cities.indices) save(cities.toMutableList().also { it[picking] = v })
            else if (picking >= 0) save(cities + v)
            picking = -1
        },
        material = null,
    )
}

// ---------------------------------------------------------------- the calendars of Month

/** Which of the phone's calendars Month lists the events of. Not there while there is none to choose from. */
@Composable
private fun CalendarOptions(ctx: Context, resumeTick: Int, colors: CouiPageColors, changed: () -> Unit) {
    var all by remember { mutableStateOf(emptyList<PhoneCalendar>()) }
    var off by remember { mutableStateOf(BoardOptions.calendarsOff(ctx)) }
    // Again on coming back: one may have been added or hidden in the calendar app.
    LaunchedEffect(resumeTick) { all = WidgetHelper.calendars(ctx) }
    if (all.isEmpty()) return
    val twice = remember(all) { all.groupingBy { it.name }.eachCount().filterValues { it > 1 }.keys }
    Group(colors = colors) {
        Note(tr("Show in list"), tr("Events of a calendar that is off are not listed. They keep their dot in the month."), colors)
        for (c in all) key(c.id) {
            Divider()
            SwitchRow(
                // Two of one name are told apart by the account they are in.
                c.name, c.account.takeIf { c.name in twice && it.isNotEmpty() && it != c.name }, colors, c.id !in off,
                dot = if (c.color == 0) brandBlue() else Color(c.color or 0xFF000000.toInt()),
            ) { on ->
                BoardOptions.setCalendarListed(ctx, c.id, on)
                off = BoardOptions.calendarsOff(ctx)
                changed()
            }
        }
    }
}

// ---------------------------------------------------------------- the phone's colour

/** The phone in every colour it is made in, from its maker's site. No phone says which one it is. */
@Composable
private fun PhoneOptions(ctx: Context, colors: CouiPageColors, changed: () -> Unit) {
    var all by remember { mutableStateOf<List<Pair<PhoneColour, ImageBitmap>>?>(null) }
    var reached by remember { mutableStateOf(true) }
    var chosen by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val got = withContext(Dispatchers.IO) { PhonePicture.all(ctx)?.map { (c, b) -> c to b.asImageBitmap() } }
        reached = got != null
        chosen = PhonePicture.chosen(ctx)
        all = got.orEmpty()
    }
    val list = all
    Note(
        tr("Colour of your phone"),
        when {
            list == null -> tr("Looking up your phone on its maker's site.")
            !reached -> tr("Your phone could not be looked up. Check the internet connection and open this page again.")
            list.isEmpty() -> tr("There is no picture of this phone on its maker's site, so the widget shows a drawing.")
            list.size == 1 -> tr("The maker's site shows this phone in one colour only.")
            else -> tr("A phone does not say which colour it is. Pick yours.")
        },
        colors,
    )
    if (list.isNullOrEmpty()) return
    val blue = brandBlue()
    Row(
        Modifier.fillMaxWidth().selectableGroup().horizontalScroll(rememberScrollState())
            .padding(start = CouiPageDefaults.rowPadding - 6.dp, end = CouiPageDefaults.rowPadding - 6.dp, bottom = 12.dp),
    ) {
        for ((c, picture) in list) {
            val on = c.url == chosen
            Column(
                Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .selectable(selected = on, role = Role.RadioButton) {
                        chosen = c.url
                        BoardOptions.setPhoneColour(ctx, PhonePicture.model, c.url)
                        changed()
                    }
                    .padding(6.dp).width(92.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.fillMaxWidth().height(108.dp)
                        .border(2.dp, if (on) blue else Color.Transparent, RoundedCornerShape(16.dp)).padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) { Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                Spacer(Modifier.height(6.dp))
                CouiText(
                    text = c.shown, kind = CouiTextKind.GroupTitle, color = if (on) blue else colors.summary, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- toggles

@Composable
private fun ToggleOptions(ctx: Context, resumeTick: Int, colors: CouiPageColors, changed: () -> Unit) {
    val canSilence = remember(resumeTick) { WidgetHelper.canSilence(ctx) }
    if (!canSilence) {
        Note(tr("Let Sound go silent"), tr("Android needs you to allow Do Not Disturb access once, in its Settings."), colors)
        GroupButton(tr("Allow Do Not Disturb access")) {
            openSilenceAccess(ctx)
        }
        Divider()
    }
    var colorful by remember { mutableStateOf(BoardOptions.toggleColorful(ctx)) }
    SwitchRow(
        tr("Multicolour buttons"), if (AppSettings.look(ctx) == WidgetLook.DYNAMIC_COLOR) tr("Not used in Dynamic Color, where the buttons take the colours of the palette.")
        else tr("Each button has its control center colour. When off, all use your phone's accent colour."),
        colors, colorful,
    ) {
        colorful = it
        BoardOptions.setToggleColorful(ctx, it)
        changed()
    }
    Divider()
    var names by remember { mutableStateOf(BoardOptions.toggleNames(ctx)) }
    SwitchRow(tr("Names on the 2×2"), tr("A small name under each button"), colors, names) {
        names = it
        BoardOptions.setToggleNames(ctx, it)
        changed()
    }
}
