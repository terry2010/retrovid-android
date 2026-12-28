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
    }
}

rootProject.name = "RetroVidAndroid"

include(
    ":core:model",
    ":core:engine",
    ":core:data",
    ":core:platform",
    ":core:server",
    ":core:relay",
    ":core:update",
    ":app",
)
