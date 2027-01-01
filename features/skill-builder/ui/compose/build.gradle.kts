plugins {
    id("heartbeat-kmp-compose")
    id("heartbeat-metro")
}

kotlin {
    sourceSets.commonMain.dependencies {
        implementation(project(":features:skill-builder:api"))
        implementation(project(":designsystem:compose:components"))
        implementation(project(":designsystem:compose:theme"))
        implementation(project(":features:skill-builder:presentation:decompose"))
        implementation(project(":navigation:decompose-compose"))
    }
    sourceSets.jvmMain.dependencies {
        implementation(project(":designsystem:compose:chat"))
        implementation(libs.filekit.dialogs.compose)
        implementation(project(":di:api"))
        implementation(libs.jetbrains.markdown)
        implementation(libs.kotlinx.coroutines.core)
        implementation(libs.okhttp)
        implementation(libs.okio)
    }
    sourceSets.jvmTest.dependencies {
        implementation(libs.compose.ui.test)
        implementation(compose.desktop.currentOs)
    }
}
