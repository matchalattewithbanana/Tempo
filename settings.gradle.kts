pluginManagement {
    repositories {
        // Android artifacts belong to Google Maven; do not probe it for every JVM plugin.
        google {
            content {
                includeGroupByRegex("androidx(\\..*)?")
                includeGroupByRegex("com\\.android(\\..*)?")
                includeGroupByRegex("com\\.google\\.android(\\..*)?")
                includeGroup("com.google.testing.platform")
            }
        }
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "CentralMirror"
        }
        mavenCentral()
        // Restrict the last-resort plugin repository to markers and known plugin families.
        gradlePluginPortal {
            content {
                includeModuleByRegex(".*", ".*\\.gradle\\.plugin")
                includeGroupByRegex("com\\.diffplug\\.spotless(\\..*)?")
                includeGroupByRegex("dev\\.detekt(\\..*)?")
                includeGroupByRegex("io\\.github\\.takahirom\\.roborazzi(\\..*)?")
                includeGroupByRegex("org\\.jetbrains\\.kotlin(\\..*)?")
                includeGroupByRegex("com\\.google\\.devtools\\.ksp(\\..*)?")
                includeGroupByRegex("com\\.google\\.dagger(\\..*)?")
            }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google {
            content {
                includeGroupByRegex("androidx(\\..*)?")
                includeGroupByRegex("com\\.android(\\..*)?")
                includeGroupByRegex("com\\.google\\.android(\\..*)?")
                includeGroup("com.google.testing.platform")
            }
        }
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "CentralMirror"
        }
        mavenCentral()
        // This coordinate exists on JitPack; skip all other repositories for it.
        exclusiveContent {
            forRepository {
                maven("https://jitpack.io")
            }
            filter {
                includeModule("com.github.PhilJay", "MPAndroidChart")
            }
        }
    }
}

rootProject.name = "Tempo"
include(":app", ":baselineprofile", ":lint-rules", ":core:designsystem")
