package com.widgetlab.app.engine.render

import android.graphics.Path
import android.graphics.RectF
import android.util.Log

/**
 * The launcher's own smooth-rounded corner ("G2"/squircle), borrowed from the ROM.
 *
 * ColorOS does not round a folder with a circular arc. `SmoothRoundedManager.createIconFolderClipPath`
 * calls `OplusPath.addSmoothRoundRect(rect, r, r, weight, CCW)`, which hands off to a hidden
 * extension on [Path] that draws a continuous-curvature corner. A plain `addRoundRect` at the
 * same radius is visibly tighter at the diagonals, which is why fitting a circle to a ColorOS
 * corner always reads too large.
 *
 * `com.oplus.graphics.OplusPath` lives in oplus-framework.jar on the boot classpath, so it is
 * visible to every process on the ROM, and the hidden-API call it makes on [Path] is exempt
 * because the caller is itself a boot-classpath class. We only have to reach the wrapper, which
 * is ordinary reflection on a public OEM class.
 *
 * Everything here degrades: if the class, the constructor or the method is missing, or any call
 * throws, [addSmoothRoundRect] falls back to a plain round rect and the widget still draws.
 */
object OplusSmooth {

    /**
     * The weight the launcher uses for a folder of 2 or more columns AND rows.
     *
     * `createIconFolderClipPath` picks 1.1 for a 1x1/1x2/2x1 under one radius type and 0.99 for
     * another, but a span like ours (2x2) falls through to the unconditional branch, which is
     * this. It is `R.dimen.radius_weight` in the launcher, where it is also literally 3.
     */
    const val FOLDER_WEIGHT = 3f

    private const val TAG = "WidgetLabSmooth"

    /** Set on the first call; null once we know the ROM won't give us the path. */
    private val impl: ((Path, RectF, Float, Float) -> Unit)? by lazy { resolve() }

    /** Whether the ROM's own corner is being drawn. False means plain round rects. */
    val available: Boolean get() = impl != null

    /**
     * Add the launcher's corner to [path], or a plain round rect if the ROM won't give it to us.
     *
     * Direction is CCW to match `createIconFolderClipPath`; with a single contour it makes no
     * difference to either a fill or an even-odd inverse, but there is no reason to differ.
     */
    fun addSmoothRoundRect(path: Path, rect: RectF, radius: Float, weight: Float = FOLDER_WEIGHT) {
        val add = impl
        if (add != null) {
            try {
                add(path, rect, radius, weight)
                return
            } catch (t: Throwable) {
                Log.w(TAG, "smooth corner failed, falling back to a round rect", t)
            }
        }
        path.addRoundRect(rect, radius, radius, Path.Direction.CCW)
    }

    private fun resolve(): ((Path, RectF, Float, Float) -> Unit)? {
        // The launcher's own gate: OplusBuild.VERSION.SDK_VERSION >= 38 and smoothing switched on.
        // V2 routes through OplusPathAdapter(path, NEW_PATH_SMOOTH); anything older uses OplusPath
        // directly. Try the one the ROM would, then the other, then give up.
        val v2 = runCatching {
            val sdk = Class.forName("com.oplus.os.OplusBuild\$VERSION").getField("SDK_VERSION").getInt(null)
            val on = Class.forName("com.oplus.view.OplusSmoothRoundedManager")
                .getMethod("isSmoothRadiusOn").invoke(null) as Boolean
            sdk >= 38 && on
        }.getOrDefault(false)

        val order = if (v2) {
            listOf("com.oplus.graphics.OplusPathAdapter" to 1, "com.oplus.graphics.OplusPath" to null)
        } else {
            listOf("com.oplus.graphics.OplusPath" to null, "com.oplus.graphics.OplusPathAdapter" to 1)
        }

        for ((name, style) in order) {
            val made = runCatching {
                val cls = Class.forName(name)
                val ctor = if (style == null) cls.getConstructor(Path::class.java)
                           else cls.getConstructor(Path::class.java, Int::class.javaPrimitiveType)
                val method = cls.getMethod(
                    "addSmoothRoundRect",
                    RectF::class.java,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Path.Direction::class.java,
                )
                val fn: (Path, RectF, Float, Float) -> Unit = { path, rect, radius, weight ->
                    val wrapper = if (style == null) ctor.newInstance(path) else ctor.newInstance(path, style)
                    method.invoke(wrapper, rect, radius, radius, weight, Path.Direction.CCW)
                }
                // Prove it before we commit: a corner that leaves the path empty is no use.
                val probe = Path()
                fn(probe, RectF(0f, 0f, 100f, 100f), 20f, FOLDER_WEIGHT)
                check(!probe.isEmpty) { "$name produced an empty path" }
                fn
            }
            made.onSuccess {
                Log.i(TAG, "smooth corner via $name (v2=$v2)")
                return it
            }.onFailure {
                Log.i(TAG, "no smooth corner via $name: ${it.javaClass.simpleName}: ${it.message}")
            }
        }
        Log.i(TAG, "no smooth corner on this ROM; using round rects")
        return null
    }
}
