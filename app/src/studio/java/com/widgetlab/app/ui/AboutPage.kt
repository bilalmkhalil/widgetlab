package com.widgetlab.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.ui.viewinterop.AndroidView
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.widgetlab.app.engine.tr

/** Who made WidgetLab, and where to find them. */
private const val AUTHOR = "Bilal Khalil Khankhail"
private const val GITHUB = "https://github.com/bilalmkhalil"
private const val SOURCE = "https://github.com/bilalmkhalil/widgetlab"
/** The author's website. Null until there is one to show; its row stays hidden till then. */
private val WEBSITE: String? = null

/**
 * About WidgetLab, laid out as ColorOS 17's own about pages and the COUI-Kit demo's: a hero card
 * with the app's icon, name and version, then rows for the version, the author and their links,
 * and the credits. Each link opens in the browser.
 */
@Composable
internal fun AboutPage(
    scroll: androidx.compose.foundation.ScrollState,
    content: PaddingValues,
    inner: PaddingValues,
    colors: CouiPageColors,
    onChangelog: () -> Unit,
) {
    val ctx = LocalContext.current
    val info = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull() }
    val version = info?.versionName.orEmpty()
    val build = info?.longVersionCode ?: 0L
    val open = { url: String ->
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        Unit
    }
    Column(
        Modifier
            .fillMaxSize()
            .consumeWindowInsets(inner)
            .couiVerticalScroll(scroll)
            .padding(content),
    ) {
        AboutHero(version)

        Group(title = tr("App"), colors = colors) {
            Item(title = { TitleText(tr("Version"), colors) }, trailing = { Value("$version ($build)", colors) })
            Divider()
            UpdateRow(colors)
            Divider()
            LinkRow(tr("Changelog"), tr("All versions"), colors, onClick = onChangelog)
            Divider()
            Item(title = { TitleText(tr("Built on"), colors) }, trailing = { Value("COUI-Kit · ColorOS 17", colors) })
            Divider()
            LinkRow(tr("Source code"), "github.com/bilalmkhalil/widgetlab", colors) { open(SOURCE) }
        }

        Group(title = tr("Made by"), colors = colors) {
            Item(title = { TitleText(tr("Developer"), colors) }, trailing = { Value(AUTHOR, colors) })
            WEBSITE?.let { site ->
                Divider()
                LinkRow(tr("Website"), site.removePrefix("https://").removePrefix("http://").trimEnd('/'), colors) { open(site) }
            }
            Divider()
            LinkRow("GitHub", "github.com/bilalmkhalil", colors) { open(GITHUB) }
        }

        Group(
            title = tr("Credits"),
            footer = tr("Widgets are drawn on your phone, from its own data.\n\n" +
                "Today, Rain and hours and the clocks that show the weather reach out. They send your approximate " +
                "location to Open-Meteo. The Weather clock with two cities sends those cities too, while it is on your Home " +
                "screen or its page is open here.\n\n" +
                "For the picture in the Phone widget, the site of OPPO, OnePlus or realme is asked for your phone's model.\n\n" +
                "WidgetLab asks GitHub every hour for a newer version, and sends nothing about you."),
            colors = colors,
        ) {
            LinkRow(tr("Weather"), "Open-Meteo", colors) { open("https://open-meteo.com") }
            Divider()
            LinkRow(tr("Moon imagery"), tr("NASA SVS · public domain"), colors) { open("https://svs.gsfc.nasa.gov") }
            Divider()
            LinkRow(tr("Phone names"), "MobileModels · CC BY-NC-SA 4.0", colors) { open("https://github.com/KHwang9883/MobileModels") }
            Divider()
            LinkRow(tr("Interface"), "COUI-Kit · MPL-2.0", colors) { open("https://github.com/ItosEO/COUI-Kit") }
        }
        Spacer(Modifier.height(BOTTOM_CLEARANCE))
    }
}

/**
 * The card at the top: the app's own icon over a brand-blue sky, its name, and the version.
 * Drawn the way the COUI demo draws its hero, 328 dp is its height there; this one holds less,
 * so it is shorter, with the same smooth COUI corner.
 */
