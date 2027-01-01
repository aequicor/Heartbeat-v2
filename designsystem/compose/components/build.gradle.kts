plugins {
    id("heartbeat-compose-designsystem")
}

kotlin {
    sourceSets.commonMain.dependencies {
        api("ru.aequicor.aurora:controls")
        api("ru.aequicor.aurora:menu")
        api("ru.aequicor.aurora:fields-outlined")
        api("ru.aequicor.aurora:fields-plain")
        api(project(":designsystem:foundation"))
        api(project(":designsystem:compose:theme"))
        api(project(":designsystem:compose:resources"))
        implementation(compose.components.resources)
    }
    sourceSets.jvmTest.dependencies {
        implementation(libs.compose.ui)
        implementation(libs.compose.ui.test)
        implementation(compose.desktop.currentOs)
    }
}

compose.resources {
    generateResClass = never
}
