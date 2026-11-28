import app.cash.sqldelight.gradle.SqlDelightExtension

plugins {
    id("heartbeat-kmp-universal")
    id("heartbeat-metro")
    id("heartbeat-sqldelight")
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(project(":features:mcp:api"))
        implementation(project(":core:database"))
        implementation(libs.kotlinx.coroutines.core)
        implementation(libs.kotlinx.serialization.json)
        implementation(libs.okio)
    }
    sourceSets.jvmMain.dependencies {
        implementation(project(":core:process"))
        implementation(project(":features:ai-engine-facade:api"))
        implementation(libs.jna)
        implementation(libs.ktor.server.cio)
        implementation(libs.ktor.server.content.negotiation)
        implementation(libs.ktor.serialization.json)
        implementation(libs.mcp.sdk.client)
        implementation(libs.mcp.sdk.server)
        implementation(libs.okhttp)
        implementation(project(":di:api"))
    }
}

configure<SqlDelightExtension> {
    databases {
        create("HeartbeatDatabase") {
            packageName.set("io.github.aequicor.heartbeat.features.mcp.db")
        }
    }
}
