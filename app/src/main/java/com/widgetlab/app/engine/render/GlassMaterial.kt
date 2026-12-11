package com.widgetlab.app.engine.render

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.widgetlab.app.engine.GlassSpec
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws one glass material into a widget's bitmap: a tint over the launcher's live blur, and the
 * soft glow some materials carry inside the edge.
 *
 * What is behind the tint is the launcher's, not ours. Nothing here copies the wallpaper, so
 * nothing slides out of place when the Home screen is swiped. The line on the outline is not
 * here either, but it is drawn: see [ContourGlow], which the renderer calls over the content.
 */
object GlassMaterial {

    /**
     * Paints [spec] over the whole of [rect], rounded by [radius] — which is the launcher's
     * corner, not ours, so the material covers the blur exactly. [d] is px per dp, so the glow
     * keeps its size whatever the widget is rendered at.
     */
    fun draw(canvas: Canvas, rect: RectF, radius: Float, spec: GlassSpec, d: Float) {
        val shape = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        val gradient = spec.gradient?.takeIf { it.isNotEmpty() }
        val save = canvas.save()
        canvas.clipPath(shape)

        // 1. The tint: flat, or the mockup's gradient across the widget.
        if (gradient != null || spec.tint != 0) {
            canvas.drawRect(
                rect,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    if (gradient != null) {
                        shader = cssGradient(rect, gradient, spec.gradientStops, spec.gradientAngle)
                    } else {
                        color = spec.tint
                    }
                },
            )
        }

        // 2. A soft glow just inside every edge (CSS `inset 0 0 Npx`): a wide blurred stroke on
        // the outline, with the outer half clipped away by the shape.
        if (spec.innerGlow != 0 && spec.innerGlowDp > 0f) {
            val reach = spec.innerGlowDp * d
            canvas.drawPath(
                shape,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = reach * 2f
                    color = spec.innerGlow
                    maskFilter = BlurMaskFilter(reach / 2f, BlurMaskFilter.Blur.NORMAL)
                },
            )
        }
        canvas.restoreToCount(save)
    }

    /**
     * A CSS `linear-gradient(Ndeg, ...)` over [rect]: 0 degrees points up and the angle turns
     * clockwise, so the line through the centre runs along (sin a, -cos a).
     */
    private fun cssGradient(rect: RectF, colors: IntArray, stops: FloatArray?, angleDeg: Float): LinearGradient {
        val a = Math.toRadians(angleDeg.toDouble())
        val dx = sin(a).toFloat()
        val dy = -cos(a).toFloat()
        // The gradient line is long enough that its ends reach the far corners.
        val len = abs(rect.width() * dx) + abs(rect.height() * dy)
        val cx = rect.centerX()
        val cy = rect.centerY()
        return LinearGradient(
            cx - dx * len / 2f, cy - dy * len / 2f,
            cx + dx * len / 2f, cy + dy * len / 2f,
            colors,
            stops?.takeIf { it.size == colors.size },
            Shader.TileMode.CLAMP,
        )
    }
}
