package com.widgetlab.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Group
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.engine.data.BatteryData
import com.widgetlab.app.engine.data.ClocksData
import com.widgetlab.app.engine.data.MemoryData
import com.widgetlab.app.engine.data.MonthData
import com.widgetlab.app.engine.data.SpeedData
import com.widgetlab.app.engine.data.StepsData
import com.widgetlab.app.engine.data.StorageData
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.LAUNCHER_BLUR_CORNER_DP
import com.widgetlab.app.widget.WidgetSizes
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.tr

private const val IN_A_ROW = 3
private val RING = 2.dp
private val RING_GAP = 3.dp

/**
 * What the pictures of a widget's styles are drawn from, so that what sets them apart is in view:
 * Battery with earbuds and a watch connected, Month with events, Storage with every kind, Memory with apps and system, Steps with a week, Network speed with a busy minute, the clocks with their weather, cities and an alarm.
 */
internal fun styleSample(id: String): Map<String, String>? = when (Presets.stylesOf(id)) {
    null -> null
    Presets.batteryStyles -> BatteryData.sampleValues
    Presets.monthStyles -> MonthData.sampleValues
    Presets.storageStyles -> StorageData.sampleValues
    Presets.memoryStyles -> MemoryData.sampleValues
    Presets.stepsStyles -> StepsData.sampleValues
    Presets.speedStyles -> SpeedData.sampleValues
    else -> ClocksData.sampleValues
}

/** The styles of a widget as small pictures. Picking one shows it above, and Add then adds that one. */
@Composable
internal fun StyleCard(styles: List<Pair<String, WidgetDesign>>, chosen: String, size: WidgetSizes.GridSize, colors: CouiPageColors, onPick: (String) -> Unit) {
    val blue = brandBlue()
    Group(title = tr("Style"), colors = colors) {
        Column(
            Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(horizontal = CouiPageDefaults.rowPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            for (row in styles.chunked(IN_A_ROW)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((name, design) in row) {
                    val on = design.id == chosen
                    val source = remember { MutableInteractionSource() }
                    Column(
                        Modifier
                            .weight(1f)
                            .couiButtonFeedback(CouiTheme.isDark, source, true, list = true)
                            .selectable(on, source, null, true, Role.RadioButton) { onPick(design.id) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val scale = (maxWidth - (RING + RING_GAP) * 2).value / size.widthDp
                            Box(
                                Modifier
                                    // Round the widget's own corner, at one distance all the way.
                                    .border(
                                        RING, if (on) blue else Color.Transparent,
                                        RoundedCornerShape((LAUNCHER_BLUR_CORNER_DP * scale).dp + RING + RING_GAP),
                                    )
                                    .padding(RING + RING_GAP),
                            ) {
                                WidgetImage(
                                    rememberWidgetBitmap(design, size.widthDp, size.heightDp, styleSample(design.id).orEmpty(), scale),
                                    size.widthDp, size.heightDp, scale,
                                )
                            }
                        }
                        CouiText(
                            text = tr(name),
                            kind = CouiTextKind.ItemValue,
                            color = if (on) blue else colors.title,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                // A row that is not full keeps its pictures as large as the others'.
                repeat(IN_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
