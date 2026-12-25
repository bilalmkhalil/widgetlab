import java.util.Properties

val appVersion = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}

// Release signing. Both keystore.properties and the keystore it points at are outside git, so a
// fresh clone has neither. That is deliberate: without them a release build still assembles, just
// unsigned, rather than failing on a key nobody else can have.
val signing = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.widgetlab.app"
    // COUI-Kit's AAR metadata asks for at least 37.1; its own build uses 37.2.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Not a typo, and not OPPO's app: this is WidgetLab (namespace stays com.widgetlab.app).
        // The ColorOS launcher rounds a widget's live blur at the app-icon corner, about 6 dp,
        // while the folder next to it gets 20 dp. The only branch that hands a widget the folder's
        // corner is CustomLauncherAppWidgetHostView.isQuickSearchWidget(), which tests
        // itemInfo.getTargetComponent().getPackageName() against this exact string -- the package,
        // not the class, so the provider's class name alone does not reach it. Measured on a
        // Reno 15 (ColorOS 17): the corner goes 6 dp -> 20 dp, matching the folder.
        //
        // This is a personal build. The name is free on this ROM (OPPO ships
        // com.oppo.quicksearchbox), but it is someone else's namespace: do not publish under it,
        // and expect a collision if a device ever ships the real package. The flag also turns on
        // SearchWidgetBrightnessHelper and changes a cell-layout branch. Changing it back means
        // putting LAUNCHER_BLUR_CORNER_DP back to 6 as well.
        applicationId = "com.heytap.quicksearchbox"
        // 31, not 29: COUI-Kit is minSdk 31 and says not to work around it with overrideLibrary.
        minSdk = 31
        // 28, on purpose. The Toggles widget switches Wi-Fi and Bluetooth with one tap and no
        // question, and Android allows that only to apps built for Android 9 or older (Wi-Fi)
        // and Android 12 or older (Bluetooth). Read in this phone's own services: ColorOS 17's
        // WifiServiceImpl.setWifiEnabled and bluetooth/PermissionChecker.enforceCompatChange.
        // 28 is also the oldest Android 17 runs without a warning. Raise it and both taps fail.
        // Google Play would refuse it, but this app is not on Play.
        targetSdk = 28
        // Kept in version.properties so tools/bump_version.py can change it; see docs/VERSIONING.md.
        versionCode = appVersion.getProperty("versionCode").toInt()
        versionName = appVersion.getProperty("versionName")
    }

    signingConfigs {
        create("release") {
            signing.getProperty("storeFile")?.let {
                storeFile = file(it)
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (signing.getProperty("storeFile") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // See targetSdk above.
        disable += "ExpiredTargetSdkVersion"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    // The ColorOS look. coui-material3 makes COUI components follow our MaterialTheme, so the
    // wallpaper's dynamic colour still drives the accent.
    implementation(libs.coui)
    implementation(libs.coui.material3)
    implementation(libs.coui.icons)
}
