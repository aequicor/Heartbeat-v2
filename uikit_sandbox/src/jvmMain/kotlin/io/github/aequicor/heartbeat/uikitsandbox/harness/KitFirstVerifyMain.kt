package io.github.aequicor.heartbeat.uikitsandbox.harness

import kotlin.system.exitProcess

/** Entry point of `:uikit_sandbox:verifyKitFirst`. */
object KitFirstVerifyMain {

    @JvmStatic
    fun main(args: Array<String>) {
        val root = UiKitFiles.repoRoot()
        val violations = KitFirstVerifier.verify(root)
        if (violations.isEmpty()) {
            println("verifyKitFirst: OK — no production integration without a complete review.")
            return
        }
        println("verifyKitFirst: ${violations.size} violation(s)")
        violations.forEach { println("  - $it") }
        exitProcess(1)
    }
}
