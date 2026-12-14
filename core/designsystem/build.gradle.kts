plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "me.avinas.tempo.designsystem"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 1
            }
    }
    defaultConfig {
        minSdk = 26
    }
    buildFeatures {
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            optIn.add("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
        }
    }
}

composeCompiler {
    if (providers
            .gradleProperty("tempo.composeReports")
            .map(String::toBooleanStrict)
            .orElse(false)
            .get()
    ) {
        reportsDestination.set(layout.buildDirectory.dir("reports/compose"))
        metricsDestination.set(layout.buildDirectory.dir("reports/compose"))
    }
}

dependencies {
    lintChecks(project(":lint-rules"))
    api(platform(libs.compose.bom))
    api(libs.compose.material3)
    implementation(libs.compose.material.icons)
}
