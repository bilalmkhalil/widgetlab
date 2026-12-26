package com.widgetlab.app.engine

import android.content.Context
import android.content.res.Resources
import android.icu.text.PluralRules
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.util.Locale
import kotlin.reflect.KProperty

/**
 * The language of the app and of what its widgets say.
 *
 * English is written in the code itself and is what a text is looked up by. Every other language
 * is one file, `assets/languages/<code>.json`, that says each English text in that language. The
 * files are found by looking in the folder, so a new language is a new file and nothing else, and
 * a text a file does not have yet is shown in English. See docs/TRANSLATING.md.
 *
 * WidgetLab and the helper each hold the files. The choice is saved with the look of the widgets,
 * so it reaches the helper the same way.
 */
object Lang {
    /** Goes with the phone's own language where there is a file for it, and is English elsewhere. */
    const val PHONE = ""
    const val ENGLISH = "en"

    private const val FOLDER = "languages"
    private const val KEY = "language"

    /** A language as it is in use. A new one on every change, so it can be told from the last. */
    class Current internal constructor(
        val code: String,
        internal val chosen: Locale?,
        internal val texts: Map<String, String> = emptyMap(),
        internal val counted: Map<String, Map<String, String>> = emptyMap(),
        internal val rules: PluralRules? = null,
    )

    /** Compose watches it: a screen that says something is drawn again when the language changes. */
    var current by mutableStateOf(Current(ENGLISH, null))
        private set

    val code: String get() = current.code

    /** For dates and numbers. The phone's own as long as it speaks this language, for its region's habits. */
    val locale: Locale get() = current.chosen ?: Locale.getDefault()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** What was chosen: a language's code, or [PHONE]. */
    fun choice(ctx: Context): String = prefs(ctx).getString(KEY, null) ?: PHONE

    /** False until someone, or [choose] for them, has said. */
    fun chosen(ctx: Context) = prefs(ctx).contains(KEY)

    fun choose(ctx: Context, code: String) {
        prefs(ctx).edit().putString(KEY, code).apply()
        load(ctx)
    }

    /** Every language there is, English first and the rest by their own names. */
    fun all(ctx: Context): List<String> = listOf(ENGLISH) +
        ctx.assets.list(FOLDER).orEmpty().filter { it.endsWith(".json") }.map { it.removeSuffix(".json") }.sortedBy { nameOf(it) }

    /** A language's name for itself: Polski. */
    fun nameOf(code: String): String =
        Locale.forLanguageTag(code).let { l -> l.getDisplayName(l).replaceFirstChar { it.titlecase(l) } }

    /** The language [PHONE] stands for on this phone. */
    fun ofPhone(ctx: Context): String {
        val phone = Resources.getSystem().configuration.locales[0]
        val all = all(ctx)
        return all.firstOrNull { it == phone.toLanguageTag() } ?: all.firstOrNull { it == phone.language } ?: ENGLISH
    }

    /** Takes up what is saved. On every start, and whenever the choice or the phone's language may have changed. */
    fun load(ctx: Context) {
        val choice = choice(ctx)
        val code = if (choice == PHONE || choice !in all(ctx)) ofPhone(ctx) else choice
        val phones = Locale.getDefault()
        val locale = if (choice == PHONE || phones.language == Locale.forLanguageTag(code).language) null else Locale.forLanguageTag(code)
        if (code == current.code && locale == current.chosen) return
        current = if (code == ENGLISH) Current(code, locale) else runCatching { read(ctx, code, locale) }.getOrElse { Current(ENGLISH, locale) }
    }

    private fun read(ctx: Context, code: String, locale: Locale?): Current {
        val file = Json.parseToJsonElement(ctx.assets.open("$FOLDER/$code.json").bufferedReader().use { it.readText() }).jsonObject
        val texts = HashMap<String, String>()
        val counted = HashMap<String, Map<String, String>>()
        for ((english, said) in file) when (said) {
            is JsonPrimitive -> if (said.content.isNotBlank()) texts[english] = said.content
            is JsonObject -> counted[english] = said.mapNotNull { (form, v) ->
                (v as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }?.let { form to it }
            }.toMap()
            else -> Unit
        }
        return Current(code, locale, texts, counted, PluralRules.forLocale(Locale.forLanguageTag(code)))
    }

    internal fun fill(text: String, with: Array<out Any>): String =
        if (with.isEmpty()) text else SLOT.replace(text) { m -> with.getOrNull(m.groupValues[1].toInt())?.toString() ?: m.value }

    private val SLOT = Regex("\\{(\\d)\\}")
}

/** [english] in the chosen language, with {0}, {1} and so on standing for [with]. */
fun tr(english: String, vararg with: Any): String = Lang.fill(Lang.current.texts[english] ?: english, with)

/**
 * The same for an English word with more than one meaning, which other languages have different
 * words for: [about] tells them apart. In the files it is written `about|word`.
 */
fun trAbout(about: String, english: String, vararg with: Any): String {
    val texts = Lang.current.texts
    return Lang.fill(texts["$about|$english"] ?: texts[english] ?: english, with)
}

/**
 * Something counted. English has [one] and [many]; other languages have as many forms as they
 * need, each under its name in Unicode's plural rules (one, few, many, other). [many] is what it
 * is looked up by, and {0} is the number, written as [shown].
 */
fun trCount(n: Number, one: String, many: String, shown: Any = n): String {
    val now = Lang.current
    val forms = now.counted[many]
    val text = forms?.get(now.rules?.select(n.toDouble()) ?: "other") ?: forms?.get("other")
    return Lang.fill(text ?: if (n.toDouble() == 1.0) one else many, arrayOf(shown))
}

/** Marks a text that is translated later, where it is shown, so tools/languages.py finds it. */
@Suppress("NOTHING_TO_INLINE")
inline fun phrase(english: String): String = english

/** A capital first letter, for a month or a weekday that stands on its own: many languages write them small. */
fun String.capital(): String = replaceFirstChar { it.titlecase(Lang.locale) }

/** Something made of texts and kept: made again once the language is another. */
class PerLanguage<T : Any>(private val make: () -> T) {
    private var made: Pair<Lang.Current, T>? = null

    @Synchronized
    operator fun getValue(of: Any?, property: KProperty<*>): T {
        val now = Lang.current
        return made?.takeIf { it.first === now }?.second ?: make().also { made = now to it }
    }
}
