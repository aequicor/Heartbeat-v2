@file:OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)

plugins {
    id("heartbeat-compose-designsystem")
}

// The kit sandbox is a review harness with its own registry, docs and isolation gates
// (`verifyUiKit`, `verifyKitFirst`). Product lint rules for declaration layout and method size
// do not describe its docs playground, so keep detekt for product modules only.
tasks.withType<dev.detekt.gradle.Detekt>().configureEach { enabled = false }

kotlin {
    sourceSets.jvmMain {
        // The registry and the copyable snippets are runtime resources of the catalog and of the
        // headless verifier. Keeping them as resources means the app and the harness read the same
        // machine-readable registry.
        resources.srcDir("registry")
        resources.srcDir("snippets")
        dependencies {
            implementation(project(":designsystem:foundation"))
            implementation(project(":designsystem:compose:theme"))
            implementation(project(":designsystem:compose:components"))
            implementation(project(":designsystem:compose:resources"))
            implementation(libs.snakeyaml)
            implementation(compose.desktop.currentOs)
        }
    }
    sourceSets.jvmTest.dependencies {
        implementation(compose.uiTest)
        implementation(project(":designsystem:foundation"))
        implementation(project(":designsystem:compose:theme"))
        implementation(project(":designsystem:compose:components"))
        implementation(project(":designsystem:compose:resources"))
        implementation(compose.desktop.currentOs)
    }
}

val jvmRuntimeClasspath = configurations.getByName("jvmRuntimeClasspath")

/** Forwards `-Phb.uikit.*` to the sandbox JVM, so CI can open another route without a code edit. */
fun JavaExec.forwardUiKitProperties() {
    gradle.startParameter.projectProperties
        .filterKeys { it.startsWith("hb.uikit.") }
        .forEach { (key, value) -> systemProperty(key, value) }
}

tasks.register<JavaExec>("runUiKitSandbox") {
    group = "application"
    description = "Launches the Aurora UI kit catalog and docs playground."
    dependsOn(tasks.named("jvmJar"))
    classpath(tasks.named("jvmJar"), jvmRuntimeClasspath)
    mainClass.set("io.github.aequicor.heartbeat.uikitsandbox.UiKitSandboxEntry")
    forwardUiKitProperties()
}

tasks.register<JavaExec>("captureUiKit") {
    group = "verification"
    description = "Renders the selected kit element and the contact sheet to PNG plus index.html."
    dependsOn(tasks.named("jvmJar"))
    classpath(tasks.named("jvmJar"), jvmRuntimeClasspath)
    mainClass.set("io.github.aequicor.heartbeat.uikitsandbox.harness.UiKitCaptureMain")
    systemProperty("java.awt.headless", "true")
    forwardUiKitProperties()
    providers.gradleProperty("uikit.id").orNull?.let { args("--id", it) }
    providers.gradleProperty("uikit.state").orNull?.let { args("--state", it) }
    providers.gradleProperty("uikit.all").orNull?.let { args("--all") }
    providers.gradleProperty("uikit.width").orNull?.let { args("--width", it) }
    providers.gradleProperty("uikit.out").orNull?.let { args("--out", it) }
}

tasks.register<JavaExec>("generateUiKitDocs") {
    group = "documentation"
    description = "Regenerates the kit docs pages from the machine-readable registry."
    dependsOn(tasks.named("jvmJar"))
    classpath(tasks.named("jvmJar"), jvmRuntimeClasspath)
    mainClass.set("io.github.aequicor.heartbeat.uikitsandbox.harness.UiKitDocsMain")
}

val verifyUiKit = tasks.register<JavaExec>("verifyUiKit") {
    group = "verification"
    description = "Validates the registry, docs, reference cards, tests, token usage and isolation."
    dependsOn(tasks.named("jvmJar"))
    classpath(tasks.named("jvmJar"), jvmRuntimeClasspath)
    mainClass.set("io.github.aequicor.heartbeat.uikitsandbox.harness.UiKitVerifyMain")
}

val verifyKitFirst = tasks.register<JavaExec>("verifyKitFirst") {
    group = "verification"
    description = "Checks that every production integration references a complete sandbox review."
    dependsOn(tasks.named("jvmJar"))
    classpath(tasks.named("jvmJar"), jvmRuntimeClasspath)
    mainClass.set("io.github.aequicor.heartbeat.uikitsandbox.harness.KitFirstVerifyMain")
}

tasks.register<JavaExec>("scaffoldUiKit") {
    group = "documentation"
    description = "Creates a kit element skeleton; the implementation is emitted only after a port brief."
    dependsOn(tasks.named("jvmJar"))
    classpath(tasks.named("jvmJar"), jvmRuntimeClasspath)
    mainClass.set("io.github.aequicor.heartbeat.uikitsandbox.harness.UiKitScaffoldMain")
    providers.gradleProperty("uikit.id").orNull?.let { args("--id", it) }
    providers.gradleProperty("uikit.section").orNull?.let { args("--section", it) }
    providers.gradleProperty("uikit.title").orNull?.let { args("--title", it) }
}

// A plain module test runs the docs/registry gate too, so CI cannot skip it.
tasks.named("jvmTest") {
    dependsOn(verifyUiKit, verifyKitFirst)
    inputs.property("goldenMode", providers.environmentVariable("HB_GOLDEN_MODE").orElse(""))
}
