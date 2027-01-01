plugins {
    id("heartbeat-kmp-compose")
    id("heartbeat-metro")
}

kotlin {
    sourceSets.commonMain.dependencies {
        implementation(project(":features:mcp:api"))
        implementation(project(":designsystem:compose:components"))
        implementation(project(":designsystem:compose:theme"))
        implementation(project(":features:mcp:presentation:decompose"))
        implementation(project(":navigation:decompose-compose"))
    }
    sourceSets.jvmMain.dependencies {
        implementation(project(":di:api"))
    }
    sourceSets.jvmTest.dependencies {
        implementation(libs.compose.ui.test)
        implementation(compose.desktop.currentOs)
    }
}
