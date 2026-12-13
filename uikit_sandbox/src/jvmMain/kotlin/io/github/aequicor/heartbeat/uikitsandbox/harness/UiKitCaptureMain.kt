package io.github.aequicor.heartbeat.uikitsandbox.harness

import io.github.aequicor.heartbeat.uikitsandbox.UiKitBootstrap
import io.github.aequicor.heartbeat.uikitsandbox.UiKitBootstrapLoader
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryLoader
import kotlin.system.exitProcess

/** Entry point of `:uikit_sandbox:captureUiKit`. */
object UiKitCaptureMain {

    @JvmStatic
    fun main(args: Array<String>) {
        val options = args.toList().chunked(2)
            .filter { it.size == 2 }
            .associate { it[0] to it[1] }
        val root = UiKitFiles.repoRoot()
        val registry = UiKitRegistryLoader.loadFromFile(UiKitFiles.registry(root), UiKitFiles.snippets(root))
        val bootstrap = UiKitBootstrapLoader.load(registryProvider = { registry })
        val ready = when (bootstrap) {
            is UiKitBootstrap.Ready -> bootstrap
            is UiKitBootstrap.Failed -> {
                println("captureUiKit: ${bootstrap.title} — ${bootstrap.detail}")
                bootstrap.alternatives.forEach { println("  - $it") }
                exitProcess(2)
            }
        }
        val id = options["--id"] ?: ready.entry.id
        val state = options["--state"]
        val width = options["--width"]?.toIntOrNull() ?: ready.effective.launch.width
        val output = options["--out"]?.let { root.resolve(it) }
            ?: UiKitFiles.module(root).resolve("build/uikit-capture")
        val captureOptions = UiKitCaptureOptions(
            id = id,
            state = state,
            width = width,
            appearance = ready.effective.launch.appearance,
            density = ready.effective.launch.density,
            rtl = ready.effective.launch.rtl,
            reducedMotion = ready.effective.launch.reducedMotion,
            output = output,
        )
        val result = try {
            UiKitCapture.capture(root, registry, captureOptions)
        } catch (error: IllegalArgumentException) {
            println("captureUiKit: ${error.message}")
            exitProcess(2)
        }
        println("captureUiKit: ${result.stateImages.size} state image(s) for '$id'")
        result.stateImages.forEach { (stateName, file) -> println("  - $stateName: ${root.relativize(file)}") }
        println("  contact sheet: ${root.relativize(result.contactSheet)}")
        println("  index: ${root.relativize(result.index)}")
        if (args.contains("--all")) {
            registry.entries.forEach { entry ->
                val perEntry = captureOptions.copy(id = entry.id, state = entry.defaultState)
                val single = UiKitCapture.capture(root, registry, perEntry)
                println("  entry: ${entry.route} -> ${root.relativize(single.index)}")
            }
        }
    }

    private fun List<String>.option(name: String): String? {
        val index = indexOf(name)
        return if (index >= 0) getOrNull(index + 1) else null
    }
}
