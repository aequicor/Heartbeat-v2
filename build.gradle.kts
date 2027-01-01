plugins {
    base
    id("heartbeat-dev-run")
    id("heartbeat-detekt")
    id("heartbeat-git-hooks")
    id("heartbeat-architecture-check")
}

// <aurora:checks>
apply(from = "vendor/aurora_compose/integration/check.gradle.kts")
// </aurora:checks>

// The reviewed-commit CI matrix also invokes this task directly.
tasks.named("architectureCheck") {
    dependsOn("checkAuroraUi")
}
