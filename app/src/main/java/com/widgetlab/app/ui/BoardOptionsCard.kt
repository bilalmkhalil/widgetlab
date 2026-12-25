package com.widgetlab.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.picker.CalendarPicker
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.textfield.UnderlinedTextField
import com.widgetlab.app.engine.data.CalendarProvider
import com.widgetlab.app.engine.data.Cities
import com.widgetlab.app.engine.data.StepsProvider
import com.widgetlab.app.engine.data.TogglesProvider
import com.widgetlab.app.engine.data.UsageProvider
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.store.BoardOptions
import com.widgetlab.app.engine.store.CountdownDate
import com.widgetlab.app.widget.WidgetUpdater
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.text.Text as CouiText

/**
 * What a widget needs from the user, on its own page: the access it asks for, with what that is
 * for, and its options. Nothing at all for a widget that needs neither.
 */
@Composable
internal fun BoardOptionsCard(designId: String, resumeTick: Int, colors: CouiPageColors, blue: Color) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    /** The placed widgets follow every change at once; the preview above re-reads by itself. */
    val changed: () -> Unit = { scope.launch { WidgetUpdater.updateAll(ctx, force = false) } }
    when (designId) {
        "countdown" -> OptionsCard(colors) { CountdownOptions(ctx, colors, blue, changed) }
        "next_up" -> {
            var allowed by remember(resumeTick) { mutableStateOf(CalendarProvider.hasPermission(ctx)) }
            if (!allowed) OptionsCard(colors) {
                Permission(
                    Manifest.permission.READ_CALENDAR, "Allow calendar access", colors,
                    "Needs to read your calendar. Events are read on this phone for the widget and are never sent anywhere.",
                ) { allowed = it; CalendarProvider.forget(); changed() }
            }
        }
        "data_usage" -> OptionsCard(colors) {
            val allowed = remember(resumeTick) { UsageProvider.hasAccess(ctx) }
            if (!allowed) {
                Note("Android keeps the mobile data totals behind Usage access, which you switch on in its Settings. The widget reads only the totals.", colors)
                CouiButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { openUsageAccess(ctx) },
                    style = CouiButtonStyle.Secondary,
                ) { CouiText(text = "Open Usage access", kind = CouiTextKind.Button) }
            }
            var limit by remember { mutableStateOf(BoardOptions.dataLimitGb(ctx)) }
            var day by remember { mutableStateOf(BoardOptions.dataResetDay(ctx)) }
            Stepper("Monthly limit", if (limit == 0) "None" else "$limit GB", colors, limit > 0, limit < 999, { by ->
                // Whole gigabytes up to ten, then in fives: nobody taps their way to 100.
                limit = when {
                    by > 0 -> if (limit < 10) limit + 1 else limit / 5 * 5 + 5
                    limit <= 10 -> limit - 1
                    else -> (limit - 1) / 5 * 5
                }
                BoardOptions.setDataLimitGb(ctx, limit); changed()
            })
            Stepper("Starts again on day", "$day", colors, day > 1, day < 31, { by ->
                day += by
                BoardOptions.setDataResetDay(ctx, day); changed()
            })
        }
        "steps" -> OptionsCard(colors) {
            var allowed by remember(resumeTick) { mutableStateOf(StepsProvider.hasPermission(ctx)) }
            if (!allowed) Permission(
                Manifest.permission.ACTIVITY_RECOGNITION, "Allow physical activity", colors,
                "Needs the phone's step counter. Steps are kept on this phone, and the week fills in from today.",
            ) { allowed = it; changed() }
            var goal by remember { mutableStateOf(BoardOptions.stepGoal(ctx)) }
            Stepper("Daily goal", String.format(Locale.getDefault(), "%,d", goal), colors, goal > 1_000, goal < 50_000, { by ->
                goal += by * 500
                BoardOptions.setStepGoal(ctx, goal); changed()
            })
        }
        "world_clock" -> OptionsCard(colors) { ClockOptions(ctx, colors, blue, changed) }
        Presets.TOGGLES_ID -> OptionsCard(colors) { ToggleOptions(ctx, resumeTick, colors, blue, changed) }
    }
}

