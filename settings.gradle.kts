pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Heartbeat"
include(":platform:android", ":platform:desktop")
include(":di:api")
include(":core:platform-api", ":core:network", ":core:database", ":core:filesystem")
include(":core:process")
include(
    ":core:preferences:api",
    ":core:preferences:datastore",
    ":core:preferences:sqlite",
)
include(":storage:database")
include(
    ":designsystem:foundation",
    ":designsystem:sandbox",
    ":designsystem:consumer",
    ":designsystem:compose:theme",
    ":designsystem:compose:resources",
    ":designsystem:compose:components",
    ":designsystem:compose:chat",
    ":designsystem:compose:desktop",
)
// The review catalog and agent harness: it consumes the published kit and never ships in the app.
include(":uikit_sandbox")
include(
    ":navigation:api",
    ":navigation:decompose",
    ":navigation:decompose-compose",
)
include(
    ":features:ai-engine:api",
    ":features:ai-engine-facade:api",
    ":features:ai-engine-facade:impl",
    ":features:ai-engine-facade:settings:impl",
    ":features:ai-engine-facade:settings:presentation:decompose",
    ":features:ai-engine-facade:settings:ui:compose",
    ":features:engines:acp:api",
    ":features:engines:acp:impl",
    ":features:ai-studio:api",
    ":features:ai-studio:impl",
    ":features:ai-studio:presentation:decompose",
    ":features:ai-studio:ui:compose",
    ":features:editor:api",
    ":features:editor:impl",
    ":features:editor:presentation:decompose",
    ":features:editor:ui:compose",
    ":features:home:api",
    ":features:home:impl",
    ":features:home:presentation:decompose",
    ":features:home:ui:compose",
    ":features:mcp:api",
    ":features:mcp:impl",
    ":features:mcp:presentation:decompose",
    ":features:mcp:ui:compose",
    ":features:skill-builder:api",
    ":features:skill-builder:impl",
    ":features:skill-builder:presentation:decompose",
    ":features:skill-builder:ui:compose",
    ":features:settings:api",
    ":features:settings:impl",
    ":features:settings:presentation:decompose",
    ":features:settings:ui:compose",
    ":shell:api",
    ":shell:impl",
    ":shell:presentation:decompose",
    ":shell:ui:compose",
)
include(":architecture-tests")

includeBuild("vendor/aurora_compose/uikit") { name = "aurora-uikit" }
