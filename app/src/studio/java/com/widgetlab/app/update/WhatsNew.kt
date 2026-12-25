package com.widgetlab.app.update

import android.content.Context
import com.widgetlab.app.BuildConfig
import java.io.File

/** One release out of CHANGELOG.md, which is packed into the app as an asset. */
data class ReleaseNotes(val version: String, val date: String, val changes: List<String>)

/**
 * What has changed since the version that was last opened here, to be shown once after an update.
 * On a new install there is nothing to compare with, and nothing is shown.
 *
 * The mark is a file Android leaves out of its backups: brought back with one, it would make a new
 * install look like an old one.
 */
object WhatsNew {
    private fun mark(ctx: Context) = File(ctx.noBackupFilesDir, "opened_version")

    /** Whether this copy came in as a new install rather than over an older one. */
    fun newInstall(ctx: Context): Boolean =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).let { it.firstInstallTime == it.lastUpdateTime }

    /** The releases to tell about, newest first, or none. */
    fun due(ctx: Context): List<ReleaseNotes> {
        val before = runCatching { mark(ctx).readText().trim() }.getOrNull()
        if (before == BuildConfig.VERSION_NAME || (before == null && newInstall(ctx))) return emptyList()
        val all = runCatching {
            parse(ctx.assets.open("changelog.md").bufferedReader().use { it.readText() })
        }.getOrDefault(emptyList())
        return since(all, before, BuildConfig.VERSION_NAME)
    }

    /** From here on this version counts as known. */
    fun seen(ctx: Context) {
        runCatching { mark(ctx).writeText(BuildConfig.VERSION_NAME) }
    }

    /** Someone who skipped versions gets all they skipped. Up to 0.7.4 no mark was left, so then
     *  it is this version's alone. */
    internal fun since(all: List<ReleaseNotes>, before: String?, now: String) = all.filter {
        if (before == null) it.version == now
        else ReleasePage.isNewer(it.version, before) && !ReleasePage.isNewer(it.version, now)
    }

    /** `## 0.7.5 (2026-12-25)`, then a line for each change. */
    internal fun parse(changelog: String): List<ReleaseNotes> =
        changelog.split(Regex("^## ", RegexOption.MULTILINE)).drop(1).map { part ->
            val head = part.lineSequence().first()
            ReleaseNotes(
                version = head.substringBefore(' ').trim(),
                date = head.substringAfter('(', "").substringBefore(')'),
                changes = part.lines().filter { it.startsWith("- ") }.map {
                    it.drop(2).trim().replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1").replace("**", "").replace("`", "")
                },
            )
        }.filter { it.changes.isNotEmpty() }
}
