@file:OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)

plugins {
    id("heartbeat-desktop-wheel")
    id("heartbeat-kmp-compose")
    id("heartbeat-metro")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android { androidResources.enable = true }
    sourceSets.jvmMain.dependencies {
        compileOnly(libs.jcef.api)
        implementation(libs.filekit.dialogs.compose)
        implementation(libs.flexmark.html2md)
        implementation(libs.windows.jna)
    }
    sourceSets.androidMain.dependencies {
        implementation(libs.androidx.activity.compose)
        implementation(libs.androidx.core)
    }
    sourceSets.commonMain.dependencies {
        implementation(compose.components.resources)
        implementation(project(":designsystem:compose:components"))
        implementation(project(":features:ai-studio:api"))
        implementation(project(":features:ai-studio:impl"))
        implementation(project(":features:ai-engine-facade:api"))
        implementation(project(":features:ai-studio:presentation:decompose"))
        implementation(project(":features:settings:api"))
        implementation(project(":navigation:decompose-compose"))
        implementation(project(":di:api"))
        implementation(libs.jetbrains.markdown)
        implementation(libs.kotlinx.coroutines.core)
        implementation(libs.kotlinx.serialization.json)
    }
    sourceSets.jvmTest.dependencies {
        implementation(compose.uiTest)
        implementation(compose.desktop.currentOs)
    }
}

compose.resources {
    packageOfResClass = "io.github.aequicor.heartbeat.features.aistudio.ui.resources"
}