@Composable
private fun OptionsCard(colors: CouiPageColors, content: @Composable () -> Unit) = Column(
    Modifier
        .fillMaxWidth()
        .clip(CouiShape(24.dp, 3f))
        .background(colors.card)
        .padding(18.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
) { content() }

@Composable
private fun Note(text: String, colors: CouiPageColors) =
    CouiText(text = text, kind = CouiTextKind.ItemSummary, color = colors.summary)

@Composable
private fun Permission(permission: String, button: String, colors: CouiPageColors, why: String, onAnswer: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refused = !it
        onAnswer(it)
    }
    Note(if (refused) "$why If Android no longer asks, switch it on in the app's settings." else why, colors)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CouiButton(modifier = Modifier.weight(1f), onClick = { ask.launch(permission) }, style = CouiButtonStyle.Secondary) {
            CouiText(text = button, kind = CouiTextKind.Button)
        }
        if (refused) CouiButton(modifier = Modifier.weight(1f), onClick = {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }
        }, style = CouiButtonStyle.Secondary) {
            CouiText(text = "App settings", kind = CouiTextKind.Button)
        }
    }
}

private fun openUsageAccess(ctx: Context) {
    // Straight to this app's own switch where the phone supports it, else the list of apps.
    val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    if (runCatching { ctx.startActivity(own) }.isFailure) {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            .onFailure { toast(ctx, "Settings → Usage access → WidgetLab") }
    }
}

/** A label, and its value between a minus and a plus. */
@Composable
private fun Stepper(
    label: String, value: String, colors: CouiPageColors, canLess: Boolean, canMore: Boolean, onStep: (Int) -> Unit,
) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    CouiText(text = label, kind = CouiTextKind.ItemTitle, color = colors.title, modifier = Modifier.weight(1f))
    Round("−", "Less, $label", colors, canLess) { onStep(-1) }
    androidx.compose.material3.Text(
        value, color = colors.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        maxLines = 1, modifier = Modifier.widthIn(min = 76.dp).padding(horizontal = 8.dp),
    )
    Round("+", "More, $label", colors, canMore) { onStep(1) }
}

@Composable
private fun Round(sign: String, says: String, colors: CouiPageColors, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier
        .size(44.dp)
        .clip(CouiCapsuleShape)
        .background(colors.background)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = says },
    contentAlignment = Alignment.Center,
) {
    androidx.compose.material3.Text(sign, color = if (enabled) colors.title else colors.disabled, fontSize = 22.sp)
}

@Composable
private fun SwitchRow(label: String, note: String, colors: CouiPageColors, on: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = TRAILING_GAP)) {
            CouiText(text = label, kind = CouiTextKind.ItemTitle, color = colors.title)
            CouiText(text = note, kind = CouiTextKind.ItemSummary, color = colors.summary)
        }
        Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = label })
    }

/** A text button in the brand blue, for a small action inside a row. */
@Composable
private fun Action(text: String, says: String, blue: Color, onClick: () -> Unit) = androidx.compose.material3.Text(
    text, color = blue, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1,
    modifier = Modifier
        .clip(CouiCapsuleShape)
        .clickable(role = Role.Button, onClickLabel = says, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 12.dp),
)

// ---------------------------------------------------------------- countdown

