package com.widgetlab.app.engine.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.util.Log
import com.widgetlab.app.engine.store.BoardOptions
import com.widgetlab.app.engine.trAbout
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** One colour a phone is made in: what the site calls it, empty where it does not say, and its picture. */
@Serializable
data class PhoneColour(val name: String, val url: String) {
    /** The name in the language on screen. The makers' own fancy names stay as they are. */
    val shown: String get() = when (name) {
        "Black" -> trAbout("colour", "Black")
        "White" -> trAbout("colour", "White")
        "Blue" -> trAbout("colour", "Blue")
        "Green" -> trAbout("colour", "Green")
        "Purple" -> trAbout("colour", "Purple")
        "Violet" -> trAbout("colour", "Violet")
        "Pink" -> trAbout("colour", "Pink")
        "Red" -> trAbout("colour", "Red")
        "Gold" -> trAbout("colour", "Gold")
        "Silver" -> trAbout("colour", "Silver")
        "Grey" -> trAbout("colour", "Grey")
        "Orange" -> trAbout("colour", "Orange")
        "Yellow" -> trAbout("colour", "Yellow")
        "Brown" -> trAbout("colour", "Brown")
        "Mint" -> trAbout("colour", "Mint")
        "Sand" -> trAbout("colour", "Sand")
        "Titanium" -> trAbout("colour", "Titanium")
        else -> name
    }
}

/**
 * The picture of the very phone this runs on, for the Phone widget.
 *
 * The phone finds it by itself: its model number is looked up in assets/phones.json, which says
 * what that phone is called and where it is sold. From that comes the address of its page on its
 * maker's own site, and that page names a picture for each colour the phone is made in. No phone
 * says which colour it is itself, so the first is shown until its owner picks theirs
 * ([BoardOptions.phoneColour]). A picture is trimmed to the phone, saved in the app's files and never asked
 * for again. Until there is one, and for a phone no page is found for, the widget draws a phone
 * of its own ([stamp] is empty).
 *
 * All that is sent is the request for those pages, which says which model it is; nothing else
 * about the phone or its owner.
 */
object PhonePicture {
    @Serializable
    internal data class Phone(val brand: String, val names: Map<String, String>)

    @Serializable
    internal data class Phones(val phones: Map<String, Phone> = emptyMap())

    private const val TAG = "WidgetLabPhone"
    private const val PREFS = "phone_picture"
    /** The newest list, for a phone that came out after this version of the app. */
    private const val NEWEST = "https://raw.githubusercontent.com/bilalmkhalil/widgetlab/main/app/src/main/assets/phones.json"
    /** After no network, and after every page was asked and none had it, or a picture was no use ([useless]). */
    private const val RETRY_MS = 10 * 60_000L
    private const val MISSING_MS = 24 * 3_600_000L
    private const val TALL = 640
    private const val MOST = 12 * 1024 * 1024

    private val busy = AtomicBoolean(false)
    @Volatile private var lastTry = 0L
    @Volatile private var lastFor: String? = null
    @Volatile private var held: Pair<String, Bitmap>? = null
    private val colourList = ListSerializer(PhoneColour.serializer())

    /** This phone's model number. Only a debug build ever says another, to try a phone that is not here. */
    @Volatile internal var model: String = Build.MODEL

    /** Whether somebody looks: a Phone widget is on the Home screen, or WidgetLab is open. Set by each app. */
    @Volatile var wanted: (Context) -> Boolean = { false }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(url: String) = Integer.toHexString(url.hashCode())
    private fun file(ctx: Context, key: String) = File(File(ctx.filesDir, "phone"), "$key.webp")

    /** The colours its maker's site shows this phone in, the first of them the usual one. Empty until they have been looked up. */
    fun colours(ctx: Context): List<PhoneColour> {
        val p = prefs(ctx)
        // Moved to a new phone with a backup, the old one's colours are not this one's.
        if (p.getString("model", "") != model) return emptyList()
        return p.getString("colours", null)?.let { runCatching { BoardJson.decodeFromString(colourList, it) }.getOrNull() }.orEmpty()
    }

