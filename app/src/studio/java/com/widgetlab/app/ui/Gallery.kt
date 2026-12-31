package com.widgetlab.app.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.widget.WidgetSizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Reads every value once, then keeps reading while [live] -- a chart of the last few minutes
 * only fills in if somebody keeps asking. One second is the preview's own beat; a placed widget
 * is slower, since this only runs while the page is actually on screen.
 */
internal suspend fun liveValues(ctx: Context, live: Boolean, cities: Boolean = false, onValues: (Map<String, String>) -> Unit) {
    while (true) {
        onValues(withContext(Dispatchers.Default) { WidgetHelper.values(ctx, cities) })
        if (!live) return
        delay(1_000L)
    }
}

/** The widgets that show the weather where the phone is. */
internal val WANTS_LOCATION = setOf(
    "day_arc", "hours", "clock_weather", "clock_marks", "clock_roman", "weather_clock", Presets.WEATHER_CLOCK_TWO_ID, "weather_clock_sky",
)

/**
 * A widget at life size, on the page's own background.
 *
 * With [onWallpaper] (the home page and a design's own page) a Live Blur widget sits on the
 * bundled wallpaper, blurred under the glass, the same picture the Settings preview uses, so it
 * shows what the material does over a real picture. Without it the tint and glow sit on the page
 * colour.
 */
@Composable
internal fun WidgetOnField(
    design: WidgetDesign,
    values: Map<String, String>,
    size: WidgetSizes.GridSize,
    look: WidgetLook,
    variation: GlassVariation,
    flushWidthDp: Float,
    cardColor: Int,
    modifier: Modifier = Modifier,
    onWallpaper: Boolean = false,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val dark = isSystemInDarkTheme()
    val seeThrough = look == WidgetLook.LIVE_BLUR
    // On Live Blur the card is painted INSIDE the bitmap, under the glass, rather than behind
    // the composable: the widget's outline is ColorOS's smooth corner, not a circular arc, so a
    // Compose shape behind it would not meet the same edge. Step 1 of the renderer fills this,
    // step 1b lays the glass over it, and the final clip rounds both at once.
    val tile = remember(look, dark, cardColor) {
        if (look == WidgetLook.LIVE_BLUR) cardColor else AppSettings.tileColor(ctx, look, dark)
    }
    val glass = if (seeThrough) variation.specFor(ctx) else null
    // On the home page a Live Blur preview sits on the same wallpaper as the Settings preview,
    // blurred under the glass, instead of on the card's colour.
    val wallpaper = onWallpaper && seeThrough
    BoxWithConstraints(modifier) {
        // One scale per page, set by the caller: whichever width it names is the one that reaches
        // the page margins exactly, and every other size is drawn against that same ruler. On the
        // grid that is this tile's own widget, so previews sit flush left and right with no slack
        // around them; on a design's page it is the widest size, so the rest stay honestly smaller.
        val scale = maxWidth.value / flushWidthDp
        // Drawn off the main thread: a full-width preview is a big bitmap.
        val mask = remember(size, scale, wallpaper, density) {
            if (!wallpaper) null else glassMask(
                (size.widthDp * density * scale).roundToInt(),
                (size.heightDp * density * scale).roundToInt(),
                com.widgetlab.app.engine.render.LAUNCHER_BLUR_CORNER_DP * density * scale,
            )
        }
        val bmp by produceState<ImageBitmap?>(null, design, values, size, dark, tile, glass, scale, wallpaper) {
            value = withContext(Dispatchers.Default) {
                WidgetRenderer.render(
                    ctx, design, size.widthDp, size.heightDp, density * scale, values,
                    tile = !wallpaper, dark = dark, blur = seeThrough, tileColor = tile, glass = glass,
                    // The preview card is white in light mode, so blurred content has to ink
                    // itself dark or it vanishes into it. On the wallpaper it inks as it does
                    // on the Home screen.
                    onLight = !dark && !wallpaper,
                ).asImageBitmap()
            }
        }
        Box(
            Modifier.fillMaxWidth().height((size.heightDp * scale).dp),
            contentAlignment = Alignment.Center,
        ) {
            // The lit edge is in the bitmap (see ContourGlow), on the same corner the launcher
            // clips the blur to, so the preview needs nothing of its own.
            if (mask != null) {
                WallpaperUnderGlass(mask, Modifier.size((size.widthDp * scale).dp, (size.heightDp * scale).dp))
            }
            bmp?.let { WidgetImage(it, size.widthDp, size.heightDp, scale) }
        }
    }
}
