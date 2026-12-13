import dev.detekt.gradle.extensions.FailOnSeverity

plugins {
    alias(libs.plugins.detekt)
    alias(libs.plugins.spotless)
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

spotless {
    ratchetFrom(providers.gradleProperty("tempo.formatBase").orElse("origin/main").get())
    kotlin {
        target("**/src/**/*.kt")
        targetExclude("**/build/**")
        ktlint("1.7.1")
    }
    kotlinGradle {
        target("*.gradle.kts", "*/build.gradle.kts", "core/*/build.gradle.kts")
        ktlint("1.7.1")
    }
}

detekt {
    source.setFrom(
        fileTree(rootDir) {
            include("**/src/**/*.kt")
            exclude("**/build/**")
        }
    )
    config.setFrom(files("config/quality/detekt.yml"))
    baseline = file("config/quality/detekt-baseline.xml")
    basePath.set(layout.projectDirectory)
    failOnSeverity.set(FailOnSeverity.Warning)
    parallel = true
}

dependencies {
    detektPlugins(libs.detekt.compose)
}

tasks.register("qualityCheck") {
    group = "verification"
    description = "Check Kotlin formatting and run Detekt, including Compose rules."
    dependsOn("spotlessCheck", "detekt", ":lint-rules:test")
}