    /** The colour that is shown: the one picked, or the usual one. */
    fun chosen(ctx: Context): String? = picked(ctx) ?: colours(ctx).firstOrNull()?.url

    /** Picked for this model, and a picture of the makers' own: the choice comes from outside. */
    private fun picked(ctx: Context) = BoardOptions.phoneColour(ctx).takeIf { it.startsWith("$model|") }?.substringAfter('|')?.takeIf(PhonePages::ours)

    /** Names the saved picture, or is empty while there is none; then it is looked for in the background. */
    fun stamp(ctx: Context): String {
        val want = chosen(ctx)
        val p = prefs(ctx)
        if (want != null && show(ctx, key(want))) {
            if (p.getString("shown", "") != "$model|${key(want)}") p.edit().putString("shown", "$model|${key(want)}").apply()
            return key(want)
        }
        look(ctx, want)
        // A colour that was only just picked is on its way; the one before it stays up until then.
        val last = p.getString("shown", "").orEmpty().takeIf { it.startsWith("$model|") }?.substringAfter('|') ?: return ""
        return if (show(ctx, last)) last else ""
    }

    private fun show(ctx: Context, key: String): Boolean {
        if (held?.first == key) return true
        held = saved(ctx, key)?.let { key to it } ?: return false
        return true
    }

    private fun saved(ctx: Context, key: String): Bitmap? =
        file(ctx, key).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.apply { setHasMipMap(true) }

    /** The picture [stamp] named, trimmed so that the phone touches all four sides. */
    fun bitmap(stamp: String): Bitmap? = held?.takeIf { stamp.isNotEmpty() && it.first == stamp }?.second

    /**
     * The phone in each of its colours, to pick from, fetching those that are not there yet; null
     * when the sites could not be reached. Takes a while: not on the main thread.
     */
    fun all(ctx: Context): List<Pair<PhoneColour, Bitmap>>? = runCatching {
        // What the widget asked for by itself may be under way.
        repeat(100) { if (busy.get()) Thread.sleep(200) }
        if (colours(ctx).isEmpty()) learn(ctx)
        var failed: Throwable? = null
        val got = colours(ctx).mapNotNull { c ->
            if (!file(ctx, key(c.url)).exists() && !useless(ctx, c.url)) runCatching { save(ctx, c.url) }.onFailure { failed = it }
            saved(ctx, key(c.url))?.let { c to it }
        }
        // None at all for want of a network is not the same as none on the site.
        if (got.isEmpty()) failed?.let { throw it }
        got
    }.onFailure { Log.w(TAG, "phone colours not fetched", it) }.getOrNull()

    private fun look(ctx: Context, url: String?) {
        val now = System.currentTimeMillis()
        // A colour that was only just picked need not wait out the last try.
        if (now - lastTry in 0 until RETRY_MS && lastFor == url) return
        val p = prefs(ctx)
        if (url == null && p.getString("missing", "") == model && now - p.getLong("asked", 0L) in 0 until MISSING_MS) return
        if (url != null && useless(ctx, url)) return
        if (!wanted(ctx) || !busy.compareAndSet(false, true)) return
        lastTry = now
        lastFor = url
        thread(name = "phone-picture", isDaemon = true) {
            try {
                val got = if (url != null) save(ctx, url) else learn(ctx) && colours(ctx).firstOrNull()?.let { !useless(ctx, it.url) && save(ctx, it.url) } == true
                if (got) DataRegistry.changed(ctx)
            } catch (t: Throwable) {
                // No network, or a site that is down: try again later.
                Log.w(TAG, "phone picture not fetched", t)
            } finally {
                busy.set(false)
            }
        }
    }

