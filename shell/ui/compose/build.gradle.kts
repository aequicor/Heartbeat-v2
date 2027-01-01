plugins {
    id("heartbeat-kmp-compose")
}

kotlin {
    sourceSets.jvmMain.get().kotlin.srcDir("src/sharedJvmMain/kotlin")
    sourceSets.androidMain.get().kotlin.srcDir("src/sharedJvmMain/kotlin")
    sourceSets.commonMain.dependencies {
        implementation(project(":shell:api"))
        implementation(project(":shell:presentation:decompose"))
        implementation(project(":navigation:api"))
        implementation(project(":navigation:decompose"))
        implementation(project(":navigation:decompose-compose"))
        implementation(project(":designsystem:compose:components"))
        implementation(libs.decompose.extensions.compose)
        implementation(libs.kotlinx.coroutines.core)
    }
    sourceSets.jvmMain.dependencies {
        implementation(libs.windows.jna)
    }
    sourceSets.jvmTest.dependencies {
        implementation(libs.compose.ui.test)
        implementation(compose.desktop.currentOs)
    }
}
