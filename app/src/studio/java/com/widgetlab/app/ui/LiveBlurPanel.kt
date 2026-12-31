package com.widgetlab.app.ui

import android.graphics.RectF
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asImageBitmap
import com.itos.coui.layout.Item
import com.itos.coui.icons.CouiIcons
import com.itos.coui.icon.Icon
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import com.widgetlab.app.helper.WidgetHelper
import com.widgetlab.app.R
import com.widgetlab.app.engine.GlassVariation
import com.widgetlab.app.engine.render.GlassMaterial
import com.widgetlab.app.engine.render.LAUNCHER_BLUR_CORNER_DP
import com.widgetlab.app.engine.render.WidgetRenderer
import com.widgetlab.app.engine.store.DesignRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.tr

/*
 * Live Blur's materials, as drawn on the WidgetLab canvas ("Settings · Live Blur preview"):
 * a small home screen with the Today 2 × 2 in the chosen glass, lenses that show each material
 * over the same patch of wallpaper, one readout line and a one-sentence note.
 *
 * The wallpaper is a bundled picture, not the phone's: reading the real one needs a storage
 * permission the app does not ask for, and the app never touches the wallpaper itself.
 */

/** Height over width of the bundled wallpaper (909 × 2000). */
internal const val WALL_ASPECT = 2000f / 909f

/** How far down the wallpaper the preview starts, as a share of its width: the peak and clouds. */
private const val STAGE_DROP = 0.70f

/** The preview's widget: the Today 2 × 2. */
private const val TILE_DP = 150f
private val STAGE_H = 190.dp

/** The live blur the launcher puts behind a widget, approximated for the preview. */
private val PREVIEW_BLUR = 22.dp

/** The lenses show the wallpaper at the canvas's 356 dp width, at the peak's edge on the sky. */
private val LENS_WALL_W = 356.dp
private val LENS_DX = (-200).dp
private val LENS_DY = (-296).dp
private val LENS = 56.dp
private val LENS_INSET = 10.dp
private val LENS_GAP = 6.dp

@Composable
internal fun LiveBlurPanel(selected: GlassVariation, colors: CouiPageColors, onPick: (GlassVariation) -> Unit) {
    val dark = CouiTheme.isDark
    Divider()
    Column(
        Modifier.padding(start = CouiPageDefaults.rowPadding, end = CouiPageDefaults.rowPadding, top = 14.dp, bottom = 4.dp),
    ) {
        Stage(selected)
        Spacer(Modifier.height(16.dp))
        Choices(GlassVariation.entries.size) { outer, slot ->
            for (v in GlassVariation.entries) Lens(v, v == selected, colors, outer, slot) { onPick(v) }
        }
    }
    Item(title = { TitleText(selected.title, colors) }, summary = { SummaryText(selected.summary, colors) })
    Item(
        icon = { Icon(imageVector = CouiIcons.Outlined.Info, contentDescription = null, tint = colors.summary) },
        title = {
            SummaryText(
                tr("Your launcher blurs the wallpaper and draws the edge. The material sets the tint and glow."),
                colors,
            )
        },
    )
}

/**
 * [n] choices share a row: each gets an equal slot, and fills it up to its full size, so a narrow
 * phone shrinks them rather than cutting the last one off.
 */
@Composable
internal fun Choices(n: Int, content: @Composable (outer: Dp, slot: Dp) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val slot = (maxWidth - LENS_GAP * (n - 1)) / n
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { content(minOf(LENS + 8.dp, slot), slot) }
}

