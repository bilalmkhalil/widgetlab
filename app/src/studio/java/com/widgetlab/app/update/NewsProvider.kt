package com.widgetlab.app.update

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import com.widgetlab.app.bridge.Bridge

/** Where the helper says that a newer WidgetLab is out. Only [call] does anything. */
class NewsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context!!.applicationContext
        if (ctx.packageManager.checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
            throw SecurityException("Only WidgetLab Helper may use this")
        }
        if (method != Bridge.NEWS || arg == null) return null
        val token = Binder.clearCallingIdentity()
        try {
            val told = UpdateCheckWorker.tell(ctx, arg)
            if (told && AppUpdate.release?.version != arg) AppUpdate.prepare(ctx)
            return Bundle().apply { putBoolean(Bridge.NEWS, told) }
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