    /** Looks up the colours and keeps them. False when every page answered and none has this phone. No network throws. */
    private fun learn(ctx: Context): Boolean {
        val found = find(ctx)
        val p = prefs(ctx).edit()
        if (found == null) {
            Log.i(TAG, "no picture of $model found")
            p.putString("missing", model).putLong("asked", System.currentTimeMillis())
        } else {
            Log.i(TAG, "$model is on ${found.first}, in ${found.second.size} colours: ${found.second.joinToString { it.name }}")
            p.putString("model", model).putString("colours", BoardJson.encodeToString(colourList, found.second)).remove("missing")
        }
        p.apply()
        return found != null
    }

    /** Whether [url] was asked for less than a day ago and gave no picture of a phone. */
    private fun useless(ctx: Context, url: String) =
        System.currentTimeMillis() - prefs(ctx).getLong("useless_${key(url)}", 0L) in 0 until MISSING_MS

    /**
     * Fetches the picture and keeps it. False when the site has none there, or what came is no use;
     * asking again would only spend the owner's data on the same, so that waits a day. No network throws.
     */
    private fun save(ctx: Context, url: String): Boolean {
        val bytes = get(url)
        val kept = bytes != null && runCatching { keep(ctx, url, bytes) }.onFailure { Log.w(TAG, "phone picture not kept", it) }.getOrDefault(false)
        val mark = "useless_${key(url)}"
        if (kept) prefs(ctx).edit().remove(mark).apply()
        else {
            Log.i(TAG, "no use, not asked for again today: $url")
            prefs(ctx).edit().putLong(mark, System.currentTimeMillis()).apply()
        }
        return kept
    }

