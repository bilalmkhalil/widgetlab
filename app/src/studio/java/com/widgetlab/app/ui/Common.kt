package com.widgetlab.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.itos.coui.theme.LocalCouiDarkTheme
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.model.WidgetDesign
import com.widgetlab.app.engine.render.WallpaperAccent
import com.widgetlab.app.engine.render.WidgetRenderer

/**
 * The app wears ColorOS's own look, through COUI-Kit.
 *
 * The components read a Material theme rather than COUI's fixed palette, because `coui-material3`
 * is initialised in [com.widgetlab.app.WidgetLabApp]: that keeps the accent on the wallpaper's
 * dynamic colour, which is what the phone's own Settings does. [LocalCouiDarkTheme] tells COUI
 * which mode the Material scheme is in — it does not guess from the colours.
 *
 * The page and the cards are deliberately different surfaces: COUI reads `background` for the
 * page and `surfaceBright` for a group card, so `background` is pinned to the container tone and
 * the cards stay brighter than it.
 */
@Composable
fun WidgetLabTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme = remember(ctx, dark) {
        val dynamic = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dynamic.copy(surface = dynamic.surfaceContainer, background = dynamic.surfaceContainer)
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalCouiDarkTheme provides dark,
            LocalContentColor provides scheme.onBackground,
            content = content,
        )
    }
}

/** Renders a design with the real engine, as the home screen shows it on a tile (light or dark,
 * following the phone) in the chosen look. */
@Composable
fun rememberWidgetBitmap(
    design: WidgetDesign,
    widthDp: Float,
    heightDp: Float,
    values: Map<String, String>,
    scale: Float = 1f,
): ImageBitmap {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val dark = isSystemInDarkTheme()
    val accent = WallpaperAccent.accent(ctx, dark)
    // The chosen look's tile (Solid, Dynamic Color); the design's own for Live Blur.
    val tile = AppSettings.tileColor(ctx, AppSettings.look(ctx), dark)
    val tones = AppSettings.tones(ctx, AppSettings.look(ctx), dark)
    return remember(design, widthDp, heightDp, values, scale, accent, dark, tile, tones, Lang.current) {
        WidgetRenderer.render(ctx, design, widthDp, heightDp, density * scale, values, dark = dark, tileColor = tile, tones = tones).asImageBitmap()
    }
}

@Composable
fun WidgetImage(bitmap: ImageBitmap, widthDp: Float, heightDp: Float, scale: Float = 1f) {
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier.size((widthDp * scale).dp, (heightDp * scale).dp),
    )
}

fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
