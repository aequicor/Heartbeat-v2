plugins {
    id("heartbeat-kmp-decompose")
    id("heartbeat-metro")
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(project(":features:skill-builder:impl"))
        implementation(project(":navigation:decompose"))
        implementation(libs.kotlinx.coroutines.core)
    }
    sourceSets.jvmMain.dependencies {
        implementation(project(":di:api"))
    }
}
