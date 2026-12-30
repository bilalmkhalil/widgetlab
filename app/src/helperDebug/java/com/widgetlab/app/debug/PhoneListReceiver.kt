package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.widgetlab.app.engine.data.PhonePicture
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Debug builds only: looks every phone of assets/phones.json up on its maker's site, the way that phone
 * itself would, and writes which page has it and in which colours to files/phones_<brand>.txt. Reads
 * the pages' text alone, never a picture. `--es brand OPPO`; run it after adding to the list.
 */
class PhoneListReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = check(context.applicationContext, intent.getStringExtra("brand") ?: "OPPO")

    companion object {
        fun check(ctx: Context, brand: String) {
            thread {
                val list = PhonePicture.packed(ctx)
                val read = ConcurrentHashMap<String, String>()
                val models = list.phones.filter { it.value.brand == brand }.keys.toList()
                val lines = ConcurrentHashMap<String, String>()
                val pool = Executors.newFixedThreadPool(6)
                for (m in models) pool.execute {
                    val got = runCatching {
                        PhonePicture.search(list, m, "", "") { url ->
                            read[url] ?: (PhonePicture.get(url)?.toString(Charsets.UTF_8).orEmpty()).also { read[url] = it }
                        }
                    }
                    val names = list.phones.getValue(m).names.keys.joinToString(" / ")
                    lines[m] = "$m\t$names\t" + (got.exceptionOrNull()?.let { "ERROR $it" } ?: got.getOrNull()?.let { (page, all) -> "$page\t${all.joinToString(" ; ") { "${it.name}=${it.url}" }}" } ?: "NONE")
                }
                pool.shutdown()
                pool.awaitTermination(20, TimeUnit.MINUTES)
                File(ctx.filesDir, "phones_$brand.txt").writeText(models.joinToString("\n") { lines[it].orEmpty() })
                for (m in models) Log.i("PhoneList", lines[m].orEmpty().take(1500))
                Log.i("PhoneList", "done: ${models.size} phones, ${read.size} pages")
            }
        }
    }
}