/** The wallpaper with the Today 2 × 2 on it, the wallpaper blurred under the tile. */
@Composable
private fun Stage(variation: GlassVariation) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val design = remember { DesignRepository.find(ctx, "day_arc") }
    val values by produceState(emptyMap<String, String>()) {
        value = withContext(Dispatchers.Default) { WidgetHelper.values(ctx) }
    }
    val bmp = remember(variation, values, Lang.current) {
        WidgetRenderer.render(
            ctx, design, TILE_DP, TILE_DP, density, values,
            tile = false, blur = true, glass = variation.specFor(ctx),
        ).asImageBitmap()
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(STAGE_H)
            .clip(RoundedCornerShape(16.dp)),
    ) {
        val wallW = maxWidth
        val dy = -(wallW * STAGE_DROP)
        val tileX = (maxWidth - TILE_DP.dp) / 2
        val tileY = (STAGE_H - TILE_DP.dp) / 2
        Wallpaper(wallW, 0.dp, dy, Modifier.matchParentSize())
        // The blur under the tile, cut with the tile's own outline (see [glassMask]).
        val tilePx = (TILE_DP * density).roundToInt()
        val mask = remember(tilePx) { glassMask(tilePx, tilePx, LAUNCHER_BLUR_CORNER_DP * density) }
        Box(
            Modifier
                .offset(tileX, tileY)
                .size(TILE_DP.dp)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawImage(mask, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), blendMode = BlendMode.DstIn)
                }
                .blur(PREVIEW_BLUR, BlurredEdgeTreatment.Rectangle),
        ) {
            Wallpaper(wallW, -tileX, dy - tileY, Modifier.matchParentSize())
        }
        Box(Modifier.offset(tileX, tileY)) { WidgetImage(bmp, TILE_DP, TILE_DP) }
    }
}

/** One material: the same patch of wallpaper, with that glass over its middle. */
@Composable
private fun Lens(v: GlassVariation, selected: Boolean, colors: CouiPageColors, outer: Dp, slot: Dp, onPick: () -> Unit) {
    val ctx = LocalContext.current
    Choice(v.title, selected, colors, outer, slot, onPick) {
        Wallpaper(LENS_WALL_W, LENS_DX, LENS_DY, Modifier.matchParentSize())
        Wallpaper(
            LENS_WALL_W, LENS_DX, LENS_DY,
            Modifier
                .matchParentSize()
                .drawWithContent {
                    val i = LENS_INSET.toPx()
                    val shape = Path().apply {
                        addRoundRect(RoundRect(i, i, size.width - i, size.height - i, CornerRadius(8.dp.toPx())))
                    }
                    clipPath(shape) { this@drawWithContent.drawContent() }
                }
                .blur(8.dp, BlurredEdgeTreatment.Rectangle),
        )
        Canvas(Modifier.matchParentSize().padding(LENS_INSET)) {
            drawIntoCanvas { c ->
                GlassMaterial.draw(
                    c.nativeCanvas, RectF(0f, 0f, size.width, size.height),
                    8.dp.toPx(), v.specFor(ctx), density,
                )
            }
        }
    }
}

/** One of a row of choices, a material or a palette: a square of it, ringed when chosen, over its name. */
@Composable
internal fun Choice(title: String, selected: Boolean, colors: CouiPageColors, outer: Dp, slot: Dp, onPick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val ring by animateColorAsState(if (selected) colors.accent else Color.Transparent, tween(180), label = "ring")
    val label by animateColorAsState(if (selected) colors.accent else colors.summary, tween(180), label = "label")
    Column(
        Modifier.width(slot).selectable(selected = selected, role = Role.RadioButton, onClick = onPick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Accent ring, a gap in the card's colour, then the lens: the ring never touches the glass.
        Box(
            Modifier
                .size(outer)
                .clip(RoundedCornerShape(22.dp))
                .background(ring)
                .padding(2.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.card)
                .padding(2.dp)
                .clip(RoundedCornerShape(18.dp)),
            content = content,
        )
        Spacer(Modifier.height(6.dp))
        // A long name may use the gap beside its slot rather than lose its last letters.
        CouiText(
            modifier = Modifier.wrapContentWidth(unbounded = true),
            text = title, kind = CouiTextKind.ItemValue, color = label, maxLines = 1,
        )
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
