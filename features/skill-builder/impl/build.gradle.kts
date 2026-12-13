import app.cash.sqldelight.gradle.SqlDelightExtension

plugins {
    id("heartbeat-kmp-universal")
    id("heartbeat-metro")
    id("heartbeat-sqldelight")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(project(":features:skill-builder:api"))
        implementation(project(":core:database"))
        implementation(libs.kotlinx.serialization.json)
    }
    sourceSets.jvmMain.dependencies {
        implementation(project(":core:preferences:api"))
        implementation(project(":features:ai-engine-facade:api"))
        implementation(project(":di:api"))
        implementation(libs.jetbrains.markdown)
        implementation(libs.skiko.awt)
    }
}

configure<SqlDelightExtension> {
    databases {
        create("HeartbeatDatabase") {
            packageName.set("io.github.aequicor.heartbeat.features.skillbuilder.db")
        }
    }
}
