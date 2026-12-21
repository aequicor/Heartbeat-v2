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
    sourceSets.jvmTest.dependencies {
        implementation(libs.kotlinx.coroutines.test)
        val os = when {
            System.getProperty("os.name").startsWith("Windows") -> "windows"
            System.getProperty("os.name").startsWith("Mac") -> "macos"
            else -> "linux"
        }
        val arch = if (System.getProperty("os.arch") in listOf("aarch64", "arm64")) "arm64" else "x64"
        runtimeOnly("org.jetbrains.skiko:skiko-awt-runtime-$os-$arch:${libs.versions.skiko.get()}")
    }
    sourceSets.jvmMain.dependencies {
        implementation(project(":core:preferences:api"))
        implementation(project(":core:process"))
        implementation(project(":features:ai-engine-facade:api"))
        implementation(project(":di:api"))
        implementation(libs.jna)
        implementation(libs.windows.jna)
        implementation(libs.snakeyaml)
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
