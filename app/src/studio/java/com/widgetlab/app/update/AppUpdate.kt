package com.widgetlab.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.widgetlab.app.BuildConfig
import com.widgetlab.app.engine.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A release on GitHub, as much of it as an update needs. */
data class Release(val version: String, val notes: String, val url: String, val size: Long, val sha256: String?)

/**
 * Keeps WidgetLab current from its GitHub releases: asks which one is the latest, downloads its
 * APK, checks it, and hands it to Android's installer, which asks before replacing the app.
 *
 * What counts is the latest release that is neither a draft nor a pre-release, its tag (`v0.7.5`)
 * and the first `.apk` attached to it. Nothing about the phone is sent.
 */
object AppUpdate {
    enum class Stage { IDLE, DOWNLOADING, INSTALLING }

    /** The release that is newer than this app, if the last check found one. */
    var release by mutableStateOf<Release?>(null)
        private set
    /** A newer release that is out without its APK, so there is nothing to install yet. */
    var pending by mutableStateOf<String?>(null)
        private set
    /** Whether the pop-up should be up. */
    var showing by mutableStateOf(false)
        private set
    var checking by mutableStateOf(false)
        private set
    var checkFailed by mutableStateOf(false)
        private set
    /** When GitHub last answered, in wall time; 0 when it never has. */
    var checkedAt by mutableStateOf(0L)
        private set
    var stage by mutableStateOf(Stage.IDLE)
        private set
    var progress by mutableStateOf(0f)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    /** The problem is with the release itself, so trying again would not help. */
    var unusable by mutableStateOf(false)
        private set
    /** Android's question, for the screen in front to open. */
    var question by mutableStateOf<Intent?>(null)
        private set
    /** The notification was tapped and the release is still being read. */
    var looking by mutableStateOf(false)
        private set
    /** What to say after a tap on the notification when there is no update to show. */
    var notice by mutableStateOf<String?>(null)
        private set
    /** Counts up when the person asked for the pop-up, as opposed to it coming up by itself. */
    var requests by mutableIntStateOf(0)
        private set

    // The download outlives the pop-up and the screen it was started from.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val json = Json { ignoreUnknownKeys = true }

    /** Reads what the last check left behind. */
    fun load(ctx: Context) {
        val p = prefs(ctx)
        checkedAt = p.getLong(CHECKED, 0L)
        release = p.getString(RELEASE, null)?.let { runCatching { parse(it) }.getOrNull() }?.takeIf { isNewer(it.version) }
        // Updated since: the file it was installed from is only taking up space.
        if (release == null) scope.launch(Dispatchers.IO) { dir(ctx).deleteRecursively() }
    }

    /** The check made when the app comes to the front; brings the pop-up up if it finds something. */
    fun checkOnOpen(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch {
            if (System.currentTimeMillis() - checkedAt !in 0..OPEN_EVERY) check(app)
            val r = release ?: return@launch
            val p = prefs(app)
            val put = p.getString(PUT_OFF, null) == r.version && System.currentTimeMillis() - p.getLong(PUT_OFF_AT, 0L) in 0..PUT_OFF_FOR
            if (!put && stage == Stage.IDLE) showing = true
        }
    }

    /** Someone tapped "Check for updates". */
    fun checkNow(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch {
            // Opening the app may have started one of its own.
            while (checking) delay(50)
            check(app, fresh = true)
            if (!checkFailed && release != null) show()
        }
    }

    /** The notification was tapped: the pop-up comes up at once, whatever GitHub says. */
    fun openFromNotification(ctx: Context) {
        notice = null
        if (release != null) return show()
        val app = ctx.applicationContext
        requests++
        looking = true
        scope.launch {
            while (checking) delay(50)
            if (release == null) check(app, fresh = true)
            // Put away in the meantime.
            if (!looking) return@launch
            looking = false
            when {
                release != null -> show()
                checkFailed -> notice = tr("GitHub can't be reached right now. Check your connection and try again.")
                pending != null -> notice = tr("WidgetLab {0} is out, but its file isn't on GitHub yet. Try again in a few minutes.", pending!!)
                else -> notice = tr("You already have the newest version, {0}.", BuildConfig.VERSION_NAME)
            }
        }
    }

    fun dismissNotice() {
        looking = false
        notice = null
    }

    /** Reads a release just heard of, so that its pop-up has everything when it is opened. */
    internal fun prepare(ctx: Context) {
        scope.launch { check(ctx.applicationContext, fresh = true) }
    }

    fun show() {
        requests++
        showing = true
    }

    /** The download itself broke off, rather than what came after it. */
    var offline by mutableStateOf(false)
        private set

    /** There is a release the last check did not know of, so the next opening looks for itself. */
    internal fun heard() { checkedAt = 0L }

