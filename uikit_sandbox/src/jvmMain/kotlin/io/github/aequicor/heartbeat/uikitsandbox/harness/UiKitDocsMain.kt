package io.github.aequicor.heartbeat.uikitsandbox.harness

/** Entry point of `:uikit_sandbox:generateUiKitDocs`. */
object UiKitDocsMain {

    @JvmStatic
    fun main(args: Array<String>) {
        val root = UiKitFiles.repoRoot()
        val written = UiKitDocsGenerator.writeAll(root)
        println("generateUiKitDocs: wrote ${written.size} page(s)")
        written.forEach { println("  - ${root.relativize(it)}") }
    }
}
