package com.widgetlab.app.engine.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.widgetlab.app.engine.EdgeGlow
import kotlin.math.max

/**
 * The lit line around a widget's edge, drawn the way the ColorOS launcher draws a Home screen
 * folder's: one hairline stroke on the outline, carrying a vertical gradient that is bright at the
 * top and bottom and almost gone through the middle, so the widget reads as a pane of glass lit
 * from above and below.
 *
 * This is the launcher's own construction, from `com.android.launcher3.drawable.GlassDrawable`
 * (`createForFolder`) — same stroke width, same colours, same stops, same vertical gradient across
 * the full bounds, same inset. See [EdgeGlow] for the values and where each comes from.
 *
 * Why we draw it rather than let the launcher. The launcher's blur drawable carries a stroke
 * effect of its own (`vn.b`, "gradientStroke"), but it is gated on `zn.e.b()`, which wants a
 * non-zero line width, and the only params handed to it anywhere in the launcher are
 * `new zn.e(0)` — all zeroes. That gate never opens, so a widget's live blur is left with no edge
 * at all while the folder beside it has one. This puts the folder's edge on our widgets.
 */
object ContourGlow {

    /**
     * Strokes [spec] around [rect], rounded by [radius] px — the corner the launcher clips the
     * live blur to, so the line lands on the blur's own outline. [d] is px per dp.
     *
     * Call this last. The line is a hairline on the very edge and content keeps clear of it, but a
     * full-bleed graphic (a moon's glow, an image) would swallow it if it were drawn underneath.
     */
    fun draw(canvas: Canvas, rect: RectF, radius: Float, spec: EdgeGlow, d: Float) {
        val width = spec.widthDp * d
        if (width <= 0f || spec.colors.isEmpty()) return
        // The stroke straddles the path, so the path is pulled in by half a width to leave the
        // line's outer edge exactly on the widget's edge. The launcher insets the folder's the
        // same way, and takes the same half-width off the corner so the curve still fits.
        val border = RectF(rect).apply { inset(width / 2f, width / 2f) }
        if (border.width() <= 0f || border.height() <= 0f) return
        val corner = max(radius - width / 2f, 0f)

        canvas.drawPath(
            Path().apply { OplusSmooth.addSmoothRoundRect(this, border, corner) },
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = width
                // Top to bottom of the whole widget, not of the inset rect: the launcher measures
                // the run across the bounds, so the bright ends land on the outermost pixels.
                shader = LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    spec.colors, spec.stops, Shader.TileMode.CLAMP,
                )
            },
        )
    }
}
