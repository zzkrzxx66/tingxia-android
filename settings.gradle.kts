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

rootProject.name = "TingXia"
include(":app")

include(":core:musicfree-model", ":core:musicfree-plugin")
include(":core:quickjs")
include(":core:ximalaya-model", ":core:ximalaya-protocol", ":core:ximalaya-account")