    /** "Not now": the pop-up stays away for a day, the row in About keeps saying there is one. */
    fun putOff(ctx: Context) {
        showing = false
        problem = null
        unusable = false
        val r = release ?: return
        prefs(ctx).edit().putString(PUT_OFF, r.version).putLong(PUT_OFF_AT, System.currentTimeMillis()).apply()
    }

    /** The pop-up goes, the download carries on. */
    fun hide() { showing = false }

    /** Asks GitHub; [fresh] reads the release again even when it is one already known. False when
     *  GitHub could not be reached. */
    suspend fun check(ctx: Context, fresh: Boolean = false): Boolean {
        if (checking) return false
        checking = true
        checkFailed = false
        try {
            val body = withContext(Dispatchers.IO) {
                val tag = ReleasePage.newest()
                val known = prefs(ctx).getString(RELEASE, null)
                when {
                    // Said by the page: nothing out yet, or nothing newer than this.
                    tag != null && !isNewer(tag) -> null
                    tag != null && !fresh && known != null && runCatching { parse(known) }.getOrNull()?.version == tag -> known
                    else -> latest()
                }
            }
            val found = body?.let { parse(it) }?.takeIf { isNewer(it.version) }
            pending = if (found != null || body == null) null else tag(body).takeIf(::isNewer)
            // A download under way belongs to the release it was started for.
            if (stage == Stage.IDLE) {
                if (found != release) { problem = null; unusable = false }
                release = found
                if (found == null) showing = false
            }
            checkedAt = System.currentTimeMillis()
            prefs(ctx).edit().putLong(CHECKED, checkedAt).putString(RELEASE, body.takeIf { found != null }).apply()
            Log.i(TAG, "checked: ${found?.version ?: pending?.let { "$it, no file yet" } ?: "nothing newer"}")
            return true
        } catch (e: Exception) {
            Log.w(TAG, "check failed: $e", e)
            checkFailed = true
            return false
        } finally {
            checking = false
        }
    }

    /** GitHub's description of the latest release; null when there is none yet. */
    private fun latest(): String? = open(BuildConfig.RELEASE_FEED) { conn ->
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        if (conn.responseCode == 404) return@open null
        if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
        conn.inputStream.bufferedReader().use { it.readText() }
    }

