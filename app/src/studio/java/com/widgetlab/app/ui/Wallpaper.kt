package com.widgetlab.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.widgetlab.app.R
import kotlin.math.roundToInt

/** How far the wallpaper is moved up on a page, so that a picture at its top shows the mountain and not only sky. */
internal val LocalWallDrop = compositionLocalOf<Dp> { 0.dp }

/**
 * Draws the bundled wallpaper behind this box, pinned to the window and one screen wide, the
 * same way the glass previews read it, so the picture around a widget matches the blur in it.
 */
@Composable
internal fun Modifier.wallpaperBehind(): Modifier {
    val wall = ImageBitmap.imageResource(R.drawable.live_preview_wallpaper)
    val view = LocalView.current
    val drop = with(LocalDensity.current) { LocalWallDrop.current.toPx() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawBehind {
            val origin = Offset(origin.x, origin.y + drop)
            val w = view.rootView.width.toFloat().coerceAtLeast(size.width)
            val h = w * WALL_ASPECT
            drawImage(
                wall,
                dstOffset = IntOffset(-origin.x.roundToInt(), -origin.y.roundToInt()),
                dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
            // On a window taller than the picture it carries on mirrored, as under the glass.
            val foot = h.roundToInt() - origin.y.roundToInt()
            if (foot < size.height) scale(1f, -1f, Offset(0f, foot.toFloat())) {
                drawImage(
                    wall,
                    dstOffset = IntOffset(-origin.x.roundToInt(), -origin.y.roundToInt()),
                    dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
            }
        }
}
