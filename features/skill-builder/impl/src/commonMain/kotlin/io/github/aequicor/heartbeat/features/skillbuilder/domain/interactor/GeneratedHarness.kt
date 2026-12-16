package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptTemplates

private const val ProjectRules = "AGENTS.md"
private val TemporaryMaterial = Regex(
    """(?:\b(?:https?://|file:|data:image/)|\.attachment-|(?:^|[\s(\x60])(?:/|[a-z]:[\\/])\S)""",
    RegexOption.IGNORE_CASE,
)
private val LocalReference = Regex(
    """(?:^|[^\p{L}\p{N}_./-])([\p{L}\p{N}_./-]+\.""" +
        """(?:md|txt|json|ya?ml|csv|xml|kt|kts|py|sh|tsx?|jsx?|jpe?g|png|webp|gif|heic|bmp|pdf|mov|mp4)\b)""",
    RegexOption.IGNORE_CASE,
)
private val ExampleMedia = Regex(
    """[^\s/\x60"'()\[\]<>«»]+\.(?:jpe?g|png|webp|gif|heic|bmp|pdf|mov|mp4)\b""",
    RegexOption.IGNORE_CASE,
)
private val MarkdownDestination = Regex("""\]\(\s*<?([^ )>\r\n]+)""")
private val SkillName = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
private const val MaxSkillName = 64

/** Applies only to machine-authored changes. The original project text is never part of the budget. */
internal class GeneratedHarness(input: Experiment) {

    private val originalPrompt = input.prompt
    private val attachments = buildSet {
        // An example copied into a trial directory is still not a durable dependency.
        addAll(ExampleMedia.findAll(input.prompt).map { it.value })
        addAll(ExampleMedia.findAll(input.expected).map { it.value })
        addAll(ExampleMedia.findAll(input.examples).map { it.value })
        addAll(input.attachments.keys)
        addAll(input.promptDetails.attachments.keys)
        addAll(input.expectedDetails.attachments.keys)
        addAll(input.hypothesisDetails.attachments.keys)
        addAll(input.criteriaDetails.attachments.keys)
        addAll(input.executorDetails.attachments.keys)
        addAll(input.evaluatorDetails.attachments.keys)
        input.hypotheses.forEach {
            addAll(it.attachments.keys)
            addAll(it.images.keys)
            addAll(ExampleMedia.findAll(it.draft.orEmpty()).map { match -> match.value })
        }
    }.filter(String::isNotBlank)

    /** A project file may be much larger than the proposal and can contain unrelated project-specific guidance. */
    fun forRefinement(variant: Hypothesis, original: String): Hypothesis {
        val addition = variant.files[ProjectRules]?.afterOriginal(original)?.trim() ?: return variant
        return variant.copy(files = variant.files + (ProjectRules to addition))
    }

    fun prepare(variant: Hypothesis, before: Map<String, String?>, available: Set<String>): Hypothesis {
        require(variant.files.isNotEmpty() || variant.prompt.isNotBlank() && variant.prompt != originalPrompt) {
            "Агент не изменил ни промпт, ни инструкции. Повторите генерацию."
        }
        val proposedFiles = splitLongRule(variant.files, before, available)
        val files = proposedFiles.mapValues { (path, proposed) ->
            require(!proposed.isNullOrBlank()) { "Агент предложил удалить или очистить $path. Доработайте гипотезу." }
            val original = before[path].orEmpty()
            val delta = proposed.afterOriginal(original)
            val addition = (delta ?: proposed).trim()
            require(addition.isNotBlank()) { "В $path нет нового правила. Доработайте гипотезу." }
            when {
                path == ProjectRules -> checkSize(addition)
                original.isBlank() -> checkSkill(path, proposed)
                else -> require(delta != null) {
                    "Агент предложил перезаписать $path. Сохраните прежние инструкции или выберите новое имя навыка."
                }
            }
            checkMaterials(path, addition, available, proposedFiles.keys)
            if (path == ProjectRules || original.isNotBlank()) appendRules(original, addition) else proposed
        }
        return variant.copy(files = files)
    }

    /** An old generated file must still be valid when reopened, but never rewrite saved evidence. */
    fun checkSaved(variant: Hypothesis, before: Map<String, String?>, available: Set<String>) {
        val bundled = variant.files.filterValues { !it.isNullOrBlank() }.keys
        variant.files.forEach { (path, content) ->
            if (content == null || content == before[path]) return@forEach
            val addition = (content.afterOriginal(before[path].orEmpty()) ?: content).trim()
            checkMaterials(path, addition, available, bundled)
            if (path == ProjectRules) checkSize(addition)
        }
    }