    private fun <T> open(url: String, use: (HttpURLConnection) -> T): T {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "WidgetLab")
            return use(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun tag(body: String) = json.parseToJsonElement(body).jsonObject.text("tag_name").orEmpty().removePrefix("v")

    /** Null when the release has no APK attached, so an unfinished one is not offered. */
    internal fun parse(body: String): Release? {
        val o = json.parseToJsonElement(body).jsonObject
        val apk = o["assets"]?.jsonArray?.map { it.jsonObject }
            ?.firstOrNull { it.text("name").orEmpty().endsWith(".apk", ignoreCase = true) } ?: return null
        return Release(
            version = tag(body),
            notes = plain(o.text("body").orEmpty()),
            url = apk.text("browser_download_url") ?: return null,
            size = apk["size"]?.jsonPrimitive?.longOrNull ?: 0L,
            sha256 = apk.text("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
        )
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun isNewer(version: String) = ReleasePage.isNewer(version, BuildConfig.VERSION_NAME)

    /** Release notes without their markdown: one line a paragraph or a point, and not endless. */
    internal fun plain(markdown: String): String {
        val lines = mutableListOf<String>()
        var joins = false
        for (raw in markdown.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) { joins = false; continue }
            val point = line.startsWith("- ") || line.startsWith("* ")
            val heading = line.startsWith("#")
            val text = line.trimStart('#').let { if (point) "• " + it.drop(2).trim() else it.trim() }
                .replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1").replace("**", "").replace("`", "")
            if (joins && !point && !heading) lines[lines.lastIndex] += " $text" else lines += text
            joins = !heading
        }
        val all = lines.take(NOTE_LINES).joinToString("\n")
        return if (all.length > NOTE_CHARS) all.take(NOTE_CHARS).substringBeforeLast(' ') + "…"
        else if (lines.size > NOTE_LINES) "$all\n…" else all
    }

    /** Downloads the release, unless that is already done, and hands it to Android. */
    fun install(ctx: Context) {
        val r = release ?: return
        if (stage != Stage.IDLE) return
        val app = ctx.applicationContext
        problem = null
        unusable = false
        progress = 0f
        stage = Stage.DOWNLOADING
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val apk = download(app, r)
                    verify(app, apk)
                    stage = Stage.INSTALLING
                    hand(app, apk)
                }
            } catch (e: Unusable) {
                Log.w(TAG, "release refused: ${e.message}")
                unusable = true
                fail(e.message)
            } catch (e: Exception) {
                Log.w(TAG, "update failed", e)
                offline = stage == Stage.DOWNLOADING && app.cacheDir.usableSpace >= r.size
                fail(
                    when {
                        app.cacheDir.usableSpace < r.size -> tr("There is not enough free space for the update.")
                        stage == Stage.INSTALLING -> tr("The update could not be handed to Android's installer. Try again.")
                        else -> tr("The update could not be downloaded. Check your connection and try again.")
                    },
                )
            }
        }
    }

    private fun fail(message: String?) {
        stage = Stage.IDLE
        problem = message
        showing = true
    }

    private class Unusable(message: String) : Exception(message)

    private fun download(ctx: Context, r: Release): File {
        val dir = dir(ctx).apply { mkdirs() }
        val done = File(dir, "widgetlab-${r.version.filter { it.isDigit() || it == '.' }}.apk")
        if (done.exists() && whole(done, r)) return done
        dir.listFiles().orEmpty().forEach { it.delete() }
        val part = File(dir, "part")
        open(r.url) { conn ->
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.size
            conn.inputStream.use { from ->
                part.outputStream().use { to ->
                    val buffer = ByteArray(64 * 1024)
                    var got = 0L
                    while (true) {
                        val n = from.read(buffer)
                        if (n < 0) break
                        to.write(buffer, 0, n)
                        got += n
                        // A step a percent: every one of them redraws the bar.
                        val now = if (total > 0) (got * 100 / total) / 100f else 0f
                        if (now != progress) progress = now.coerceIn(0f, 1f)
                    }
                }
            }
        }
        if (!whole(part, r)) throw IOException("incomplete download")
        if (!part.renameTo(done)) throw IOException("could not keep the download")
        return done
    }

    private fun whole(file: File, r: Release): Boolean {
        if (r.size > 0 && file.length() != r.size) return false
        val want = r.sha256 ?: return true
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { s ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(buffer)
                if (n < 0) break
                sha.update(buffer, 0, n)
            }
        }
        return sha.digest().joinToString("") { "%02x".format(it) }.equals(want, ignoreCase = true)
    }

    /**
     * Android would refuse these too, but with a message that says nothing. The signature is what
     * makes this safe: only an APK signed with the key this app was signed with gets through.
     */
    private fun verify(ctx: Context, apk: File) {
        val pm = ctx.packageManager
        val new = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: throw Unusable(tr("The file in this release can't be read as an app."))
        if (new.packageName != ctx.packageName) throw Unusable(tr("The file in this release isn't this app."))
        val old = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        if (new.longVersionCode <= old.longVersionCode) throw Unusable(tr("The file in this release isn't newer than the app you have."))
        val mine = old.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        // The history covers a release that moved to a new key and says so.
        val theirs = new.signingInfo?.let {
            it.apkContentsSigners?.toSet().orEmpty() + it.signingCertificateHistory?.toSet().orEmpty()
        }.orEmpty()
        if (mine.isEmpty() || !theirs.containsAll(mine)) {
            throw Unusable(tr("This release is signed with a different key than the WidgetLab you have, so Android can't install it over it."))
        }
    }

    private fun hand(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        // One left over from a question that was never answered would only pile up.
        installer.mySessions.filter { it.appPackageName == ctx.packageName }
            .forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        params.setSize(apk.length())
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("widgetlab.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                s.fsync(out)
            }
            val report = PendingIntent.getBroadcast(
                ctx, id, Intent(ctx, UpdateReceiver::class.java),
                // Mutable: Android writes the outcome into it. Explicit, so nothing else gets it.
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            s.commit(report.intentSender)
        }
    }

    internal fun report(status: Int, ask: Intent?, message: String?) {
        Log.i(TAG, "update status $status $message")
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            question = ask
            return
        }
        stage = Stage.IDLE
        problem = when (status) {
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> null
            PackageInstaller.STATUS_FAILURE_STORAGE -> tr("There is not enough free space for the update.")
            PackageInstaller.STATUS_FAILURE_BLOCKED -> tr("The phone blocked the update.")
            else -> tr("The update was not installed. Try again.")
        }
    }

    fun asked() { question = null }

    /** Back in front with no answer: Android's question was left rather than answered. */
    fun returned() { if (stage == Stage.INSTALLING && question == null) stage = Stage.IDLE }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "update")
    internal fun prefs(ctx: Context) = ctx.getSharedPreferences("app_update", Context.MODE_PRIVATE)

    private const val TAG = "WidgetLabUpdate"
    private const val CHECKED = "checked_at"
    private const val RELEASE = "release"
    private const val PUT_OFF = "put_off"
    private const val PUT_OFF_AT = "put_off_at"
    /** Every opening looks, but coming back from a dialog a moment later is not another one. */
    private const val OPEN_EVERY = 60_000L
    private const val PUT_OFF_FOR = 24 * 60 * 60_000L
    private const val NOTE_LINES = 12
    private const val NOTE_CHARS = 700
}

/** Where Android reports how the update is going. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        @Suppress("DEPRECATION")
        AppUpdate.report(
            intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
            intent.getParcelableExtra(Intent.EXTRA_INTENT),
            intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
        )
    }
}
