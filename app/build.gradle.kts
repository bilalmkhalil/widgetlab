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
        // 31, not 29: COUI-Kit is minSdk 31 and says not to work around it with overrideLibrary.
        minSdk = 31
        // Kept in version.properties so tools/bump_version.py can change it; see docs/VERSIONING.md.
        versionCode = appVersion.getProperty("versionCode").toInt()
        versionName = appVersion.getProperty("versionName")
        // Where both apps look for a newer WidgetLab (update/). -PupdateFeed=… points a test build
        // somewhere else.
        val feed = providers.gradleProperty("updateFeed").orNull
        buildConfigField(
            "String", "RELEASE_FEED",
            "\"${feed ?: "https://api.github.com/repos/bilalmkhalil/widgetlab/releases/latest"}\"",
        )
        // The page of WidgetLab's latest release, which says its number and has no hourly limit.
        // Empty when -PupdateFeed points a test build somewhere else.
        // -PupdatePage=… names another page, to try the notification with a number not used before.
        val page = providers.gradleProperty("updatePage").orNull
            ?: if (providers.gradleProperty("updateFeed").isPresent) ""
            else "https://github.com/bilalmkhalil/widgetlab/releases/latest"
        buildConfigField("String", "RELEASE_PAGE", "\"$page\"")
        // Minutes between checks. -PupdateEvery=1 makes a build for trying the notification out.
        buildConfigField("int", "CHECK_MINUTES", providers.gradleProperty("updateEvery").getOrElse("60"))
    }

    // Two apps from one codebase, and one file to install: WidgetLab carries the helper's APK in
    // its assets and asks to install it on first run (helper/HelperInstaller).
    //  - studio: WidgetLab itself. The catalog, the options and the settings, under its own name,
    //    so ColorOS shows its own icon and lists it in recent apps.
    //  - helper: the widgets, their data and their permissions. It has to wear the search app's
    //    package name, and that name is what cost the app its icon and its place in recents.
    // src/main is what both draw with; bridge/Bridge.kt is how they talk.
    flavorDimensions += "part"
    productFlavors {
        create("studio") {
            dimension = "part"
            applicationId = "com.widgetlab.app"
            targetSdk = 36
            buildConfigField("int", "HELPER_VERSION", appVersion.getProperty("helperVersionCode"))
        }
        create("helper") {
            dimension = "part"
            // Not a typo, and not OPPO's app: this is WidgetLab's helper (namespace stays com.widgetlab.app).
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
            // 28, on purpose. The Toggles widget switches Wi-Fi and Bluetooth with one tap and no
            // question, and Android allows that only to apps built for Android 9 or older (Wi-Fi)
            // and Android 12 or older (Bluetooth). Read in this phone's own services: ColorOS 17's
            // WifiServiceImpl.setWifiEnabled and bluetooth/PermissionChecker.enforceCompatChange.
            // 28 is also the oldest Android 17 runs without a warning. Raise it and both taps fail.
            // Google Play would refuse it, but this app is not on Play.
            targetSdk = 28
            versionCode = appVersion.getProperty("helperVersionCode").toInt()
            versionName = appVersion.getProperty("helperVersionName")
        }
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
        // -PreleaseKey: a debug build that installs over a release one, for trying it on the phone.
        debug {
            if (providers.gradleProperty("releaseKey").isPresent && signing.getProperty("storeFile") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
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
        // See the helper's targetSdk above.
        disable += "ExpiredTargetSdkVersion"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

/** Puts the helper's APK into WidgetLab's assets as helper.apk, and the changelog beside it. */
abstract class PackHelper : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val apk: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val changelog: RegularFileProperty

    @get:OutputDirectory
    abstract val out: DirectoryProperty

    @TaskAction
    fun pack() {
        val file = apk.get().asFile.listFiles().orEmpty().single { it.extension == "apk" }
        file.copyTo(out.get().asFile.resolve("helper.apk"), overwrite = true)
        changelog.get().asFile.copyTo(out.get().asFile.resolve("changelog.md"), overwrite = true)
    }
}

// The two variants meet here whichever is configured first.
val helperApks = mutableMapOf<String, DirectoryProperty>()
fun helperApk(buildType: String) = helperApks.getOrPut(buildType) { objects.directoryProperty() }

androidComponents {
    onVariants(selector().withFlavor("part" to "helper")) { v ->
        helperApk(v.buildType!!).set(v.artifacts.get(com.android.build.api.artifact.SingleArtifact.APK))
    }
    onVariants(selector().withFlavor("part" to "studio")) { v ->
        val pack = tasks.register<PackHelper>("packHelper${v.name.replaceFirstChar(Char::uppercase)}") {
            apk.set(helperApk(v.buildType!!))
            changelog.set(rootProject.layout.projectDirectory.file("CHANGELOG.md"))
        }
        v.sources.assets?.addGeneratedSourceDirectory(pack, PackHelper::out)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.serialization.json)
    // The compiler plugin wants it on every variant; the helper draws no Compose.
    implementation(libs.androidx.compose.runtime)

    // The helper refreshes the widgets with it, WidgetLab looks for its own updates.
    implementation(libs.androidx.work.runtime.ktx)

    // WorkManager alone would settle for much older ones in the helper than WidgetLab has.
    constraints {
        "helperImplementation"("androidx.collection:collection:1.6.0")
        "helperImplementation"("androidx.lifecycle:lifecycle-runtime:2.10.0")
    }

    "studioImplementation"(libs.androidx.activity.compose)
    "studioImplementation"(libs.androidx.compose.ui)
    "studioImplementation"(libs.androidx.compose.foundation)
    "studioImplementation"(libs.androidx.compose.material3)
    "studioImplementation"(libs.androidx.compose.ui.tooling.preview)
    // The Music widget's light is COUI-Kit's (see ConeShader), and the helper draws it too. Only
    // that one class runs there, so it goes without the rest of Compose, which would double the
    // helper: the geometry is all it needs.
    "helperImplementation"(libs.coui) { isTransitive = false }
    "helperImplementation"(libs.androidx.compose.ui.geometry)
    // The ColorOS look. coui-material3 makes COUI components follow our MaterialTheme, so the
    // wallpaper's dynamic colour still drives the accent.
    "studioImplementation"(libs.coui)
    "studioImplementation"(libs.coui.material3)
    "studioImplementation"(libs.coui.icons)
}
