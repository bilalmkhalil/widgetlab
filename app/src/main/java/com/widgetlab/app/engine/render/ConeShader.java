package com.widgetlab.app.engine.render;

import android.graphics.RuntimeShader;
import android.os.Build;
import androidx.annotation.RequiresApi;
import com.itos.coui.progressbar.CouiConicProgressRenderer;

/**
 * COUI-Kit's light behind a playing progress bar, from its ConicGlowProgressBar. The component is
 * Compose, which cannot be put in a Home screen widget, but its renderer hands out the shader the
 * light is made of. Java, because Kotlin holds the method back as the library's own.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
final class ConeShader {
    private ConeShader() {}

    static RuntimeShader create() {
        return new CouiConicProgressRenderer(true).prepareCone$coui();
    }
}
