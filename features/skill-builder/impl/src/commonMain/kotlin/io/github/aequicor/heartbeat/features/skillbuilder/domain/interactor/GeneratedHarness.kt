package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

private const val ProjectRules = "AGENTS.md"

/** Checks machine-authored additions while preserving the project's existing instructions. */
internal class GeneratedHarness(private val input: Experiment) {

    /** A project file may be much larger than the proposal and can contain unrelated project-specific guidance. */
    fun forRefinement(variant: Hypothesis, original: String): Hypothesis {
        val addition = variant.files[ProjectRules]?.afterOriginal(original)?.trim() ?: return variant
        return variant.copy(files = variant.files + (ProjectRules to addition))
    }

    fun prepare(variant: Hypothesis, before: Map<String, String?>): Hypothesis {
        val files = variant.files.mapValues { (path, proposed) ->
            val original = before[path].orEmpty()
            if (path == "SKILL.md" || path.endsWith("/SKILL.md")) {
                require(proposed != null && (original.isBlank() || proposed.afterOriginal(original) != null)) {
                    "Агент предложил перезаписать $path. Сохраните прежние инструкции или выберите новое имя навыка."
                }
                return@mapValues proposed
            }
            require(!proposed.isNullOrBlank()) { "Агент предложил удалить или очистить $path. Доработайте гипотезу." }
            if (path != ProjectRules) return@mapValues proposed
            val addition = (proposed.afterOriginal(original) ?: proposed).trim()
            require(addition.isNotBlank()) { "В $path нет нового правила. Доработайте гипотезу." }
            appendRules(original, addition)
        }
        val prepared = variant.copy(files = files)
        // Refinements retain the selected parent's id. Only a new card starts from the experiment prompt.
        val parent = input.hypotheses.singleOrNull { it.id == variant.id }
        val changedPrompt = prepared.prompt.isNotBlank() && prepared.prompt != (parent?.prompt ?: input.prompt)
        val original = before[ProjectRules].orEmpty()
        val changedFiles = forRefinement(prepared, original).files != parent?.let {
            forRefinement(it, original).files
        }.orEmpty()
        require(changedPrompt || changedFiles) {
            "Агент не изменил ни промпт, ни инструкции. Повторите генерацию."
        }
        return prepared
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