@Composable
private fun CountdownOptions(ctx: Context, colors: CouiPageColors, blue: Color, changed: () -> Unit) {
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
    if (list.isEmpty()) Note("No dates yet, so it counts to New Year. Add your own and the nearest one goes on the ring; the 4×2 shows the next two as well.", colors)
    for (c in list) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val day = remember(c.date) { runCatching { LocalDate.parse(c.date) }.getOrNull() }
        Column(Modifier.weight(1f)) {
            CouiText(text = c.name, kind = CouiTextKind.ItemTitle, color = colors.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CouiText(
                text = (day?.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())) ?: c.date) +
                    if (day != null && day.isBefore(today)) " · passed" else "",
                kind = CouiTextKind.ItemSummary, color = colors.summary,
            )
        }
        Action("Remove", "Remove ${c.name}", blue) { save(list - c) }
    }
    CouiButton(modifier = Modifier.fillMaxWidth(), onClick = {
        name = ""
        date = today.plusDays(1)
        adding = true
    }, style = CouiButtonStyle.Secondary) { CouiText(text = "Add a date", kind = CouiTextKind.Button) }

    Dialog(
        visible = adding, onDismissRequest = { adding = false }, title = "Add a date",
        confirmAction = CouiDialogAction("Save", {
            save(list + CountdownDate(name.trim(), date.toString()))
            adding = false
        }, enabled = name.isNotBlank()),
        dismissAction = CouiDialogAction("Cancel", { adding = false }),
    ) {
        UnderlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, placeholder = "What is it?",
            contentPadding = PaddingValues(vertical = 15.dp), modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(12.dp))
        CalendarPicker(
            value = date, onValueChange = { date = it }, minDate = today, maxDate = today.plusYears(20),
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

// ---------------------------------------------------------------- world clock

@Composable
private fun ClockOptions(ctx: Context, colors: CouiPageColors, blue: Color, changed: () -> Unit) {
    var cities by remember { mutableStateOf(BoardOptions.cities(ctx).filter { Cities.find(it) != null }.take(4)) }
    var four by remember { mutableStateOf(BoardOptions.clockFour(ctx)) }
    var picking by remember { mutableStateOf(-1) }
    fun save(next: List<String>) {
        cities = next
        BoardOptions.setCities(ctx, next)
        changed()
    }
    Note("The first two are the ones the smaller sizes show.", colors)
    cities.forEachIndexed { i, id ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                CouiText(text = Cities.find(id)?.name ?: id, kind = CouiTextKind.ItemTitle, color = colors.title)
                if (id == "home") CouiText(text = "Where the phone is", kind = CouiTextKind.ItemSummary, color = colors.summary)
            }
            Action("Change", "Change ${Cities.find(id)?.name}", blue) { picking = i }
            if (cities.size > 2) Action("Remove", "Remove ${Cities.find(id)?.name}", blue) { save(cities.filterIndexed { k, _ -> k != i }) }
        }
    }
    if (cities.size < 4) CouiButton(
        modifier = Modifier.fillMaxWidth(), onClick = { picking = cities.size }, style = CouiButtonStyle.Secondary,
    ) { CouiText(text = "Add a city", kind = CouiTextKind.Button) }
    SwitchRow("Four cities on the 2×2", "Off, it shows two with their skies.", colors, four) {
        four = it
        BoardOptions.setClockFour(ctx, it)
        changed()
    }
    val items = remember(cities, picking) {
        // Not a city that is already up, under its own name or as the phone's own.
        val taken = cities.filterIndexed { k, _ -> k != picking }
        val names = taken.mapNotNull { Cities.find(it)?.name }
        (if ("home" in taken) emptyList() else listOf(CouiSingleChoiceItem("home", "Where the phone is"))) +
            Cities.all.filter { it.name !in names }.map { CouiSingleChoiceItem(it.name, it.name) }
    }
    SingleChoiceDialog(
        visible = picking >= 0, onDismissRequest = { picking = -1 }, title = "Pick a city",
        items = items, selectedValue = cities.getOrNull(picking) ?: "",
        onItemSelected = { v ->
            if (picking in cities.indices) save(cities.toMutableList().also { it[picking] = v })
            else if (picking >= 0) save(cities + v)
            picking = -1
        },
        material = null,
    )
}

// ---------------------------------------------------------------- toggles

@Composable
private fun ToggleOptions(ctx: Context, resumeTick: Int, colors: CouiPageColors, blue: Color, changed: () -> Unit) {
    val canSilence = remember(resumeTick) { TogglesProvider.canSilence(ctx) }
    if (!canSilence) {
        Note("Sound can switch to silent only with Do Not Disturb access, which you allow once in Settings.", colors)
        CouiButton(modifier = Modifier.fillMaxWidth(), onClick = {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                .onFailure { toast(ctx, "Settings → Do Not Disturb access → WidgetLab") }
        }, style = CouiButtonStyle.Secondary) { CouiText(text = "Allow Do Not Disturb access", kind = CouiTextKind.Button) }
    }
    var names by remember { mutableStateOf(BoardOptions.toggleNames(ctx)) }
    SwitchRow("Names on the 2×2", "A small name under each button.", colors, names) {
        names = it
        BoardOptions.setToggleNames(ctx, it)
        changed()
    }
}
