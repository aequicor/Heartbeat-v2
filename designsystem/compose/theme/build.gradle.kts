plugins {
    id("heartbeat-compose-designsystem")
}

kotlin {
    sourceSets.commonMain.dependencies {
        api("ru.aequicor.aurora:workspace")
        implementation(libs.compose.ui)
        api(project(":designsystem:foundation"))
    }
}
