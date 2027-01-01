plugins {
    id("heartbeat-compose-designsystem")
}

kotlin {
    sourceSets.commonMain.dependencies {
        api("ru.aequicor.aurora:ai-chat")
    }
}
