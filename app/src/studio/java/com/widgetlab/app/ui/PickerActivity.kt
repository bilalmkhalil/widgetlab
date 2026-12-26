package com.widgetlab.app.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.style.TextOverflow
import com.itos.coui.theme.CouiTheme
import com.itos.coui.radiobutton.RadioButton
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Footer
import com.itos.coui.layout.Scaffold
import androidx.compose.material3.Text
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.topappbar.TopAppBar
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.data.BatteryData
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.helper.WidgetHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.tr

/**
 * The design picker for one widget. The helper opens it when the launcher sets a widget up, and
 * takes the answer back: nothing about the widget itself is known or saved here.
 */
class PickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        enableEdgeToEdge()
        setContent {
            WidgetLabTheme {
                PickerScreen(
                    current = intent.getStringExtra(Bridge.EXTRA_DESIGN) ?: Presets.DEFAULT_ID,
                    onSave = {
                        setResult(Activity.RESULT_OK, Intent().putExtra(Bridge.EXTRA_DESIGN, it))
                        finish()
                    },
                    onCancel = { finish() },
                )
            }
        }
    }
}

private const val TILE_DP = 160f
private const val TILE_H_DP = 160f

@Composable
private fun PickerScreen(current: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val colors = CouiPageDefaults.themeColors()
    // Every style of Battery on its own here: this is where the one placed is chosen or changed.
    val designs = remember {
        Presets.batteryStyles.map { (style, d) -> "${d.title}, ${tr(style)}" to d } +
            DesignRepository.all(ctx).filter { it.id != Presets.battery.id }.map { it.title to it }
    }
    var designId by remember { mutableStateOf(current) }
    val values by produceState(emptyMap<String, String>()) {
        value = withContext(Dispatchers.Default) { WidgetHelper.values(ctx) }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.background,
        // Plain Text: the bar supplies the title style through the slot.
        topBar = { TopAppBar(title = { Text(tr("Pick a widget"), maxLines = 1) }) },
        bottomBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    // Solid: the grid scrolls under it, and Cancel is see-through.
                    .background(colors.background)
                    .navigationBarsPadding()
                    .padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CouiButton(modifier = Modifier.weight(1f), onClick = onCancel) {
                    CouiText(text = tr("Cancel"), kind = CouiTextKind.Button)
                }
                CouiButton(
                    modifier = Modifier.weight(1f),
                    onClick = { onSave(designId) },
                    style = CouiButtonStyle.Primary,
                ) {
                    CouiText(text = tr("Save"), kind = CouiTextKind.Button)
                }
            }
        },
    ) { inner ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().consumeWindowInsets(inner).selectableGroup(),
            overscrollEffect = rememberCouiOverscrollEffect(),
            contentPadding = PaddingValues(
                start = CouiPageDefaults.horizontalMargin,
                end = CouiPageDefaults.horizontalMargin,
                top = inner.calculateTopPadding(),
                bottom = inner.calculateBottomPadding(),
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Footer(
                    text = tr("All widgets share one look: live blur, colour or solid. You set it in the WidgetLab app."),
                    color = colors.summary,
                )
            }
            items(designs, key = { it.second.id }) { (name, d) ->
                val selected = d.id == designId
                val source = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .clip(CouiPageDefaults.shape)
                        .background(colors.card)
                        .couiButtonFeedback(CouiTheme.isDark, source, true, list = true)
                        .selectable(selected, source, null, true, Role.RadioButton) { designId = d.id }
                        .padding(10.dp),
                ) {
                    BoxWithConstraints(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(TILE_DP / TILE_H_DP)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.background),
                        contentAlignment = Alignment.Center,
                    ) {
                        val scale = maxWidth.value / TILE_DP
                        // Battery's with earbuds and a watch connected, which is what sets its styles apart.
                        val shown = if (Presets.batteryStyles.any { it.second === d }) BatteryData.sampleValues else values
                        WidgetImage(rememberWidgetBitmap(d, TILE_DP, TILE_H_DP, shown, scale), TILE_DP, TILE_H_DP, scale)
                    }
                    Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CouiText(
                            modifier = Modifier.weight(1f),
                            text = name,
                            kind = CouiTextKind.ItemTitle,
                            color = if (selected) colors.accent else colors.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        RadioButton(selected = selected)
                    }
                }
            }
        }
    }
}
