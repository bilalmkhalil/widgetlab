package com.widgetlab.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Item
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.render.WallpaperPalette
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.engine.store.DesignRepository
import com.widgetlab.app.engine.tr
import com.widgetlab.app.helper.WidgetHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The two widgets of the preview, both 2 x 2, and the gap between them. */
private const val TILE_DP = 150f
private val BETWEEN = 12.dp

/**
 * Dynamic Color's palettes, unfolded under its row as the glass materials are under Live Blur's:
 * two widgets in the chosen one, and the five to choose from, in the colours they have right now.
 */
@Composable
internal fun PalettePanel(selected: WallpaperPalette, resumeTick: Int, colors: CouiPageColors, onPick: (WallpaperPalette) -> Unit) {
    val ctx = LocalContext.current
    val dark = CouiTheme.isDark
    // Asked again on coming back: the wallpaper may be another by then.
    val tones = remember(resumeTick, dark) { WallpaperPalette.entries.associateWith { it.tones(ctx, dark) } }
    Divider()
    Column(
        Modifier.padding(start = CouiPageDefaults.rowPadding, end = CouiPageDefaults.rowPadding, top = 14.dp, bottom = 4.dp),
    ) {
        val values by produceState(emptyMap<String, String>()) {
            value = withContext(Dispatchers.Default) { WidgetHelper.values(ctx) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = ((maxWidth - BETWEEN) / 2).value / TILE_DP
            val density = LocalDensity.current.density
            val now = tones.getValue(selected)
            Row(horizontalArrangement = Arrangement.spacedBy(BETWEEN)) {
                for (id in listOf(Presets.TOGGLES_ID, Presets.storageStyles[0].second.id)) {
                    val design = remember(id) { DesignRepository.find(ctx, id) }
                    val bmp = remember(now, values, scale, Lang.current) {
                        WidgetRenderer.render(ctx, design, TILE_DP, TILE_DP, density * scale, values, dark = dark, tileColor = now.tile, tones = now).asImageBitmap()
                    }
                    WidgetImage(bmp, TILE_DP, TILE_DP, scale)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Choices(WallpaperPalette.entries.size) { outer, slot ->
            for (p in WallpaperPalette.entries) {
                val t = tones.getValue(p)
                Choice(p.title, p == selected, colors, outer, slot, { onPick(p) }) {
                    // A widget at its smallest: the tile, a button that is on and one that is off, and a line of words.
                    Canvas(Modifier.matchParentSize().background(Color(t.tile)).border(1.dp, Color(t.fg).copy(alpha = 0.12f), RoundedCornerShape(18.dp))) {
                        val r = size.width * 0.17f
                        drawCircle(Color(t.accent), r, Offset(size.width * 0.31f, size.height * 0.36f))
                        drawCircle(Color(t.over(t.accent, 0.3f)), r, Offset(size.width * 0.69f, size.height * 0.36f))
                        val line = size.height * 0.075f
                        for ((c, y, to) in listOf(Triple(t.fg, 0.68f, 0.78f), Triple(t.fg2, 0.82f, 0.56f))) drawLine(
                            Color(c), Offset(size.width * 0.18f, size.height * y), Offset(size.width * to, size.height * y), line,
                            androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
    Item(title = { TitleText(selected.title, colors) }, summary = { SummaryText(selected.summary, colors) })
    Item(
        icon = { Icon(imageVector = CouiIcons.Outlined.Info, contentDescription = null, tint = colors.summary) },
        title = { SummaryText(tr("Your phone makes these colours from your wallpaper. With a new wallpaper the widgets change too."), colors) },
    )
}
