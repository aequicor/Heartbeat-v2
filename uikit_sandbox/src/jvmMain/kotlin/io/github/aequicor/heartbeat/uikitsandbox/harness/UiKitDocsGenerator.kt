package io.github.aequicor.heartbeat.uikitsandbox.harness

import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitEntry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistry
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitSectionSpec
import java.nio.file.Files
import java.nio.file.Path

/**
 * Generates one docs page per registry entry. Fact rows (id, status, source, files, tests) come from
 * the registry; the prose lives in the same record, so the catalog and the Markdown cannot drift.
 */
object UiKitDocsGenerator {

    fun markdown(registry: UiKitRegistry, entry: UiKitEntry): String = buildString {
        appendLine("# ${entry.title}")
        appendLine()
        appendLine(
            "> Маршрут: `${entry.route}` · Раздел: [${entry.section.title}](README.md) · " +
                "Статус: **${entry.status.label}** · Обновлено: `${registry.updatedAt}`",
        )
        appendLine()
        appendLine(entry.summary)
        appendLine()
        appendLine(
            "<!-- Сгенерировано из registry/uikit.yaml задачей :uikit_sandbox:generateUiKitDocs. " +
                "Не редактируйте вручную. -->",
        )
        appendLine()

        appendList("Когда использовать", entry.whenToUse)
        appendList("Когда не использовать", entry.whenNotToUse)

        appendLine("## Анатомия и ключевые метрики")
        appendLine()
        appendLine("**Анатомия**")
        appendLine()
        entry.anatomy.forEach { appendLine("- $it") }
        appendLine()
        appendLine("**Метрики**")
        appendLine()
        entry.metrics.forEach { appendLine("- $it") }
        appendLine()

        appendLine("## Live preview")
        appendLine()
        appendLine("- Приложение: `./gradlew :uikit_sandbox:runUiKitSandbox` — маршрут `${entry.route}`.")
        appendLine(
            "- Состояния и контактный лист: `./gradlew :uikit_sandbox:captureUiKit -Puikit.id=${entry.id}`.",
        )
        appendLine("- Артефакты: `uikit_sandbox/build/uikit-capture/` (PNG + `index.html`).")
        appendLine("- В приложении live preview переключается вместе с состояниями на этой странице.")
        appendLine()

        appendLine("## Варианты и состояния")
        appendLine()
        appendLine(
            entry.states.joinToString(", ") { state ->
                if (state == entry.defaultState) "`$state` (по умолчанию)" else "`$state`"
            },
        )
        appendLine()

        appendLine("## API / параметры")
        appendLine()
        appendLine("| Сигнатура | Описание |")
        appendLine("| --- | --- |")
        entry.api.forEach { item ->
            appendLine("| `${cell(item.signature)}` | ${cell(item.description)} |")
        }
        appendLine()
        appendLine("### Начальные параметры")
        appendLine()
        appendLine("| Параметр | Тип | Значение |")
        appendLine("| --- | --- | --- |")
        entry.initialParams.forEach { (name, value) ->
            appendLine("| `${cell(name)}` | `${value.type}` | `${cell(value.display)}` |")
        }
        appendLine()

        appendLine("## Примеры кода")
        appendLine()
        entry.examples.forEach { example ->
            appendLine("### ${example.title}")
            appendLine()
            appendLine("```kotlin")
            appendLine(example.code.trimEnd())
            appendLine("```")
            appendLine()
        }

        appendLine("## Клавиатура и accessibility")
        appendLine()
        appendLine("**Клавиатура**")
        appendLine()
        entry.keyboard.forEach { appendLine("- $it") }
        appendLine()
        appendLine("**Accessibility**")
        appendLine()
        entry.accessibility.forEach { appendLine("- $it") }
        appendLine()

        appendList("Motion", entry.motion)
        appendList("Desktop-особенности", entry.desktop)

        appendLine("## Источник, лицензия и статус")
        appendLine()
        appendLine("| Поле | Значение |")
        appendLine("| --- | --- |")
        appendLine("| id | `${entry.id}` |")
        appendLine("| section | `${entry.section.id}` |")
        appendLine("| status | `${entry.status.id}` |")
        appendLine("| source | ${cell(entry.source.name)} |")
        appendLine("| url | ${cell(entry.source.url)} |")
        appendLine("| license | ${cell(entry.source.license)} |")
        appendLine("| accessed_at | `${entry.source.accessedAt}` |")
        appendLine("| files | ${entry.files.joinToString { "`${cell(it)}`" }} |")
        appendLine("| tests | ${entry.tests.joinToString { "`${cell(it)}`" }} |")
        appendLine("| reference | `references/${entry.id}.md` |")
        appendLine()

        appendList("Известные отклонения", entry.deviations)

        appendLine("## Changelog")
        appendLine()
        appendLine("| Дата | Изменение |")
        appendLine("| --- | --- |")
        entry.changelog.forEach { change ->
            appendLine("| `${change.date}` | ${cell(change.note)} |")
        }
        appendLine()
    }

