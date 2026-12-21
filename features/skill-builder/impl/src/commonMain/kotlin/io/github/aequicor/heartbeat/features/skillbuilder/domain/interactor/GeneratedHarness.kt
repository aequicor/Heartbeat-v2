package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

private const val ProjectRules = "AGENTS.md"
private const val MaxReferencePreview = 64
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
private val CodeFence = Regex("""[ \t]*(?:(?:[-+*]|\d+[.)])[ \t]+)?(\x60{3,}|~{3,})(.*)""")

/** Checks machine-authored additions while preserving the project's existing instructions. */
internal class GeneratedHarness(
    input: Experiment,
    private val validateSkill: (path: String, content: String) -> Unit,
) {

    private val originalPrompt = input.prompt
    private val attachments = buildSet {
        // An example copied into a trial directory is still not a durable dependency.
        addAll(ExampleMedia.findAll(input.prompt).map { it.value })
        addAll(ExampleMedia.findAll(input.expected).map { it.value })
        addAll(ExampleMedia.findAll(input.examples).map { it.value })
        addAll(input.attachments.keys)
        addAll(input.promptDetails.attachments.keys)
        addAll(input.promptDetails.files.map { it.name })
        addAll(input.expectedDetails.attachments.keys)
        addAll(input.expectedDetails.files.map { it.name })
        addAll(input.hypothesisDetails.attachments.keys)
        addAll(input.hypothesisDetails.files.map { it.name })
        addAll(input.criteriaDetails.attachments.keys)
        addAll(input.criteriaDetails.files.map { it.name })
        addAll(input.executorDetails.attachments.keys)
        addAll(input.executorDetails.files.map { it.name })
        addAll(input.evaluatorDetails.attachments.keys)
        addAll(input.evaluatorDetails.files.map { it.name })
        input.hypotheses.forEach {
            addAll(it.attachments.keys)
            addAll(it.images.keys)
            addAll(it.fileAttachments.map { attachment -> attachment.name })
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
        val files = variant.files.mapValues { (path, proposed) ->
            require(!proposed.isNullOrBlank()) { "Агент предложил удалить или очистить $path. Доработайте гипотезу." }
            if (path != ProjectRules && !path.endsWith("/SKILL.md")) {
                checkMaterials(path, proposed, available, variant.files.keys)
                return@mapValues proposed
            }
            val original = before[path].orEmpty()
            val delta = proposed.afterOriginal(original)
            val addition = (delta ?: proposed).trim()
            require(addition.isNotBlank()) { "В $path нет нового правила. Доработайте гипотезу." }
            require(path == ProjectRules || original.isBlank() || delta != null) {
                "Агент предложил перезаписать $path. Сохраните прежние инструкции или выберите новое имя навыка."
            }
            checkMaterials(path, addition, available, variant.files.keys)
            if (path == ProjectRules || original.isNotBlank()) appendRules(original, addition) else proposed
        }
        checkSkills(files, before)
        return variant.copy(files = files)
    }

    /** An old generated file must still be valid when reopened, but never rewrite saved evidence. */
    fun checkSaved(variant: Hypothesis, before: Map<String, String?>, available: Set<String>) {
        val bundled = variant.files.filterValues { !it.isNullOrBlank() }.keys
        variant.files.forEach { (path, content) ->
            if (content == null || content == before[path]) return@forEach
            val addition = (content.afterOriginal(before[path].orEmpty()) ?: content).trim()
            checkMaterials(path, addition, available, bundled)
        }
        checkSkills(variant.files, before)
    }

    private fun checkSkills(files: Map<String, String?>, before: Map<String, String?>) {
        for ((path, text) in files) {
            if (!path.endsWith("/SKILL.md") || text == null || text == before[path]) continue
            validateSkill(path, text)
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
                "В $path есть недоступная ссылка «${file.take(MaxReferencePreview)}». " +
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

/** Ignore fenced examples when checking for unfinished instructions. */
internal fun Sequence<String>.outsideCodeFences(): Sequence<String> = sequence {
    var fence: String? = null
    for (line in this@outsideCodeFences) {
        val match = CodeFence.matchEntire(line)
        if (match != null) {
            val (marker, rest) = match.destructured
            if (fence == null) fence = marker
            else if (marker.startsWith(fence) && rest.isBlank()) fence = null
        } else if (fence == null) {
            yield(line)
        }
    }
}