    private fun keep(ctx: Context, url: String, bytes: ByteArray): Boolean {
        val bmp = decode(bytes)?.let(::trim) ?: return false
        // Whole or not at all: a half-written picture would be kept for good.
        val to = file(ctx, key(url)).also { it.parentFile?.mkdirs() }
        val part = File(to.path + ".part")
        part.outputStream().use { bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, 92, it) }
        return part.renameTo(to)
    }

    private fun find(ctx: Context): Pair<String, List<PhoneColour>>? {
        val asked = HashSet<String>()
        fun from(list: Phones): Pair<String, List<PhoneColour>>? = search(list, model, called(), Build.BRAND) { if (asked.add(it)) get(it)?.toString(Charsets.UTF_8) else null }
        return from(packed(ctx)) ?: runCatching { get(NEWEST) }.getOrNull()
            ?.let { runCatching { read(it.toString(Charsets.UTF_8)) }.getOrNull() }?.let(::from)
    }

    /** The first page that has [model], and what it shows, reading pages by [read]. */
    internal fun search(list: Phones, model: String, called: String, brand: String, read: (String) -> String?): Pair<String, List<PhoneColour>>? {
        var failed: Throwable? = null
        for (page in PhonePages.of(list.phones, model, called, brand)) {
            // One site that is down does not keep the others from being asked.
            val text = runCatching { read(page.url) }.onFailure { failed = it }.getOrNull() ?: continue
            val colours = PhonePages.colours(page, text)
            if (colours.isNotEmpty()) return page.url to colours
        }
        // Not found is only certain when every page answered.
        failed?.let { throw it }
        return null
    }

    internal fun packed(ctx: Context): Phones = ctx.assets.open("phones.json").bufferedReader().use { read(it.readText()) }

    private fun read(text: String): Phones = BoardJson.decodeFromString(Phones.serializer(), text)

    /** What ColorOS calls this phone for sale ("OPPO Reno15 5G"), or empty. */
    private fun called(): String =
        listOf("ro.vendor.oplus.market.enname", "ro.vendor.oplus.market.name").firstNotNullOfOrNull { systemProperty(it) }.orEmpty()

    /** What [url] holds, or null when there is no such page. */
    internal fun get(url: String): ByteArray? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("User-Agent", "WidgetLab")
            val code = conn.responseCode
            // Not there: OPPO's site says 400 for that. "Too slow" and "too many" are worth another try.
            if (code in 400..499 && code != 408 && code != 429) return null
            check(code == 200) { "HTTP $code" }
            // Sent on to another page, it is not this phone's.
            if (url.endsWith("/") && !conn.url.path.trimEnd('/').endsWith(url.trimEnd('/').substringAfterLast('/'))) return null
            return conn.inputStream.use { from ->
                val out = ByteArrayOutputStream()
                val part = ByteArray(32 * 1024)
                while (true) {
                    val n = from.read(part)
                    if (n < 0) break
                    out.write(part, 0, n)
                    if (out.size() > MOST) return null
                }
                out.toByteArray()
            }
        } catch (e: FileNotFoundException) {
            return null
        } finally {
            conn.disconnect()
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth < 100 || size.outHeight < 100) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = 1
            inPreferredConfig = Bitmap.Config.ARGB_8888
            while (max(size.outWidth, size.outHeight) / (inSampleSize * 2) >= 1300) inSampleSize *= 2
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    /**
     * The phone alone, touching all four sides. The makers show it clear or on a plain ground, some
     * with a lot of it around; that ground is what the picture's own corner is.
     */
    internal fun trim(src: Bitmap): Bitmap? {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        val ground = px[0]
        val clear = Color.alpha(ground) < 40
        fun bare(c: Int) = if (clear) Color.alpha(c) < 40 else
            abs(Color.red(c) - Color.red(ground)) + abs(Color.green(c) - Color.green(ground)) + abs(Color.blue(c) - Color.blue(ground)) < 14
        // A line of it counts once a run of pixels stands out, not at a stray speck.
        val least = max(3, w / 100)
        val rows = (0 until h).filter { y -> (0 until w).count { !bare(px[y * w + it]) } >= least }
        if (rows.isEmpty()) return null
        val top = rows.first()
        // Down to the first wide gap: below the phone some pictures have more.
        var bottom = top
        for (y in rows) if (y - bottom <= h / 40) bottom = y else break
        val cols = (0 until w).filter { x -> (top..bottom).count { !bare(px[it * w + x]) } >= least }
        if (cols.isEmpty()) return null
        val left = cols.first()
        val right = cols.last()
        val bw = right - left + 1
        val bh = bottom - top + 1
        // Two sides of a phone together, or one alone: anything else is not a phone.
        if (bh < 200 || bw.toFloat() / bh !in 0.4f..1.15f) return null
        val k = minOf(1f, TALL.toFloat() / bh)
        val ow = (bw * k).roundToInt()
        val oh = (bh * k).roundToInt()
        val cut = if (clear) src else lift(src, px, ::bare, left, top, right, bottom)
        val out = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        cut.setHasMipMap(true)
        val c = Canvas(out)
        val all = RectF(0f, 0f, ow.toFloat(), oh.toFloat())
        // On a ground, the corner's own curve is cut as well, for what the ground left on its edge.
        if (!clear) c.clipPath(Path().apply { (ow * 0.075f).let { addRoundRect(all, it, it, Path.Direction.CW) } })
        c.drawBitmap(cut, android.graphics.Rect(left, top, right + 1, bottom + 1), all, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** Clears the ground that touches the box's edge, though never deeper than its corners: a white phone on white would go with it. */
    private fun lift(src: Bitmap, px: IntArray, bare: (Int) -> Boolean, l: Int, t: Int, r: Int, b: Int): Bitmap {
        val w = src.width
        val deep = (r - l) / 12
        val seen = BooleanArray(px.size)
        val next = ArrayDeque<Int>()
        fun visit(x: Int, y: Int) {
            if (x < l || x > r || y < t || y > b) return
            if (minOf(x - l, r - x) > deep && minOf(y - t, b - y) > deep) return
            val i = y * w + x
            if (!seen[i] && bare(px[i])) { seen[i] = true; next.addLast(i) }
        }
        for (x in l..r) { visit(x, t); visit(x, b) }
        for (y in t..b) { visit(l, y); visit(r, y) }
        while (next.isNotEmpty()) {
            val i = next.removeFirst()
            val x = i % w
            val y = i / w
            visit(x + 1, y); visit(x - 1, y); visit(x, y + 1); visit(x, y - 1)
        }
        for (i in px.indices) if (seen[i]) px[i] = 0
        return Bitmap.createBitmap(px, src.width, src.height, Bitmap.Config.ARGB_8888)
    }
}

/** Where on its maker's site a phone's page is, and where on that page its colours. */
internal object PhonePages {
    private const val CHINA = "China"

    /** A page that may show the phone, and under which names in addresses to look for it on a page that shows many. */
    class Page(val url: String, val slugs: List<String>)

    /** Whether [url] is a picture on the makers' own servers. */
    fun ours(url: String) = runCatching { URL(url) }.getOrNull()?.let { u ->
        u.protocol == "https" && listOf("oppo.com", "oneplus.com", "oneplus.cn", "opstatics.com", "oneplus.net", "realme.com", "realme.net").any { u.host == it || u.host.endsWith(".$it") }
    } == true

    /**
     * The pages to try for the phone numbered [model], the likeliest first. It is one phone under all
     * its names, so any of them will do; [called], what it says it is itself, goes first, and is all
     * there is for a number that is not in the list.
     */
    fun of(phones: Map<String, PhonePicture.Phone>, model: String, called: String, brand: String): List<Page> {
        val maker = listOf("OPPO", "OnePlus", "realme").firstOrNull { it.equals(brand, true) }
        val own = called.replace(Regex("^(oppo|oneplus|realme)\\s+", RegexOption.IGNORE_CASE), "").trim()
        val known = phones[model] ?: PhonePicture.Phone(
            maker ?: return emptyList(),
            mapOf((own.takeIf { it.any(Char::isDigit) } ?: return emptyList()) to if (Regex("P[A-Z]{2}\\d{3}").matches(model)) CHINA else "Global"),
        )
        // "9" and "9 5G" are two phones where both are sold, and one under a longer name where only one is.
        fun other(name: String, china: Boolean) = phones.any { (m, p) ->
            m != model && p.brand == known.brand && name !in known.names &&
                p.names.any { it.key.equals(name, true) && it.value.startsWith(CHINA) == china }
        }
        return known.names.entries.sortedByDescending { it.key.equals(own, true) }.flatMap { (name, sold) ->
            val china = sold.startsWith(CHINA)
            val twin = if (name.endsWith(" 5G")) name.removeSuffix(" 5G") else "$name 5G"
            val slugs = (listOf(name) + if (other(twin, china)) emptyList() else listOf(twin)).map(::slug) +
                // OPPO writes out the 4G that its names leave out.
                if (known.brand == "OPPO" && !name.endsWith(" 5G")) listOf(slug("$name 4G")) else emptyList()
            when (known.brand) {
                // OPPO's list of all its phones has every colour, a phone's own page only one.
                "OPPO" -> oppoSites(name, sold).let { sites ->
                    sites.map { Page("https://www.oppo.com/$it/smartphones/", slugs) } +
                        sites.flatMap { r -> slugs.map { Page("https://www.oppo.com/$r/smartphones/${series(name)}/$it/", slugs) } }
                }
                "OnePlus" -> (if (china) listOf("cn") else if (sold == "India") listOf("in", "global") else listOf("global", "uk", "in"))
                    .flatMap { r -> slugs.map { Page("https://www.oneplus.com/$r/$it/specs", slugs) } }
                "realme" -> (if (china) listOf("cn") else if (sold == "India") listOf("in", "global") else listOf("global", "in"))
                    .flatMap { r -> slugs.flatMap(::spelt).distinct().map { Page("https://www.realme.com/$r/realme-$it/specs", slugs) } }
                else -> emptyList()
            }
        }.distinctBy { it.url to it.slugs }
    }

    /** China's A5 Pro is not the A5 Pro of everywhere else, but a Find is the same phone all over. */
    private fun oppoSites(name: String, sold: String) = when {
        sold.startsWith(CHINA) -> listOf("cn")
        sold == "Japan" -> listOf("jp", "en")
        sold == "India" -> listOf("in", "en")
        else -> listOf("en", "in", "it", "my", "vn", "id", "es")
    } + if (name.startsWith("Find") && !sold.startsWith(CHINA)) listOf("cn") else emptyList()

    private fun series(name: String) = when {
        name.startsWith("Find X") -> "series-find-x"
        name.startsWith("Find N") -> "series-find-n"
        name.startsWith("Reno") -> "series-reno"
        else -> "series-" + name.take(1).lowercase(Locale.ROOT)
    }

    /** Reno10 Pro+ 5G is reno10-pro-plus-5g in an address. */
    fun slug(name: String) = name.lowercase(Locale.ROOT).replace("+", " plus").replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /** realme is of two minds: gt-neo-5 or gt-neo5, 12-pro or 12pro. */
    private fun spelt(slug: String) = listOf(
        slug,
        slug.replace(Regex("^(gt-neo|gt|note)-(\\d)"), "$1$2"),
        slug.replace(Regex("^(\\d+)-pro"), "$1pro"),
        slug.replace(Regex("-(150w|240w|128gb)$"), ""),
    )

    /** The colours [page] shows the phone in, the usual one first; empty if it does not have it. */
    fun colours(page: Page, text: String): List<PhoneColour> {
        val html = text.replace("\\/", "/")
        val found: List<Pair<String?, String>> = when {
            page.url.endsWith("/smartphones/") -> listed(html, page.slugs)
            "oppo.com" in page.url -> OG.firstNotNullOfOrNull { it.find(html) }?.let { listOf(null to it.groupValues[1]) }
            "oneplus.com" in page.url -> onePlus(html)
            else -> realme(html)
        }.orEmpty()
        val host = "https://" + URL(page.url).host
        return found.mapNotNull { (said, at) ->
            val url = at.replace("&amp;", "&").let {
                when {
                    it.startsWith("//") -> "https:$it"
                    it.startsWith("/") -> host + it
                    it.startsWith("http://") -> "https://" + it.removePrefix("http://")
                    else -> it
                }
            }
            if (!ours(url)) return@mapNotNull null
            PhoneColour(said?.replace("&amp;", "&")?.replace("&#39;", "'")?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.length in 2..28 } ?: plain(url), url)
        }.distinctBy { it.url }
    }

    /** OPPO's list of phones: each with a picture in every colour, and then the address of its page. */
    private fun listed(html: String, slugs: List<String>): List<Pair<String?, String>>? {
        val phones = TYPES.findAll(html).mapNotNull { m ->
            val to = LINK.find(html.substring(m.range.last, minOf(html.length, m.range.last + 900))) ?: return@mapNotNull null
            to.groupValues[1].trimEnd('/').substringAfterLast('/') to IMAGE_URL.findAll(m.groupValues[1]).map { null to it.groupValues[1] }.toList()
        }.toList()
        return slugs.firstNotNullOfOrNull { s -> phones.firstOrNull { it.first == s && it.second.isNotEmpty() }?.second }
    }

    private fun onePlus(html: String): List<Pair<String?, String>> {
        val new = html.indexOf("PRODUCT_IMAGE")
        if (new >= 0) {
            val content = PROPERTY.find(html.substring(new, minOf(html.length, new + 4000)))?.groupValues?.get(1).orEmpty()
            // The line breaks between them are still written out as \r\n.
            val all = CONTENT.findAll(content.replace("\\r", " ").replace("\\n", " ")).map { null to it.groupValues[1] }.toList()
            if (all.isNotEmpty()) return all
        }
        for (mark in listOf("product-specs-color", "swiper-container picture")) {
            var i = html.indexOf(mark)
            while (i >= 0) {
                val part = html.substring(i, minOf(html.length, i + 14_000)).let { it.substringBefore("price-container").substringBefore("specs-bottom") }
                val all = NAMED.findAll(part).map { it.groupValues[2].takeIf(String::isNotBlank) to it.groupValues[1] }.toList()
                if (all.isNotEmpty()) return all
                i = html.indexOf(mark, i + mark.length)
            }
        }
        return emptyList()
    }

    private fun realme(html: String): List<Pair<String?, String>> {
        val from = html.indexOf("<section class=\"sec sec-specs-banner")
        if (from < 0) return emptyList()
        val part = html.substring(from).substringBefore("sec-specs-params")
        val pictures = part.split("swiper-slide\"").drop(1).mapNotNull { ANY.find(it.take(2500))?.groupValues?.get(1) }
        val names = (NEW_NAME.findAll(part).toList().ifEmpty { OLD_NAME.findAll(part).toList() }).map { it.groupValues[1] }
        // Only where there is one to each: a name on the wrong picture is worse than none.
        return pictures.mapIndexed { i, p -> names.takeIf { it.size == pictures.size }?.get(i) to p }
    }

    /** The plain colour a picture's file is named after (480-600-darkblue.png), or nothing. */
    private fun plain(url: String): String {
        val words = url.substringAfterLast('/').substringBeforeLast('.').replace(Regex("([a-z])([A-Z])"), "$1 $2").lowercase(Locale.ROOT).split(Regex("[^a-z]+"))
        return PLAIN.firstOrNull { (w, _) -> words.any { it.endsWith(w) } }?.second.orEmpty()
    }

    private val PLAIN = listOf(
        "black" to "Black", "white" to "White", "blue" to "Blue", "green" to "Green", "purple" to "Purple", "violet" to "Violet", "pink" to "Pink",
        "gold" to "Gold", "silver" to "Silver", "sliver" to "Silver", "grey" to "Grey", "gray" to "Grey", "orange" to "Orange", "yellow" to "Yellow",
        "brown" to "Brown", "mint" to "Mint", "sand" to "Sand", "titanium" to "Titanium", "red" to "Red",
    )
    private val OG = listOf(Regex("<meta[^>]*og:image\"[^>]*content=\"([^\"]+)\""), Regex("<meta[^>]*content=\"([^\"]+)\"[^>]*og:image\""))
    private val TYPES = Regex("\"typeList\":\\[(.*?)\\]")
    private val LINK = Regex("\"learnMoreButtonLink\":\"([^\"]+)\"")
    private val IMAGE_URL = Regex("\"imageUrl\":\"([^\"]+)\"")
    private val CONTENT = Regex("(/content/[^\"\\\\\\s,]+?\\.(?:png|webp|jpg))")
    /** The global site calls it content, the Chinese one propertyvalue. */
    private val PROPERTY = Regex("\"(?:content|propertyvalue)\":\"([^\"]+)\"")
    private val NAMED = Regex("<img[^>]*?src=\"([^\"]+\\.(?:png|webp|jpg))\"[^>]*>(?:\\s*<p[^>]*colorText[^>]*>\\s*([^<]*?)\\s*</p>)?")
    private val ANY = Regex("(https?://[^\"\\s,]+?\\.(?:png|webp|jpg))")
    private val NEW_NAME = Regex("<div class=\"sec-specs-color-title[^>]*>([^<]+)</div>")
    private val OLD_NAME = Regex("data-index=\"\\d+\"[^>]*>\\s*<span>\\s*</span>\\s*<p>([^<]*)</p>")
}
