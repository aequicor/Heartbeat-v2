plugins {
    id("heartbeat-kmp-universal")
}

kotlin {
    sourceSets.jvmMain.dependencies {
        implementation(libs.jna)
        implementation(libs.windows.jna)
    }
}