    /** Keep the complete generated procedure in the proposal. Never split saved or user-authored files. */
    private fun splitLongRule(
        files: Map<String, String?>,
        before: Map<String, String?>,
        available: Set<String>,
    ): Map<String, String?> {
        val rules = files[ProjectRules].orEmpty()
        val addition = (rules.afterOriginal(before[ProjectRules].orEmpty()) ?: rules).trim()
        if (fits(addition)) return files
        checkMaterials(ProjectRules, addition, available, files.keys)
        val occupied = (available.asSequence() + files.keys + before.keys)
            .filter { it.startsWith("skills/", ignoreCase = true) }
            .mapTo(mutableSetOf()) { it.substringAfter('/').substringBefore('/').lowercase() }
        val name = generateSequence(1) { it + 1 }.map { if (it == 1) "agent-guidance" else "agent-guidance-$it" }
            .first { it !in occupied }
        val path = "skills/$name/SKILL.md"
        val skill = "---\nname: $name\ndescription: Правила проекта для выполнения задач агента\n---\n\n$addition"
        return files + mapOf(
            ProjectRules to "Перед работой прочитай [правила проекта]($path). Пути в них указаны от корня проекта.",
            path to skill,
        )
    }

    private fun fits(addition: String): Boolean =
        addition.length <= PromptTemplates.MaxAgentCharacters &&
            addition.lineSequence().count(String::isNotBlank) <= PromptTemplates.MaxAgentLines

    private fun checkSize(addition: String) {
        require(fits(addition)) {
            "Сократите добавку в AGENTS.md до ${PromptTemplates.MaxAgentLines} непустых строк " +
                "и ${PromptTemplates.MaxAgentCharacters} символов. Подробную процедуру вынесите в SKILL.md."
        }
    }

    /** A shared prefix of the first line does not mean the model echoed the original file. */
    private fun String.afterOriginal(original: String): String? {
        val prefix = original.trimEnd().replace("\r\n", "\n")
        val text = replace("\r\n", "\n")
        if (prefix.isEmpty() || !text.startsWith(prefix)) return null
        val rest = text.drop(prefix.length).trimStart(' ', '\t')
        return rest.takeIf { it.isBlank() || it.startsWith('\n') || it.startsWith('\r') }
    }

    private fun checkSkill(path: String, proposed: String) {
        val name = path.substringAfter('/').substringBefore('/')
        require(name.length <= MaxSkillName && SkillName.matches(name)) {
            "Имя нового навыка должно состоять из строчных букв, цифр и одиночных дефисов."
        }
        val lines = proposed.lines()
        val metadata = lines.drop(1).takeWhile { it.trimEnd() != "---" }
        val fields = metadata.associate { it.substringBefore(':') to it.substringAfter(':', "").trim().trim('"', '\'') }
        require(lines.first().trimEnd() == "---" && lines.drop(metadata.size + 2).any(String::isNotBlank) &&
            fields["name"] == name && !fields["description"].isNullOrBlank()
        ) { "В $path нужны YAML-заголовок с name по имени каталога, description и текст инструкции." }
    }

    private fun checkMaterials(path: String, text: String, available: Set<String>, bundled: Set<String>) {
        require(!TemporaryMaterial.containsMatchIn(text) && attachments.none { text.mentions(it) }) {
            "В $path есть ссылка на материалы примера или внешние данные. Доработайте гипотезу без этих ссылок."
        }
        val references = LocalReference.findAll(text).map { it.groupValues[1] } +
            MarkdownDestination.findAll(text).map { it.groupValues[1] }
        for (reference in references) {
            val file = reference.substringBefore('#').removePrefix("./")
            val relative = path.substringBeforeLast('/', "").let { if (it.isEmpty()) file else "$it/$file" }
            require(file.isBlank() || file in bundled || file in available ||
                relative in bundled || relative in available
            ) {
                "В $path есть недоступная ссылка «${file.take(MaxSkillName)}». " +
                    "Используйте файлы проекта или добавьте навык в гипотезу."
            }
        }
    }

    private fun String.mentions(name: String): Boolean {
        var start = indexOf(name, ignoreCase = true)
        while (start >= 0) {
            val left = getOrNull(start - 1)
            val right = getOrNull(start + name.length)
            if (left?.isLetterOrDigit() != true && right?.isLetterOrDigit() != true) return true
            start = indexOf(name, start + 1, ignoreCase = true)
        }
        return false
    }

    private fun appendRules(original: String, addition: String): String {
        if (original.isEmpty()) return addition
        val newline = if ("\r\n" in original) "\r\n" else "\n"
        val separator = when {
            original.endsWith(newline + newline) -> ""
            original.endsWith(newline) -> newline
            else -> newline + newline
        }
        return original + separator + addition.lines().joinToString(newline)
    }
}
