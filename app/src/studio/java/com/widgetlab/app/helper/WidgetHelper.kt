package com.widgetlab.app.helper

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import com.widgetlab.app.BuildConfig
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.data.DataRegistry
import com.widgetlab.app.engine.data.PhoneProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** WidgetLab's end of [Bridge]: everything the screens ask of the widget helper. */
object WidgetHelper {
    enum class State {
        /** Not on the phone. */
        MISSING,
        /** Older than the one packed in this app; the all-in-one WidgetLab up to 0.6.1 is one of these. */
        OUTDATED,
        /** An app by that name which is not ours. Android will not install over it. */
        FOREIGN,
        READY,
    }

    fun state(ctx: Context): State {
        val info = try {
            ctx.packageManager.getPackageInfo(Bridge.HELPER, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return State.MISSING
        }
        return when {
            !Bridge.sameKey(ctx, Bridge.HELPER) -> State.FOREIGN
            info.longVersionCode < BuildConfig.HELPER_VERSION -> State.OUTDATED
            else -> State.READY
        }
    }

    private fun own(ctx: Context) = ctx.getSharedPreferences("helper", Context.MODE_PRIVATE)
    private fun imported(ctx: Context) = own(ctx).getBoolean("imported", false)

    /**
     * Null when the helper is not there or does not answer. The client is an unstable one on
     * purpose: with a stable one Android would close WidgetLab whenever the helper is updated.
     */
    private fun call(ctx: Context, method: String, extras: Bundle? = null): Bundle? {
        if (state(ctx) != State.READY) return null
        return runCatching {
            ctx.contentResolver.acquireUnstableContentProviderClient(Bridge.AUTHORITY)?.use { it.call(method, null, extras) }
        }.onFailure { Log.w("WidgetLabHelper", "$method failed", it) }.getOrNull()
    }

    /**
     * Once, on the first run with a helper: takes over the choices saved there, which on a phone
     * coming from 0.6.1 are the ones made in the old app. From then on WidgetLab's own are the
     * ones that count, and [updateAll] hands them over. True when they came across just now.
     */
    suspend fun import(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        if (imported(ctx)) return@withContext false
        // Just installed, it may need a moment before it answers.
        for (i in 0 until 10) {
            val all = call(ctx, Bridge.EXPORT)
            if (all == null) {
                delay(300)
                continue
            }
            // The language is the one choice that may have been made here already, on the first page.
            val language = if (Lang.chosen(ctx)) Lang.choice(ctx) else null
            for (f in Bridge.CHOICES + Bridge.VIEW) all.getBundle(f)?.let { if (!it.isEmpty) Bridge.write(ctx, f, it) }
            if (language != null) Lang.choose(ctx, language) else Lang.load(ctx)
            own(ctx).edit().putBoolean("imported", true).commit()
            return@withContext true
        }
        false
    }

    fun needsImport(ctx: Context) = state(ctx) == State.READY && !imported(ctx)

    /**
     * Opens the helper for an instant, with nothing to show. ColorOS can keep one app from starting
     * another in the background, but not from opening it; once open, it answers.
     */
    fun wake(ctx: Context) {
        runCatching {
            (ctx as Activity).startActivityForResult(
                Intent().setClassName(Bridge.HELPER, Bridge.ACCESS_ACTIVITY).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION), 0,
            )
        }
    }

    /** Hands the current choices to the helper, which redraws the placed widgets by them. */
    suspend fun updateAll(ctx: Context, force: Boolean = true) {
        withContext(Dispatchers.IO) {
            // Not before the import: these would still be the defaults, and would replace yours.
            if (!imported(ctx)) return@withContext
            call(ctx, Bridge.APPLY, Bundle().apply {
                for (f in Bridge.CHOICES) putBundle(f, Bridge.read(ctx, f))
                putBoolean(Bridge.FORCE, force)
            })
        }
    }

