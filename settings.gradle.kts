pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // COUI-Kit's preview builds are published only here. Limited to COUI-Kit's own group,
        // so nothing else can be resolved from it.
        maven("https://jitpack.io") {
            content { includeGroup("com.github.itoseo.coui-kit") }
        }
    }
}
rootProject.name = "WidgetLab"
include(":app")
