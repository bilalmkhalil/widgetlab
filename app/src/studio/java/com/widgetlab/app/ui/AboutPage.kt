package com.widgetlab.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.scroll.couiVerticalScroll
import com.widgetlab.app.BuildConfig
import com.widgetlab.app.engine.tr

private const val AUTHOR = "Bilal Khalil Khankhail"
private const val GITHUB = "https://github.com/bilalmkhalil"
private const val SOURCE = "$GITHUB/widgetlab"

/** The app's own icon, as the launcher draws it. */
@Composable
internal fun AppIcon(size: androidx.compose.ui.unit.Dp) {
    val ctx = LocalContext.current
    val icon = remember { runCatching { ctx.packageManager.getApplicationIcon(ctx.packageName).toBitmap(216, 216).asImageBitmap() }.getOrNull() }
    if (icon != null) Image(icon, null, Modifier.size(size))
}

/**
 * WidgetLab itself: its version and whether that is the newest, who made it, whose work it stands
 * on, and what leaves the phone. Every link opens in the browser.
 */
@Composable
internal fun AboutPage(scroll: ScrollState, padding: PaddingValues, onChangelog: () -> Unit) {
    val ctx = LocalContext.current
    val open = { url: String ->
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        Unit
    }
    Column(
        Modifier.fillMaxSize().couiVerticalScroll(scroll)
            .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + BOTTOM_CLEARANCE),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppIcon(72.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PageName("WidgetLab", align = TextAlign.Center)
                Reading(tr("Version {0}", BuildConfig.VERSION_NAME))
            }
        }
        Gap(4.dp)
        Group(colors = pageColors()) {
            UpdateRow()
            Divider()
            Line(tr("Changelog"), tr("All versions, with their pictures"), onClick = onChangelog, lead = { Disc(Glyphs.Book) }, tail = { Arrow() })
        }
        Links(tr("Made by")) {
            Link(tr("Developer"), AUTHOR) { open(GITHUB) }
            Divider()
            Link(tr("Source code"), "GitHub") { open(SOURCE) }
        }
        Links(tr("With thanks to")) {
            Link(tr("Weather"), "Open-Meteo") { open("https://open-meteo.com") }
            Divider()
            Link(tr("Moon pictures"), "NASA SVS", tr("Public domain")) { open("https://svs.gsfc.nasa.gov") }
            Divider()
            Link(tr("Phone names"), "MobileModels", "CC BY-NC-SA 4.0") { open("https://github.com/KHwang9883/MobileModels") }
            Divider()
            Link(tr("Controls and icons"), "COUI-Kit", "MPL-2.0") { open("https://github.com/ItosEO/COUI-Kit") }
        }
        Words(
            tr("Widgets are drawn on your phone, from its own data.\n\n" +
                "Today, Rain and hours and the clocks that show the weather reach out. They send your approximate " +
                "location to Open-Meteo. The Weather clock with two cities sends those cities too, while it is on your Home " +
                "screen or its page is open here.\n\n" +
                "For the picture in the Phone widget, the site of OPPO, OnePlus or realme is asked for your phone's model.\n\n" +
                "WidgetLab asks GitHub every hour for a newer version, and sends nothing about you."),
            12, Modifier.padding(horizontal = 32.dp, vertical = 20.dp), tones().sub,
        )
    }
}

@Composable
private fun Links(title: String, rows: @Composable () -> Unit) {
    Over(title, Modifier.padding(start = 32.dp, top = 20.dp))
    Group(colors = pageColors()) { rows() }
}

/** A row that opens a page: what it is, and whose. */
@Composable
private fun Link(title: String, whose: String, small: String? = null, onClick: () -> Unit) = Line(title, small, onClick = onClick, tail = {
    Reading(whose, Modifier.widthIn(max = 190.dp).padding(end = 4.dp), TextAlign.End, maxLines = 1)
    Arrow()
})