    /**
     * The live values the previews are drawn from: the helper's, since it holds the permissions and
     * the history. Without it, what any app can read, so the catalog is not blank meanwhile.
     * [cities] only while the two-city Weather clock is on screen: it has those cities sent.
     */
    fun values(ctx: Context, cities: Boolean = false): Map<String, String> {
        val b = call(ctx, Bridge.VALUES, Bundle().apply { putBoolean(Bridge.CITIES, cities) }) ?: return DataRegistry.collect(ctx)
        // The phone's picture is a file, which each app has its own of: this names WidgetLab's.
        return HashMap<String, String>().apply {
            for (k in b.keySet()) put(k, b.getString(k).orEmpty())
            runCatching { PhoneProvider.collect(ctx.applicationContext, this) }
        }
    }

    fun holds(ctx: Context, permission: String) =
        ctx.packageManager.checkPermission(permission, Bridge.HELPER) == PackageManager.PERMISSION_GRANTED

    fun hasUsageAccess(ctx: Context) = call(ctx, Bridge.ACCESS)?.getBoolean(Bridge.USAGE) == true
    fun canSilence(ctx: Context) = call(ctx, Bridge.ACCESS)?.getBoolean(Bridge.SILENCE) == true

    /** Whether the helper may see what is playing. */
    fun hasMedia(ctx: Context) = call(ctx, Bridge.ACCESS)?.getBoolean(Bridge.MEDIA) == true

    /** A widget on the Home screen. */
    data class Placed(val id: Int, val design: String, val columns: Int)

    /** A debug build's stand-in for a Home screen, where there is none. */
    @Volatile internal var pretendPlaced: List<Placed>? = null

    /** The widgets on the Home screen, oldest first; null when the helper cannot say. */
    fun placed(ctx: Context): List<Placed>? {
        pretendPlaced?.let { return it }
        val b = call(ctx, Bridge.PLACED) ?: return null
        val ids = b.getIntArray(Bridge.IDS) ?: return null
        val designs = b.getStringArray(Bridge.DESIGNS) ?: return null
        val columns = b.getIntArray(Bridge.COLUMNS) ?: return null
        return ids.indices.map { Placed(ids[it], designs[it], columns[it]) }
    }

    /** A permission was answered with yes: have the helper read what it opens. */
    suspend fun granted(ctx: Context) = withContext(Dispatchers.IO) { call(ctx, Bridge.GRANTED) }

    /** Asks the launcher to add [design], [columns] wide; without a helper, asks for that first. */
    fun requestPin(ctx: Context, design: String, columns: Int): Boolean {
        if (state(ctx) != State.READY) {
            HelperInstaller.nudge()
            return true
        }
        // The stand-in takes every widget at once, as nobody is there to be asked.
        pretendPlaced?.let { pretendPlaced = it + Placed((it.maxOfOrNull { p -> p.id } ?: 0) + 1, design, columns); return true }
        val act = ctx as? Activity ?: return false
        // For a result, which is not used: it is what tells the helper who is asking.
        return runCatching {
            act.startActivityForResult(
                Intent().setClassName(Bridge.HELPER, Bridge.PIN_ACTIVITY).putExtra(Bridge.EXTRA_DESIGN, design)
                    .putExtra(Bridge.EXTRA_COLUMNS, columns)
                    .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION),
                0,
            )
        }.isSuccess
    }

    /** Has the helper ask Android for [permission]; without a helper, asks for that first. */
    fun ask(ctx: Context, by: ActivityResultLauncher<String>, permission: String) {
        if (state(ctx) == State.READY) by.launch(permission) else HelperInstaller.nudge()
    }

    /** Asks for a permission on the helper's behalf: Android's own question, answered yes or no. */
    class Ask : ActivityResultContract<String, Boolean>() {
        override fun createIntent(context: Context, input: String): Intent =
            Intent().setClassName(Bridge.HELPER, Bridge.ACCESS_ACTIVITY).putExtra(Bridge.EXTRA_PERMISSION, input)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)

        override fun parseResult(resultCode: Int, intent: Intent?) = resultCode == Activity.RESULT_OK
    }
}
