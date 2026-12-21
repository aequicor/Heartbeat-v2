package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

private const val ProjectRules = "AGENTS.md"
private val CodeFence = Regex("""[ \t]*(?:(?:[-+*]|\d+[.)])[ \t]+)?(\x60{3,}|~{3,})(.*)""")

/** Checks machine-authored additions while preserving the project's existing instructions. */
internal class GeneratedHarness(
    input: Experiment,
    private val validateSkill: (path: String, content: String) -> Unit,
) {

    private val originalPrompt = input.prompt

    /** A project file may be much larger than the proposal and can contain unrelated project-specific guidance. */
    fun forRefinement(variant: Hypothesis, original: String): Hypothesis {
        val addition = variant.files[ProjectRules]?.afterOriginal(original)?.trim() ?: return variant
        return variant.copy(files = variant.files + (ProjectRules to addition))
    }

    fun prepare(variant: Hypothesis, before: Map<String, String?>): Hypothesis {
        require(variant.files.isNotEmpty() || variant.prompt.isNotBlank() && variant.prompt != originalPrompt) {
            "Агент не изменил ни промпт, ни инструкции. Повторите генерацию."
        }
        val files = variant.files.mapValues { (path, proposed) ->
            require(!proposed.isNullOrBlank()) { "Агент предложил удалить или очистить $path. Доработайте гипотезу." }
            if (path != ProjectRules && !path.endsWith("/SKILL.md")) return@mapValues proposed
            val original = before[path].orEmpty()
            val delta = proposed.afterOriginal(original)
            val addition = (delta ?: proposed).trim()
            require(addition.isNotBlank()) { "В $path нет нового правила. Доработайте гипотезу." }
            require(path == ProjectRules || original.isBlank() || delta != null) {
                "Агент предложил перезаписать $path. Сохраните прежние инструкции или выберите новое имя навыка."
            }
            if (path == ProjectRules || original.isNotBlank()) appendRules(original, addition) else proposed
        }
        checkSkills(files, before)
        return variant.copy(files = files)
    }

    /** An old generated file must still be valid when reopened, but never rewrite saved evidence. */
    fun checkSaved(variant: Hypothesis, before: Map<String, String?>) {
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
