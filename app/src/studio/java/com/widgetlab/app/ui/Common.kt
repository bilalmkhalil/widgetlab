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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.itos.coui.theme.LocalCouiDarkTheme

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
