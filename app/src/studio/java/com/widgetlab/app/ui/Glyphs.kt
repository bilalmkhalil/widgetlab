package com.widgetlab.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.itos.coui.icons.CouiIcons

/** The pages' icons, all COUI's own. Only a minus is not in its set, so that one is drawn to go with its plus. */
internal object Glyphs {
    val Back: ImageVector @Composable get() = CouiIcons.Outlined.Back
    val Next: ImageVector @Composable get() = CouiIcons.Filled.Next
    val Plus: ImageVector @Composable get() = CouiIcons.Outlined.Add
    val Minus = glyph("minus", "M5 12h14")
    /** The tick COUI's menus have beside what is picked. It stands at the side of its square there, and in the middle of it here. */
    val Check: ImageVector @Composable get() {
        val own = ImageVector.vectorResource(com.itos.coui.R.drawable.coui_menu_selection_checkmark)
        return remember(own) {
            ImageVector.Builder("check", 24.dp, 24.dp, 18f, 18f).addGroup(translationX = -7f, translationY = -3f).apply {
                for (line in own.root) if (line is VectorPath) addPath(
                    line.pathData, stroke = line.stroke, strokeLineWidth = line.strokeLineWidth, strokeLineCap = line.strokeLineCap, strokeLineJoin = line.strokeLineJoin,
                )
            }.clearGroup().build()
        }
    }
    val Close: ImageVector @Composable get() = CouiIcons.Outlined.Close
    val Search: ImageVector @Composable get() = CouiIcons.Outlined.Search
    val Book: ImageVector @Composable get() = CouiIcons.Filled.BookOpen
    val Bell: ImageVector @Composable get() = CouiIcons.Filled.Bell
    val Shield: ImageVector @Composable get() = CouiIcons.Filled.ShieldCheck
    val Spark: ImageVector @Composable get() = CouiIcons.Filled.Lab
    val Language: ImageVector @Composable get() = CouiIcons.Outlined.Translate
    val Widgets: ImageVector @Composable get() = CouiIcons.Filled.Grid
    val Down: ImageVector @Composable get() = CouiIcons.Filled.CloudData
    val Out: ImageVector @Composable get() = CouiIcons.Filled.CloudLink
    val NoSignal: ImageVector @Composable get() = CouiIcons.Filled.Wifi
    val Ask: ImageVector @Composable get() = CouiIcons.Filled.Send

    private fun glyph(name: String, path: String, width: Float = 1.8f) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()
}
