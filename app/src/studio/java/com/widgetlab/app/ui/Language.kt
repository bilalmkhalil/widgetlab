package com.widgetlab.app.ui

import android.content.Context
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.radiobutton.RadioButton
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr
import com.widgetlab.app.update.WhatsNew
import com.itos.coui.text.Text as CouiText

/** The Language row in Settings, and the list it opens. */
@Composable
internal fun LanguageGroup(colors: CouiPageColors, onLanguage: (String) -> Unit) {
    val ctx = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    val choice = remember(Lang.current, picking) { Lang.choice(ctx) }
    Group(title = tr("Language"), colors = colors) {
        LinkRow(tr("App and widgets"), if (choice == Lang.PHONE) tr("Phone language") else Lang.nameOf(choice), colors) { picking = true }
    }
    val phones = remember { Lang.ofPhone(ctx) }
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

/** Only where nobody has chosen yet: a new install, not an update, and not once it has been answered. */
private fun due(ctx: Context) = !Lang.chosen(ctx) && WhatsNew.newInstall(ctx) && Lang.all(ctx).size > 1

/**
 * The first thing a new install shows: every language there is, by its own name, on the phone's own
 * to begin with. A tap changes the app straight away, this page with it. True while it is up.
 */
@Composable
internal fun languageSheet(onLanguage: (String) -> Unit): Boolean {
    val ctx = LocalContext.current
    val colors = pageColors()
    val visible = rememberSaveable { mutableStateOf(due(ctx)) }
    // Put away without a tap, by Continue or a swipe, it stays with the phone's.
    LaunchedEffect(visible.value) { if (!visible.value && due(ctx)) Lang.choose(ctx, Lang.PHONE) }
    BottomSheet(
        visible = visible,
        sheetHeight = FULL_SHEET,
        nestedScrollEnabled = true,
        showDragHandle = true,
        colors = CouiSheetDefaults.colors(CouiTheme.isDark).copy(surface = colors.background, title = colors.title),
        material = null,
        titleContent = { CouiText(text = tr("Language"), kind = CouiTextKind.SheetTitle) },
    ) {
        SummaryText(
            tr("For the app and your widgets. You can change it later in Settings."), colors,
            modifier = Modifier.padding(horizontal = CouiPageDefaults.horizontalMargin + CouiPageDefaults.rowPadding, vertical = 8.dp),
        )
        Group(colors = colors) {
            Column(Modifier.selectableGroup()) {
                Lang.all(ctx).forEachIndexed { i, code ->
                    if (i > 0) Divider()
                    val on = code == Lang.code
                    val source = remember(code) { MutableInteractionSource() }
                    Item(
                        modifier = Modifier
                            .couiButtonFeedback(CouiTheme.isDark, source, true, list = true)
                            .selectable(on, source, null, true, Role.RadioButton) {
                                // The phone's own is followed rather than fixed, should the phone's change.
                                onLanguage(if (code == Lang.ofPhone(ctx)) Lang.PHONE else code)
                            },
                        title = { TitleText(Lang.nameOf(code), colors) },
                        trailing = { RadioButton(selected = on) },
                    )
                }
            }
        }
        CouiButton(
            modifier = Modifier.fillMaxWidth().padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 16.dp),
            onClick = { visible.value = false },
            style = CouiButtonStyle.Primary,
            colors = CouiButtonDefaults.primaryColors(accent = brandBlue()),
        ) { CouiText(text = tr("Continue"), kind = CouiTextKind.Button) }
        Spacer(Modifier.height(BOTTOM_CLEARANCE))
    }
    return visible.value
}
