package com.widgetlab.app.ui

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asImageBitmap
import com.widgetlab.app.R
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.render.GlassMaterial

/** Height over width of the bundled wallpaper (909 × 2000). */
internal const val WALL_ASPECT = 2000f / 909f

/** The live blur the launcher puts behind a widget, approximated for the preview. */
private val PREVIEW_BLUR = 22.dp

/** The lenses show the wallpaper at the canvas's 356 dp width, at the peak's edge on the sky. */
private val LENS_WALL_W = 356.dp
private val LENS_DX = (-200).dp
private val LENS_DY = (-296).dp

/** A material: the same patch of wallpaper, with that glass, [across] wide and round by [corner], over its middle. */
@Composable
internal fun LensPicture(v: GlassVariation, corner: Dp, modifier: Modifier, across: Dp) {
    val ctx = LocalContext.current
    Box(modifier, contentAlignment = Alignment.Center) {
        Wallpaper(LENS_WALL_W, LENS_DX, LENS_DY, Modifier.matchParentSize())
        Wallpaper(
            LENS_WALL_W, LENS_DX, LENS_DY,
            Modifier
                .matchParentSize()
                .drawWithContent {
                    val x = (size.width - across.toPx()) / 2
                    val y = (size.height - across.toPx()) / 2
                    val shape = Path().apply { addRoundRect(RoundRect(x, y, size.width - x, size.height - y, CornerRadius(corner.toPx()))) }
                    clipPath(shape) { this@drawWithContent.drawContent() }
                }
                .blur(8.dp, BlurredEdgeTreatment.Rectangle),
        )
        Canvas(Modifier.size(across)) {
            drawIntoCanvas { c ->
                GlassMaterial.draw(c.nativeCanvas, RectF(0f, 0f, size.width, size.height), corner.toPx(), v.specFor(ctx), density)
            }
        }
    }
}

/**
 * The bundled wallpaper drawn [width] wide and moved by ([dx], [dy]), clipped to whatever the
 * caller lays it into.
 */
@Composable
private fun Wallpaper(width: Dp, dx: Dp, dy: Dp, modifier: Modifier) {
    Image(
        painter = painterResource(R.drawable.live_preview_wallpaper),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = modifier.layout { m, c ->
            val pw = width.roundToPx()
            val p = m.measure(Constraints.fixed(pw, (pw * WALL_ASPECT).toInt()))
            layout(c.maxWidth, c.maxHeight) { p.place(dx.roundToPx(), dy.roundToPx()) }
        },
    )
}

/**
 * The outline a Live Blur bitmap is cut to, [w] x [h] px at [cornerPx], as an alpha mask: drawn
 * the same way the renderer cuts its own corners, so the blur under a preview stops exactly where
 * the widget's tint does.
 */
internal fun glassMask(w: Int, h: Int, cornerPx: Float): ImageBitmap {
    val bmp = android.graphics.Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), android.graphics.Bitmap.Config.ALPHA_8)
    val path = android.graphics.Path()
    com.widgetlab.app.engine.render.OplusSmooth.addSmoothRoundRect(
        path, RectF(0f, 0f, w.toFloat(), h.toFloat()), kotlin.math.min(cornerPx, kotlin.math.min(w, h) / 2f),
    )
    android.graphics.Canvas(bmp).drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG))
    return bmp.asImageBitmap()
}

/**
 * The bundled wallpaper, blurred, seen through a widget's outline: what a Live Blur widget
 * shows on the Home screen. [mask] is the widget's outline (see [glassMask]).
 *
 * The wallpaper is pinned to the window, one screen wide, the way the real one sits behind the
 * Home screen; each preview shows the patch that lies under it, so scrolling moves the blur under
 * the glass just as it moves on the phone. The position is read in the draw phase only, so a scroll
 * redraws this layer without recomposing anything.
 */
@Composable
internal fun WallpaperUnderGlass(mask: ImageBitmap, modifier: Modifier = Modifier) {
    val wall = ImageBitmap.imageResource(R.drawable.live_preview_wallpaper)
    val view = androidx.compose.ui.platform.LocalView.current
    val drop = with(LocalDensity.current) { LocalWallDrop.current.toPx() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .onGloballyPositioned { origin = it.positionInWindow() }
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawImage(
                    mask,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    blendMode = BlendMode.DstIn,
                )
            }
            .blur(PREVIEW_BLUR, BlurredEdgeTreatment.Rectangle)
            .drawBehind {
                val origin = Offset(origin.x, origin.y + drop)
                val w = view.rootView.width.toFloat().coerceAtLeast(size.width)
                val h = w * WALL_ASPECT
                // The picture fills the window, and a tile that runs past the window's edge (on
                // the canvas, a tile half off screen) would blur that empty side into a white
                // haze. So the picture continues past every edge, mirrored, the way a blur
                // treats an edge: the colours just carry on.
                for (i in -1..1) for (j in -1..1) {
                    val left = -origin.x + i * w
                    val top = -origin.y + j * h
                    if (left > size.width || left + w < 0f || top > size.height || top + h < 0f) continue
                    scale(
                        scaleX = if (i == 0) 1f else -1f,
                        scaleY = if (j == 0) 1f else -1f,
                        pivot = Offset(left + w / 2f, top + h / 2f),
                    ) {
                        drawImage(
                            wall,
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                            filterQuality = FilterQuality.Medium,
                        )
                    }
                }
            },
    )
}
