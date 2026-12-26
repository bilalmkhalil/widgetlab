package com.widgetlab.app.update

import android.content.Context
import com.widgetlab.app.BuildConfig
import java.io.File

/** One release out of CHANGELOG.md, which is packed into the app as an asset. */
data class ReleaseNotes(val version: String, val date: String, val changes: List<Change>)

/** One line of a release: the bold words it begins with, if any, and the rest. */
data class Change(val title: String?, val text: String)

/**
 * What this version changed, to be shown once after an update. The versions before it, those that were
 * skipped too, are on the Changelog page in About.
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

    /** This version's changes the first time it opens, and null after that. */
    fun due(ctx: Context): ReleaseNotes? {
        val before = runCatching { mark(ctx).readText().trim() }.getOrNull()
        if (before == BuildConfig.VERSION_NAME || (before == null && newInstall(ctx))) return null
        return current(ctx)
    }

    /** This version's changes, however often they have been seen. */
    fun current(ctx: Context): ReleaseNotes? = all(ctx).firstOrNull { it.version == BuildConfig.VERSION_NAME }

    /** Every release in the changelog the app carries, newest first. */
    fun all(ctx: Context): List<ReleaseNotes> = runCatching {
        parse(ctx.assets.open("changelog.md").bufferedReader().use { it.readText() })
    }.getOrDefault(emptyList())

    /** From here on this version counts as known. */
    fun seen(ctx: Context) {
        runCatching { mark(ctx).writeText(BuildConfig.VERSION_NAME) }
    }

    /** `## 0.7.5 (2026-12-25)`, then a line for each change, `- **Its name.** What it does.` */
    internal fun parse(changelog: String): List<ReleaseNotes> =
        changelog.split(Regex("^## ", RegexOption.MULTILINE)).drop(1).map { part ->
            val head = part.lineSequence().first()
            ReleaseNotes(
                version = head.substringBefore(' ').trim(),
                date = head.substringAfter('(', "").substringBefore(')'),
                changes = part.lines().filter { it.startsWith("- ") }.map { line ->
                    val named = Regex("^\\*\\*(.+?)\\.?\\*\\*\\s+(.+)$").find(line.drop(2).trim())
                    Change(named?.let { plain(it.groupValues[1]) }, plain(named?.groupValues?.get(2) ?: line.drop(2).trim()))
                },
            )
        }.filter { it.changes.isNotEmpty() }

    private fun plain(markdown: String) =
        markdown.replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1").replace("**", "").replace("`", "")
}
