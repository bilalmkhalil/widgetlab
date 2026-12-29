package com.widgetlab.app.helper

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Installs the helper packed in this app's assets. Android always asks before one app installs
 * another, so this can only get as far as its question: first, once, whether WidgetLab may
 * install apps at all, then whether to install (or update) this one.
 */
object HelperInstaller {
    /** Counts up each time something needed the helper, to bring the dialog back. */
    var nudges by mutableIntStateOf(0)
        private set
    /** Counts up each time Android reports an install, done or not, to look again. */
    var reports by mutableIntStateOf(0)
        private set
    var working by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    /** Android's question, for the screen in front to open. */
    var question by mutableStateOf<Intent?>(null)
        private set

    fun nudge() {
        problem = null
        nudges++
    }
    fun asked() { question = null }

    fun allowed(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /** Android's page for letting WidgetLab install apps. */
    fun allowIntent() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${Bridge.APP}"))

    suspend fun install(ctx: Context) {
        if (working) return
        working = true
        problem = null
        try {
            withContext(Dispatchers.IO) { hand(ctx.applicationContext) }
        } catch (e: Exception) {
            Log.w(TAG, "could not hand the helper over", e)
            working = false
            problem = tr("The helper could not be handed to Android's installer. Try again.")
        }
    }

    private fun hand(ctx: Context) {
        val installer = ctx.packageManager.packageInstaller
        // One left over from a question that was never answered would only pile up.
        installer.mySessions.filter { it.appPackageName == Bridge.HELPER }
            .forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(Bridge.HELPER)
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("helper.apk", 0, -1).use { out ->
                ctx.assets.open("helper.apk").use { it.copyTo(out) }
                s.fsync(out)
            }
            val report = PendingIntent.getBroadcast(
                ctx, id, Intent(ctx, InstallReceiver::class.java),
                // Mutable: Android writes the outcome into it. Explicit, so nothing else gets it.
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            s.commit(report.intentSender)
        }
    }

    internal fun report(status: Int, ask: Intent?, message: String?) {
        Log.i(TAG, "install status $status $message")
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            question = ask
            return
        }
        working = false
        problem = when (status) {
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> null
            PackageInstaller.STATUS_FAILURE_STORAGE -> tr("There is not enough free space for the helper.")
            PackageInstaller.STATUS_FAILURE_BLOCKED -> tr("The phone blocked the install.")
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                tr("Another app on this phone is in the helper's way.")
            else -> tr("The helper was not installed. Try again.")
        }
        reports++
    }

    /** Back in front with no answer: Android's question was left rather than answered. */
    fun returned() { working = false }

    private const val TAG = "WidgetLabHelper"
}

/** Where Android reports how the install is going. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        @Suppress("DEPRECATION")
        HelperInstaller.report(
            intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
            intent.getParcelableExtra(Intent.EXTRA_INTENT),
            intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
        )
    }
}
