package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.widgetlab.app.bridge.Bridge
import com.widgetlab.app.engine.AppSettings
import com.widgetlab.app.engine.Lang
import com.widgetlab.app.engine.WidgetLook
import com.widgetlab.app.engine.store.WidgetStore
import com.widgetlab.app.engine.tr
import kotlin.concurrent.thread

/** Goes through every call of the helper's bridge the way WidgetLab does. Simulator only: it saves a look. */
class BridgeCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val pending = goAsync()
        thread {
            fun call(m: String, b: Bundle? = null) = ctx.contentResolver.call(Uri.parse("content://${Bridge.AUTHORITY}"), m, null, b)
            fun say(what: String, ok: Boolean) = Log.i("BridgeCheck", (if (ok) "ok   " else "FAIL ") + what)
            runCatching {
                val before = call(Bridge.EXPORT)!!
                say("export has every file", (Bridge.CHOICES + Bridge.VIEW).all { before.getBundle(it) != null })
                val values = call(Bridge.VALUES)!!
                say("values: ${values.size()}", values.getString("battery.level") != null && values.getString("toggles.data") != null)
                // The two cities may only be sent for their weather when the app says it shows them.
                val sky = ctx.getSharedPreferences("city_weather", 0)
                sky.edit().clear().commit()
                repeat(3) { call(Bridge.VALUES); Thread.sleep(1000) }
                say("cities not asked about unless shown", !sky.contains("readings"))
                repeat(5) { if (!sky.contains("readings")) { call(Bridge.VALUES, Bundle().apply { putBoolean(Bridge.CITIES, true) }); Thread.sleep(1000) } }
                say("cities asked about while shown (needs the network)", sky.contains("readings"))
                val access = call(Bridge.ACCESS)!!
                say("access", access.containsKey(Bridge.USAGE) && access.containsKey(Bridge.SILENCE))
                val placed = ctx.getSharedPreferences("widgets", 0).all.size
                val next = Bundle(before.getBundle("settings")).apply { putString("look", "SOLID"); putString("language", "pl") }
                call(Bridge.APPLY, Bundle().apply { putBundle("settings", next); putBundle("boards", before.getBundle("boards")) })
                say("apply saves the look", AppSettings.look(ctx) == WidgetLook.SOLID)
                say("and the language, at once", Lang.code == "pl" && tr("Settings") == "Ustawienia" && call(Bridge.VALUES)!!.getString("toggles.data")!!.contains("Dźwięk"))
                call(Bridge.APPLY, Bundle().apply { for (f in Bridge.CHOICES) putBundle(f, before.getBundle(f)) })
                val after = Bridge.CHOICES.all { f ->
                    val a = before.getBundle(f)!!; val b = Bridge.read(ctx, f)
                    @Suppress("DEPRECATION")
                    a.keySet() == b.keySet() && a.keySet().all { a.get(it) == b.get(it) }
                }
                say("and puts everything back", after)
                say("placed widgets untouched: $placed", ctx.getSharedPreferences("widgets", 0).all.size == placed)
                val calendars = call(Bridge.CALENDARS)!!.getString(Bridge.CALENDARS)!!
                say("calendars: $calendars", runCatching { com.widgetlab.app.engine.data.MonthProvider.heard(calendars) }.isSuccess)
                say("granted", call(Bridge.GRANTED) != null)
                say("unknown call refused", call("nonsense") == null)
            }.onFailure { Log.e("BridgeCheck", "FAIL", it) }
            pending.finish()
        }
    }
}
