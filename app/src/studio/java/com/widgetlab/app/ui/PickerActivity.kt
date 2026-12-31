package com.widgetlab.app.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Scaffold
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.model.Presets
import com.widgetlab.app.engine.tr

/**
 * The design picker for one widget. The helper opens it when the launcher sets a widget up, and
 * takes the answer back: nothing about the widget itself is known or saved here.
 */
class PickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        enableEdgeToEdge()
        setContent {
            WidgetLabTheme {
                PickerScreen(
                    current = intent.getStringExtra(Bridge.EXTRA_DESIGN) ?: Presets.DEFAULT_ID,
                    new = intent.getBooleanExtra(Bridge.EXTRA_NEW, false),
                    onSave = {
                        setResult(Activity.RESULT_OK, Intent().putExtra(Bridge.EXTRA_DESIGN, it))
                        finish()
                    },
                    onCancel = { finish() },
                )
            }
        }
    }
}

/** Every widget by what it is about, and under it the styles of the one picked, with what is there now ringed to begin with. */
@Composable
private fun PickerScreen(current: String, new: Boolean, onSave: (String) -> Unit, onCancel: () -> Unit) {
    fun base(id: String) = Presets.stylesOf(id)?.first()?.second?.id ?: id
    var picked by rememberSaveable { mutableStateOf(current) }
    // Opens on the shelf of the widget being swapped, where what is most like it stands.
    var shelf by rememberSaveable { mutableStateOf(if (new) null else Shelf.entries.firstOrNull { base(current) in it.ids }) }
    var foot by remember { mutableIntStateOf(0) }
    val designs = Shelf.of(shelf)
    val styles = Presets.stylesOf(picked)
    val name = Presets.find(picked)?.title.orEmpty()
    Scaffold(modifier = Modifier.fillMaxSize(), containerColor = pageColors().background) { _ ->
        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize().selectableGroup(),
                overscrollEffect = rememberCouiOverscrollEffect(),
                contentPadding = PaddingValues(
                    start = EDGE_PAD - 7.dp + 4.dp, end = EDGE_PAD - 7.dp + 4.dp, top = topInset() + 8.dp, bottom = with(LocalDensity.current) { foot.toDp() },
                ),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.padding(start = 11.dp, end = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PageName(if (new) tr("Pick a widget") else tr("Swap this widget"))
                            Reading(
                                if (new) tr("It takes the size you gave it on the Home screen.")
                                else tr("It keeps its place and its size."),
                            )
                        }
                        RoundButton(Glyphs.Close, tr("Close"), onClick = onCancel)
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { ShelfChips(shelf, Modifier.bleed(13.dp).padding(vertical = 20.dp)) { shelf = it } }
                items(designs, key = { it.id }) { d ->
                    val on = base(picked) == d.id
                    // The one on the Home screen shows the style it has there.
                    val shown = if (on) picked else d.id
                    Column(
                        Modifier.padding(bottom = 12.dp).clip(RoundedCornerShape(31.dp)).choice(on) { if (!on) picked = d.id },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BoxWithConstraints {
                            val wide = maxWidth - 14.dp
                            Ringed(on, thumbCorner(wide), gap = 4.dp, width = 3.dp) { Thumb(shown, wide) }
                        }
                        Words(d.title, 14, Modifier.padding(bottom = 8.dp), if (on) tones().blue else tones().ink, bold = true, align = TextAlign.Center, maxLines = 1)
                    }
                }
            }
            FootBar(Modifier.align(Alignment.BottomCenter).onSizeChanged { foot = it.height }, gap = 12.dp) {
                // A widget that comes in styles is placed in one of them, picked right here.
                if (styles != null) Box(Modifier.bleed(EDGE_PAD)) { StyleRow(styles, picked) { picked = it } }
                MainButton(tr("Use {0}", name)) { onSave(picked) }
            }
        }
    }
}