@Composable
private fun AboutHero(version: String) {
    // Two glowing spheres drift slowly across the indigo, a long slow sway, never a loop you
    // can see restart.
    val drift = rememberInfiniteTransition(label = "aboutDrift")
    val t by drift.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "t",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 12.dp, end = 16.dp)
            .height(328.dp)
            .clip(CouiShape(28.dp, 3f))
            .drawBehind { drawAuroraSpheres(t) },
    ) {
        // The ColorOS About film, where the files are present (they are kept out of the public
        // repository); without them the painted spheres behind stay.
        HeroFilm(Modifier.matchParentSize())
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 72.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CouiText(text = "WidgetLab", kind = CouiTextKind.HomeTitle, color = Color.White)
            CouiText(text = tr("Version {0}", version), kind = CouiTextKind.ItemTitle, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

/**
 * Plays the About film once, muted, then holds on its last frame; shows the first frame until
 * the video is ready so there is no black flash. Pauses with the screen and resumes after. Draws
 * nothing if the film is not bundled.
 */
@Composable
private fun HeroFilm(modifier: Modifier) {
    val ctx = LocalContext.current
    val ids = remember {
        val r = ctx.resources
        Triple(
            r.getIdentifier("about_hero", "raw", ctx.packageName),
            r.getIdentifier("about_hero_first_frame", "drawable", ctx.packageName),
            r.getIdentifier("about_hero_last_frame", "drawable", ctx.packageName),
        )
    }
    if (ids.first == 0) return
    AndroidView(
        factory = { HeroFilmView(it, ids.first, ids.second, ids.third) },
        modifier = modifier,
        onRelease = { it.release() },
    )
}

private class HeroFilmView(
    context: Context,
    private val film: Int,
    first: Int,
    private val last: Int,
) : FrameLayout(context), TextureView.SurfaceTextureListener {
    private val texture = TextureView(context)
    private val still = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        if (first != 0) setImageResource(first)
    }
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var done = false

    init {
        isForceDarkAllowed = false
        addView(texture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(still, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        texture.surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        if (done) return
        runCatching {
            val s = Surface(st).also { surface = it }
            player = MediaPlayer().apply {
                resources.openRawResourceFd(film).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setSurface(s)
                setVolume(0f, 0f)
                setOnVideoSizeChangedListener { _, w, h -> cropToFill(w, h) }
                setOnPreparedListener { it.start() }
                setOnInfoListener { _, what, _ ->
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) still.visibility = GONE
                    false
                }
                setOnCompletionListener { finish() }
                prepareAsync()
            }
        }.onFailure { finish() }
    }

    /** Centre-crops the video into the hero, the way the stills are. */
    private fun cropToFill(vw: Int, vh: Int) {
        val w = width.toFloat(); val h = height.toFloat()
        if (vw <= 0 || vh <= 0 || w <= 0f || h <= 0f) return
        val scale = maxOf(w / vw, h / vh)
        val m = Matrix()
        m.setScale(vw * scale / w, vh * scale / h, w / 2f, h / 2f)
        texture.setTransform(m)
    }

    private fun finish() {
        done = true
        if (last != 0) still.setImageResource(last)
        still.visibility = VISIBLE
        player?.release(); player = null
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        // Leaving the page or the screen going off: settle on the last frame rather than
        // restart the film on return.
        finish()
        surface?.release(); surface = null
        return true
    }

    fun release() {
        player?.release(); player = null
        surface?.release(); surface = null
    }
}

/**
 * The About picture, drawn in code: deep indigo lit lilac along a diagonal, crossed by two large
 * spheres that glow orange at their heart, pink and violet towards a glassy rim, each with a warm
 * edge of light where it meets the dark. [t] (0..1) slides them a little against each other.
 */
private fun DrawScope.drawAuroraSpheres(t: Float) {
    val w = size.width
    val h = size.height
    val ease = (1f - cos(t * PI.toFloat())) / 2f
    // The sky: indigo at the top, a lilac band, then dark again below the diagonal.
    drawRect(
        Brush.verticalGradient(
            0f to Color(0xFF1D1B4D),
            0.42f to Color(0xFF443A9E),
            0.60f to Color(0xFFC79BE3),
            0.61f to Color(0xFF231F57),
            1f to Color(0xFF3A3290),
        ),
    )
    // The light band runs on a slant rather than flat across.
    drawRect(
        Brush.linearGradient(
            0f to Color.Transparent,
            0.5f to Color(0x55D9A8F0),
            1f to Color.Transparent,
            start = Offset(0f, h * 0.30f),
            end = Offset(w, h * 0.95f),
        ),
    )
    fun sphere(center: Offset, r: Float, heart: Offset) {
        // Body: orange heart low in the sphere, through coral and pink to violet at the rim.
        drawCircle(
            Brush.radialGradient(
                0f to Color(0xFFF2541B),
                0.30f to Color(0xFFF07A5A),
                0.62f to Color(0xFFE19AC0),
                1f to Color(0xFF8E6BD6),
                center = heart,
                radius = r * 1.35f,
            ),
            r, center,
        )
        // Glass: a soft violet rim, brighter at the top.
        drawCircle(
            Brush.radialGradient(
                0.82f to Color.Transparent,
                1f to Color(0x66B79BF5),
                center = center,
                radius = r,
            ),
            r, center,
        )
        // The warm edge: a thin gold line along the lower rim.
        drawCircle(
            Brush.sweepGradient(
                0f to Color(0x00FFD23F),
                0.12f to Color(0xCCFFC23A),
                0.30f to Color(0x00FFD23F),
                1f to Color(0x00FFD23F),
                center = center,
            ),
            r - 1.5f, center,
            style = Stroke(width = 3f),
        )
    }
    val r = w * 0.46f
    val a = Offset(w * (0.74f - 0.05f * ease), h * (0.52f + 0.03f * ease))
    sphere(a, r, Offset(a.x + r * 0.25f, a.y + r * 0.40f))
    val b = Offset(w * (0.08f + 0.05f * ease), h * (1.08f - 0.03f * ease))
    sphere(b, r * 1.05f, Offset(b.x - r * 0.10f, b.y - r * 0.05f))
}

@Composable
private fun Value(text: String, colors: CouiPageColors) = Row(verticalAlignment = Alignment.CenterVertically) {
    Spacer(Modifier.width(TRAILING_GAP))
    CouiText(text = text, kind = CouiTextKind.ItemValue, color = colors.summary)
}

/** A row that opens a link: its label, where it goes, and COUI's own arrow. */
@Composable
internal fun LinkRow(
    title: String,
    value: String,
    colors: CouiPageColors,
    summary: String? = null,
    onClick: () -> Unit,
) = Item(
    onClick = onClick,
    title = { TitleText(title, colors) },
    summary = summary?.let { { SummaryText(it, colors) } },
    trailing = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(TRAILING_GAP))
            CouiText(text = value, kind = CouiTextKind.ItemValue, color = colors.summary)
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = CouiIcons.Filled.Next,
                contentDescription = null,
                tint = colors.summary,
                modifier = Modifier.size(16.dp),
            )
        }
    },
)
