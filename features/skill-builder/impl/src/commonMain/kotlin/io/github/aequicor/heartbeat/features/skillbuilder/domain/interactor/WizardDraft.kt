package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentInstructions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.InstructionAgent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptTemplates
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.followSourcePrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.versionsOf
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withExecution
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** A sparse edit to one draft. There is no operation for replacing the Experiment record itself. */
internal class WizardDraft(
    private val input: Experiment,
    private val files: List<PromptAttachment>,
    private val transfers: List<Experiment>,
    private val appendingHypotheses: Boolean,
) {

    fun edit(changes: JsonObject): Experiment {
        changes.allowOnly(
            "name", "prompt", "expected", "instructions", "rules", "platform", "limit", "hypothesesPerGeneration",
            "repeats", "criteriaLimit",
            "skipBaseline", "sharedPreparation", "throughHypothesesEnabled", "throughRepeatLimit",
            "conflictPolicy", "transferId",
            "templates", "profiles", "attachments", "hypotheses", "criteria", "breakpoints",
        )
        val fields = input.copy(
            name = changes.textField("name")?.trim() ?: input.name,
            prompt = changes.textField("prompt") ?: input.prompt,
            expected = changes.textField("expected") ?: input.expected,
            instructions = input.instructions.patched(changes.child("instructions")),
            rules = changes.textField("rules") ?: input.rules,
            platform = changes.textField("platform") ?: input.platform,
            templates = changes.child("templates")?.let { instructions(input.prompts, it) }
                ?.takeUnless { it == input.prompts } ?: input.templates,
        ).followSourcePrompt(input.prompt)
        val configured = fields.withRunSettings(changes).withTransfer(changes)
            .withProfiles(changes.child("profiles"))
            .withFiles(changes.child("attachments"))
        val variants = configured.editHypotheses(changes)
        val criteria = configured.editCriteria(changes)
        val rubric = if (criteria == input.rubric.criteria) input.rubric
        else input.rubric.copy(criteria = criteria, version = input.rubric.version + 1)
        val result = configured.copy(hypotheses = variants, rubric = rubric)
            .withBreakpoints(changes.child("breakpoints")?.breakpointEdits().orEmpty())
        val created = variants.isNotEmpty() && variants.none { card -> input.hypotheses.any { it.id == card.id } }
        return if (created) result.withGeneratedHypotheses(variants) else result
    }

    private fun Experiment.withRunSettings(changes: JsonObject): Experiment = copy(
        limit = generationSize(changes),
        repeats = changes.integerField("repeats") ?: repeats,
        criteriaLimit = changes.integerField("criteriaLimit") ?: criteriaLimit,
        skipBaseline = changes.booleanField("skipBaseline") ?: skipBaseline,
        sharedPreparation = changes.booleanField("sharedPreparation") ?: sharedPreparation,
        throughHypothesesEnabled = changes.booleanField("throughHypothesesEnabled") ?: throughHypothesesEnabled,
        throughRepeatLimit = changes.integerField("throughRepeatLimit") ?: throughRepeatLimit,
        conflictPolicy = changes.choice<ConflictPolicy>("conflictPolicy") ?: conflictPolicy,
    ).applyThroughSettings(this)

    private fun Experiment.generationSize(changes: JsonObject): Int {
        val requested = changes.integerField("hypothesesPerGeneration")
        val legacy = changes.integerField("limit") ?: return requested ?: limit
        require(requested == null) { "Количество гипотез за раз указано дважды." }
        // Older agents increased the total when adding a card to a full list.
        val adding = appendingHypotheses || changes.arrayField("hypotheses").orEmpty().any {
            "id" !in it.wizardObject()
        }
        return if (adding && hypotheses.isNotEmpty() && legacy > limit) limit else legacy
    }

    private fun Experiment.withTransfer(changes: JsonObject): Experiment = when (val target = changes["transferId"]) {
        null -> this
        JsonNull -> copy(transferId = null, transferRevision = null)
        else -> {
            val requested = target.wizardString()
            val selected = transfers.singleOrNull { it.id == requested && it.project == project && it.id != id }
            requireNotNull(selected) { "Другая задача недоступна в этом проекте." }
            copy(transferId = selected.id, transferRevision = selected.revision)
        }
    }

    private fun Experiment.withFiles(edit: JsonObject?): Experiment {
        if (edit == null) return this
        edit.allowOnly("prompt", "expected", "hypotheses", "criteria", "preparation", "evaluation")
        val available = (input.attachmentFields().flatMap { it.files } + this@WizardDraft.files).associateBy { it.id }
        fun patch(name: String, previous: Experiment.Details): Experiment.Details {
            val ids = edit.strings(name) ?: return previous
            require(ids.size == ids.distinct().size) { "Вложение указано дважды." }
            return previous.copy(files = ids.map { requireNotNull(available[it]) { "Вложение недоступно." } })
        }
        return withPromptDetails(patch("prompt", promptDetails)).copy(
            expectedDetails = patch("expected", expectedDetails),
            hypothesisDetails = patch("hypotheses", hypothesisDetails),
            criteriaDetails = patch("criteria", criteriaDetails),
            preparationDetails = patch("preparation", preparationDetails),
            evaluatorDetails = patch("evaluation", evaluatorDetails),
        )
    }

    private fun Experiment.editHypotheses(changes: JsonObject): List<Hypothesis> {
        val edits = changes.arrayField("hypotheses") ?: return hypotheses
        val variants = hypotheses.toMutableList()
        val seen = mutableSetOf<String>()
        for (item in edits) {
            val edit = item.wizardObject()
            val key = edit.textField("id")
            val previous = key?.let { id ->
                require(seen.add(id)) { "Одна гипотеза изменена дважды." }
                requireNotNull(hypotheses.singleOrNull { it.id == id }) { "Гипотеза не найдена." }
            }
            if (edit.booleanField("remove") == true) {
                edit.allowOnly("remove", "id")
                require(previous != null && previous.id !in drafts && previous.id !in proposals) {
                    "Выберите гипотезу без незавершённого черновика."
                }
                variants.remove(previous)
            } else {
                val source = edit.integerField("version")?.let { number ->
                    val current = requireNotNull(previous) { "Укажите гипотезу для выбора версии." }
                    requireNotNull(versionsOf(current.id).singleOrNull { it.version == number }) {
                        "Версия гипотезы не найдена."
                    }.copy(selected = current.selected, throughRepeatLimit = current.throughRepeatLimit)
                } ?: previous
                val edited = editVariant(source ?: newHypothesis().copy(generatedByAgent = true), edit)
                if (previous == null) variants.add(edited) else variants[variants.indexOf(previous)] = edited
            }
        }
        return variants
    }

    private fun editVariant(previous: Hypothesis, edit: JsonObject): Hypothesis {
        edit.allowOnly(
            "id", "version", "name", "description", "prompt", "files", "dropFiles", "selected", "throughRepeatLimit",
        )
        fun path(raw: String) = requireNotNull(Hypothesis.filePath(raw)) { "Недопустимый путь к файлу гипотезы." }
        val updates = mutableMapOf<String, String?>()
        for ((raw, value) in edit.child("files").orEmpty()) {
            val name = path(raw)
            require(name !in updates) { "Файл гипотезы указан дважды." }
            updates[name] = value.takeUnless { it == JsonNull }?.wizardString()
        }
        val dropped = edit.strings("dropFiles").orEmpty().map(::path)
        require(dropped.all { it in previous.files && it !in updates }) { "Проверьте список файлов гипотезы." }
        return previous.copy(
            name = edit.textField("name")?.trim() ?: previous.name,
            description = edit.textField("description") ?: previous.description,
            prompt = edit.textField("prompt") ?: previous.prompt,
            selected = edit.booleanField("selected") ?: previous.selected,
            files = previous.files + updates - dropped.toSet(),
            throughRepeatLimit = edit.nullableInt("throughRepeatLimit", previous.throughRepeatLimit),
        )
    }

    private fun Experiment.editCriteria(changes: JsonObject): List<Criterion> {
        val edits = changes.arrayField("criteria") ?: return rubric.criteria
        val criteria = rubric.criteria.toMutableList()
        val seen = mutableSetOf<String>()
        for (item in edits) {
            val edit = item.wizardObject()
            val previous = edit.textField("id")?.let { key ->
                require(seen.add(key)) { "Один критерий изменён дважды." }
                requireNotNull(rubric.criteria.singleOrNull { it.id == key }) { "Критерий не найден." }
            }
            if (edit.booleanField("remove") == true) {
                edit.allowOnly("remove", "id")
                criteria.remove(requireNotNull(previous) { "Для удаления укажите критерий." })
            } else {
                val initial = previous ?: Criterion(title = "", generatedByAgent = true)
                edit.allowOnly("id", "title", "description", "levels", "weight", "gate")
                val updated = initial.copy(
                    title = edit.textField("title").criterionText(initial.title),
                    description = edit.textField("description").criterionText(initial.description),
                    levels = edit.strings("levels")?.mapIndexed { index, text ->
                        text.criterionText(initial.levels.getOrNull(index).orEmpty())
                    } ?: initial.levels,
                    weight = edit.weightField() ?: initial.weight,
                    gate = edit.nullableInt("gate", initial.gate),
                )
                if (previous == null) criteria.add(updated) else criteria[criteria.indexOf(previous)] = updated
            }
        }
        return criteria
    }

    private fun instructions(original: PromptTemplates, edit: JsonObject): PromptTemplates {
        edit.allowOnly("hypotheses", "hypothesesSystem", "criteria", "refinement", "preparation", "evaluation")
        return original.copy(
            hypotheses = edit.textField("hypotheses") ?: original.hypotheses,
            hypothesesSystem = edit.textField("hypothesesSystem") ?: original.hypothesesSystem,
            refinement = edit.textField("refinement") ?: original.refinement,
            criteria = edit.textField("criteria") ?: original.criteria,
            preparation = edit.textField("preparation") ?: original.preparation,
            evaluation = edit.textField("evaluation") ?: original.evaluation,
        )
    }

    private fun Experiment.withProfiles(edits: JsonObject?): Experiment {
        if (edits == null) return this
        edits.allowOnly("assistant", "generation", "criteria", "preparation", "execution", "assessment")
        // Pin previously inherited roles when a parent changes. Avoid silently giving the evaluator new permissions.
        val execution = edits.child("execution")?.let { executionProfile.patch(it) } ?: executionProfile
        val configured = if (execution == executionProfile) this else withExecution(execution)
        val generation = edits.child("generation")?.let { generationProfile.patch(it) } ?: generationProfile
        val changed = generation != generationProfile
        fun role(name: String, current: EngineProfile, stored: EngineProfile?, pin: Boolean): EngineProfile? {
            val next = edits.child(name)?.let { current.patch(it, assistant = name == "assistant") } ?: current
            return if (pin || current != next) next else stored
        }
        return configured.copy(
            assistant = role("assistant", assistantProfile, assistant, changed),
            generation = if (changed) generation else configured.generation,
            preparation = role("preparation", preparationProfile, preparation, changed),
            criteriaAgent = role("criteria", criteriaProfile, criteriaAgent, changed),
            assessment = role("assessment", assessmentProfile, assessment, execution != executionProfile),
        )
    }

    private fun EngineProfile.patch(edit: JsonObject, assistant: Boolean = false): EngineProfile {
        edit.allowOnly("engine", "model", "effort", "mode", "options", "subagentEffort")
        require(assistant || "subagentEffort" !in edit) { "Усилие субагентов доступно только в профиле assistant." }
        val target = edit.textField("engine") ?: engine
        val original = if (target == engine) this else EngineProfile(target)
        val selected = edit.textField("model") ?: original.model
        val defaults = if (selected == original.model) original else original.copy(
            model = selected, effort = "", subagentEffort = "", options = mapOf(),
        )
        return defaults.copy(
            effort = edit.textField("effort") ?: defaults.effort,
            subagentEffort = edit.textField("subagentEffort") ?: defaults.subagentEffort,
            mode = edit.textField("mode") ?: defaults.mode,
            options = edit.child("options")?.mapValues { it.value.wizardString() } ?: defaults.options,
        )
    }
}

/** A sparse edit by agent: the agents the reply omits keep their instructions. */
// Echoing an existing field must not turn its surrounding whitespace into a rubric change.
private fun String?.criterionText(previous: String): String =
    if (this == null || this == previous) previous else trim()

private fun AgentInstructions.patched(edit: JsonObject?): AgentInstructions {
    if (edit == null) return this
    edit.allowOnly(InstructionAgent.entries.map(InstructionAgent::key))
    return InstructionAgent.entries.fold(this) { current, agent ->
        edit.textField(agent.key)?.let { current.with(agent, it) } ?: current
    }
}

internal fun Experiment.attachmentFields(): List<Experiment.Details> = listOf(
    promptDetails, expectedDetails, hypothesisDetails, criteriaDetails, preparationDetails, evaluatorDetails,
)
