package io.github.aequicor.heartbeat.uikitsandbox.harness

import kotlin.system.exitProcess

/** Entry point of `:uikit_sandbox:scaffoldUiKit`. */
object UiKitScaffoldMain {

    @JvmStatic
    fun main(args: Array<String>) {
        val options = args.toList().chunked(2).associate { it.first() to it.getOrElse(1) { "" } }
        val id = options["--id"]
        val section = options["--section"]
        if (id.isNullOrBlank() || section.isNullOrBlank()) {
            println("usage: scaffoldUiKit --id <kebab-id> --section <${io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection.ids.joinToString("|")}> [--title <title>]")
            exitProcess(2)
        }
        val root = UiKitFiles.repoRoot()
        when (val result = UiKitScaffold.scaffold(root, id, section, options["--title"].orEmpty())) {
            is UiKitScaffoldResult.WaitingForReference -> {
                println("scaffoldUiKit: заполните ${root.relativize(result.reference)} и запустите снова.")
                println("Реализация и registry-entry не созданы: это защита kit-first.")
            }

            is UiKitScaffoldResult.Created -> {
                println("scaffoldUiKit: создан скелет (${result.files.size} файл(ов)):")
                result.files.forEach { println("  - ${root.relativize(it)}") }
                println("Замените TODO и выполните :uikit_sandbox:verifyUiKit.")
            }
        }
    }
}
