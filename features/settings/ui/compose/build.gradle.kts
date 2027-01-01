plugins {
    id("heartbeat-kmp-compose")
    id("heartbeat-metro")
}

kotlin {
    sourceSets.androidMain.dependencies {
        implementation(libs.androidx.activity.compose)
    }
    sourceSets.commonMain.dependencies {
        implementation("ru.aequicor.aurora:templates")
        implementation(compose.components.resources)
        implementation(project(":features:settings:api"))
        implementation(project(":features:settings:presentation:decompose"))
        implementation(project(":navigation:decompose-compose"))
        implementation(project(":designsystem:compose:components"))
        implementation(project(":di:api"))
        implementation(libs.kotlinx.coroutines.core)
    }
    sourceSets.jvmTest.dependencies {
        implementation(libs.compose.ui.test)
        implementation(compose.desktop.currentOs)
    }
}

compose.resources {
    packageOfResClass = "io.github.aequicor.heartbeat.features.settings.ui.resources"
}
