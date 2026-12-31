package com.widgetlab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.widgetlab.app.engine.tr

/** The pictures of 0.7.10, in which every page of the app is laid out anew. */
internal fun layoutPictureOf(change: String): (@Composable () -> Unit)? = when (change) {
    "A new layout for every page" -> { -> PagesPicture() }
    "What is on your Home screen" -> { -> PlacedPicture() }
    "Widgets by topic" -> { -> TopicsPicture() }
    "A search that suggests" -> { -> SearchPicture() }
    "Add it and see it there" -> { -> AddedPicture() }
    "Swap a widget" -> { -> SwapPicture() }
    "One page for permissions" -> { -> AllowedPicture() }
    else -> null
}

private val PAGE = 12.dp

/** A card on the wallpaper, in the page's colours. */
@Composable
private fun Sheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().background(pageColors().background, RoundedCornerShape(20.dp)).padding(PAGE),
    verticalArrangement = Arrangement.spacedBy(PAGE), content = content,
)

@Composable
private fun Bar(width: Dp, height: Dp = 6.dp, color: Color = tones().fill) = Box(Modifier.size(width, height).background(color, CircleShape))

/** Home, a widget's own page and Settings, small. */
@Composable
private fun PagesPicture() = Stage {
    val t = tones()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SmallPage(Modifier.weight(1f)) { wide ->
            Bar(wide * 0.6f, 8.dp, t.ink)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (id in listOf("day_arc", "battery_zones")) Thumb(id, (wide - 6.dp) / 2)
            }
            Thumb("month_dots", wide, columns = 4)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (id in listOf("steps", "storage_ruler")) Thumb(id, (wide - 6.dp) / 2)
            }
        }
        SmallPage(Modifier.weight(1f)) { wide ->
            Thumb("steps_stairs", wide)
            Bar(wide * 0.5f, 8.dp, t.ink)
            Bar(wide * 0.9f)
            Bar(wide * 0.7f)
            Spacer(Modifier.weight(1f))
            Bar(wide, 18.dp, t.button)
        }
        SmallPage(Modifier.weight(1f)) { wide ->
            Bar(wide * 0.6f, 8.dp, t.ink)
            Box(Modifier.size(wide, wide * 0.5f).clip(RoundedCornerShape(10.dp)).wallpaperBehind(), Alignment.Center) { Thumb("system_stats", wide * 0.36f) }
            for (part in listOf(0.55f, 0.4f, 0.6f, 0.45f)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(14.dp).background(t.tint, CircleShape), Alignment.Center) { Box(Modifier.size(6.dp).background(t.blue, CircleShape)) }
                Bar(wide * part)
            }
        }
    }
}

@Composable
private fun SmallPage(modifier: Modifier, content: @Composable ColumnScope.(Dp) -> Unit) =
    BoxWithConstraints(modifier.height(196.dp).background(pageColors().background, RoundedCornerShape(16.dp)).padding(8.dp)) {
        val wide = maxWidth
        Column(Modifier.matchParentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) { content(wide) }
    }

@Composable
private fun PlacedPicture() = Stage {
    Sheet {
        Words(tr("On your Home screen"), 14, bold = true)
        BoxWithConstraints {
            val one = (maxWidth - 16.dp) / 4
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Thumb("battery_zones", one)
                Thumb("month_dots", one * 2, columns = 4)
                Thumb("clock_roman", one)
            }
        }
    }
}

@Composable
private fun TopicsPicture() = Stage {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (pair in Shelf.entries.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (shelf in pair) Row(
                Modifier.weight(1f).background(tones().tint, RoundedCornerShape(16.dp)).padding(PAGE),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Thumb(shelf.ids.first(), 44.dp)
                Words(shelf.short, 14, Modifier.weight(1f), bold = true, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SearchPicture() = Stage {
    Sheet {
        val t = tones()
        Row(
            Modifier.fillMaxWidth().height(40.dp).background(cardColor(), CircleShape).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Glyph(Glyphs.Search, null, Modifier.size(18.dp), tint = t.sub)
            Words(tr("Weather, battery, steps…"), 14, color = t.sub, maxLines = 1)
        }
        BoxWithConstraints {
            val one = (maxWidth - 16.dp) / 3
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (id in READY_IDS) Thumb(id, one) }
        }
    }
}

@Composable
private fun AddedPicture() = Stage {
    val t = tones()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).background(t.tint, CircleShape), Alignment.Center) { Glyph(Glyphs.Plus, null, Modifier.size(26.dp), tint = t.blue) }
        Box {
            Thumb("day_arc", 128.dp)
            Box(Modifier.align(Alignment.TopEnd).offset(10.dp, (-10).dp).size(32.dp).background(t.greenBg, CircleShape), Alignment.Center) {
                Glyph(Glyphs.Check, null, Modifier.size(18.dp), tint = t.green)
            }
        }
    }
}

@Composable
private fun SwapPicture() = Stage {
    BoxWithConstraints {
        val one = (maxWidth - 32.dp) / 3
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            for ((i, id) in listOf("clock_roman", "steps", "music").withIndex())
                Box(Modifier.border(3.dp, if (i == 1) Color.White else Color.Transparent, RoundedCornerShape(thumbCorner(one) + 4.dp)).padding(4.dp)) { Thumb(id, one) }
        }
    }
}

@Composable
private fun AllowedPicture() = Stage {
    Sheet {
        val t = tones()
        for (access in listOf(Access.LOCATION, Access.STEPS)) Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(access.widget!!, 36.dp)
            Words(access.title, 14, Modifier.weight(1f).padding(horizontal = 12.dp), bold = true, maxLines = 1)
            Glyph(Glyphs.Check, null, Modifier.size(18.dp), tint = t.green)
            Spacer(Modifier.width(4.dp))
            Words(tr("Allowed"), 14, color = t.green, bold = true, maxLines = 1)
        }
    }
}
