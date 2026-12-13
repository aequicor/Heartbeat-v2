package io.github.aequicor.heartbeat.uikitsandbox.harness

import kotlin.system.exitProcess

/** Entry point of `:uikit_sandbox:verifyUiKit`. */
object UiKitVerifyMain {

    @JvmStatic
    fun main(args: Array<String>) {
        val root = UiKitFiles.repoRoot()
        val violations = UiKitVerifier.verify(root)
        if (violations.isEmpty()) {
            println("verifyUiKit: OK — registry, docs, references, tests, tokens and isolation are valid.")
            return
        }
        println("verifyUiKit: ${violations.size} violation(s)")
        violations.forEach { println("  - $it") }
        exitProcess(1)
    }
}