    fun writeAll(repoRoot: Path): List<Path> {
        val registryPath = UiKitFiles.registry(repoRoot)
        val registry = io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitRegistryLoader
            .loadFromFile(registryPath, UiKitFiles.snippets(repoRoot))
        val written = registry.entries.map { entry -> write(repoRoot, registry, entry) }.toMutableList()
        written += writeIndexes(repoRoot, registry)
        return written
    }

    fun write(repoRoot: Path, registry: UiKitRegistry, entry: UiKitEntry): Path {
        val file = UiKitFiles.docs(repoRoot).resolve(entry.section.docsDirectory).resolve("${entry.id}.md")
        Files.createDirectories(file.parent)
        Files.writeString(file, markdown(registry, entry))
        return file
    }

    fun indexMarkdown(registry: UiKitRegistry): String = buildString {
        appendLine("# Aurora UI kit — docs")
        appendLine()
        appendLine(
            "Каталог и эти страницы генерируются из `uikit_sandbox/registry/uikit.yaml` " +
                "(`:uikit_sandbox:generateUiKitDocs`). Обновлено: `${registry.updatedAt}`.",
        )
        appendLine()
        registry.sections.forEach { section ->
            val entries = registry.entriesIn(section.section)
            appendLine("## ${section.title} (${entries.size})")
            appendLine()
            appendLine(section.description)
            appendLine()
            entries.forEach { entry ->
                appendLine("- [${entry.title}](${section.section.docsDirectory}/${entry.id}.md) — `${entry.route}`")
            }
            appendLine()
        }
    }

    fun sectionIndexMarkdown(registry: UiKitRegistry, section: UiKitSectionSpec): String = buildString {
        val entries = registry.entriesIn(section.section)
        appendLine("# ${section.title}")
        appendLine()
        appendLine(section.description)
        appendLine()
        appendLine("Элементов: ${entries.size}. Полный каталог: [docs](../README.md).")
        appendLine()
        entries.forEach { entry ->
            appendLine("## [${entry.title}](${entry.id}.md)")
            appendLine()
            appendLine("${entry.summary} Статус: `${entry.status.id}`.")
            appendLine()
        }
    }

    private fun writeIndexes(repoRoot: Path, registry: UiKitRegistry): List<Path> {
        val docs = UiKitFiles.docs(repoRoot)
        Files.createDirectories(docs)
        val root = docs.resolve("README.md")
        Files.writeString(root, indexMarkdown(registry))
        val sections = registry.sections.map { section ->
            val file = docs.resolve(section.section.docsDirectory).resolve("README.md")
            Files.createDirectories(file.parent)
            Files.writeString(file, sectionIndexMarkdown(registry, section))
            file
        }
        return listOf(root) + sections
    }

    private fun StringBuilder.appendList(title: String, items: List<String>) {
        appendLine("## $title")
        appendLine()
        items.forEach { appendLine("- $it") }
        appendLine()
    }

    private fun cell(value: String): String = value.replace("|", "\\|").replace("\n", " ")
}
