pluginManagement {
    repositories {
        // Local copy of every plugin and library the build uses (see repository/), checked first
        // so the project builds without network access.
        maven { url = uri(File(settingsDir, "repository")) }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri(File(settingsDir, "repository")) }
        google()
        mavenCentral()
    }
}

rootProject.name = "LolaSpeakTutor"
include(":app")
include(":engine-api")
include(":engine")
