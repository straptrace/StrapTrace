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
        // Only the Polar SDK comes from JitPack.
        maven("https://jitpack.io") {
            content { includeGroup("com.github.polarofficial") }
        }
    }
}

rootProject.name = "StrapTrace"
include(":app")
