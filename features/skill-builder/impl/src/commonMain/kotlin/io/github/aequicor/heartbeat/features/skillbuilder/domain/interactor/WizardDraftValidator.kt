package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.freezeTransfer
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets

private const val MaxWizardCount = 10

/** Side-effect-free checks shared by model replies and the review editor. */
internal object WizardDraftValidator {

    fun validate(
        base: Experiment,
        draft: Experiment,
        files: List<PromptAttachment>,
        transfers: List<Experiment>,
    ): Experiment {
        require(base.id == draft.id && base.project == draft.project && base.revision == draft.revision) {
            "Предложение относится к другому эксперименту или версии."
        }
        require(draft.name.isNotBlank()) { "Укажите название эксперимента." }
        require(draft.limit in 1..MaxWizardCount && draft.repeats in 1..MaxWizardCount) {
            "Количество гипотез за раз и число повторов должны быть от 1 до $MaxWizardCount."
        }
        require(draft.criteriaLimit in 1..Experiment.MaxCriteria) { "Проверьте лимит критериев." }
        require(draft.throughRepeatLimit in 1..Hypothesis.MaxThroughRepeatLimit) {
            "Проверьте лимит сквозных повторов."
        }
        val newTask = draft.transferId != base.transferId || draft.transferRevision != base.transferRevision
        if (draft.transferId != null && (transfers.isNotEmpty() || newTask)) {
            draft.freezeTransfer(transfers)
        }
        checkAttachments(base, draft, files)
        checkProfiles(base, draft)
        checkCriteria(base, draft)
        checkHypotheses(base, draft)
        val checked = if (draft.resetsChecks(base)) draft.copy(taskChecks = listOf()) else draft
        return ExperimentInteractor().validate(checked.checkedBreakpoints(base)).getOrThrow()
    }

    private fun Experiment.resetsChecks(base: Experiment): Boolean =
        prompt != base.prompt || expected != base.expected || instructions != base.instructions ||
            prompts.criteria != base.prompts.criteria || criteriaDetails != base.criteriaDetails ||
            promptDetails != base.promptDetails || expectedDetails != base.expectedDetails

    private fun checkAttachments(base: Experiment, draft: Experiment, files: List<PromptAttachment>) {
        val allowed = (base.attachmentFields().flatMap { it.files } + files).toSet()
        for (field in draft.attachmentFields()) {
            require(field.files.all { it in allowed } && field.files.distinctBy { it.id }.size == field.files.size) {
                "Вложение недоступно для этого предложения."
            }
        }
    }

    private fun checkProfiles(base: Experiment, draft: Experiment) {
        val pairs = listOf(
            base.assistantProfile to draft.assistantProfile,
            base.generationProfile to draft.generationProfile,
            base.criteriaProfile to draft.criteriaProfile,
            base.preparationProfile to draft.preparationProfile,
            base.executionProfile to draft.executionProfile,
            base.assessmentProfile to draft.assessmentProfile,
        )
        for ((old, profile) in pairs) {
            if (profile != old) checkProfile(profile)
        }
        if (base.executionProfile != draft.executionProfile || base.writeInProject != draft.writeInProject) {
            require(draft.executionProfile.requiresGuard == draft.writeInProject) {
                "Режим доступа исполнителя не соответствует его профилю."
            }
        }
    }

    private fun checkProfile(profile: EngineProfile) {
        require(profile.engine.isNotBlank()) { "Для параметров агента выберите движок." }
        val values = listOf(profile.engine, profile.mode, profile.model, profile.effort, profile.subagentEffort) +
            profile.options.keys
        require(values.none { value -> value.any(Char::isISOControl) } && profile.options.keys.none(String::isBlank)) {
            "Недопустимые параметры агента."
        }
        require(profile.options.values.none(::containsSecrets)) { "В параметрах обнаружены секретные данные." }
    }

    private fun checkCriteria(base: Experiment, draft: Experiment) {
        val criteria = draft.rubric.criteria
        val known = base.rubric.criteria.associateBy { it.id }
        require(criteria.size <= maxOf(known.size, draft.criteriaLimit)) {
            "Увеличьте лимит критериев или уберите лишние критерии."
        }
        require(criteria.distinctBy { it.id }.size == criteria.size) { "Критерий указан дважды." }
        require(criteria.map { it.title.trim().lowercase() }.distinct().size == criteria.size) {
            "Названия критериев должны различаться."
        }
        for (criterion in criteria) {
            if (known[criterion.id] == criterion) continue
            require(criterion.id.isNotBlank() && criterion.title.isNotBlank()) { "Проверьте название критерия." }
            require(criterion.levels.size in Criterion.MinLevels..Criterion.MaxLevels &&
                criterion.levels.none(String::isBlank)
            ) { "Опишите каждый из 3–6 уровней критерия." }
            require(Criterion.isValidWeight(criterion.weight)) { "Вес критерия должен быть от 0,25 до 4 с шагом 0,25." }
            require(criterion.gate == null || criterion.gate in 2..criterion.levels.size) {
                "Проверьте минимальный уровень допуска."
            }
        }
    }

    private fun checkHypotheses(base: Experiment, draft: Experiment) {
        val variants = draft.hypotheses
        val previous = base.hypotheses.associateBy { it.id }
        val removed = previous.keys - variants.map { it.id }.toSet()
        require(removed.none { it in base.drafts || it in base.proposals }) {
            "Перед удалением гипотезы завершите работу с её черновиком."
        }
        require(variants.distinctBy { it.id }.size == variants.size) { "Гипотеза указана дважды." }
        for (variant in variants) {
            val old = previous[variant.id]
            if (old == variant) continue
            require(variant.id.isNotBlank() && variant.name.isNotBlank() && variant.prompt.isNotBlank()) {
                "Укажите название и промпт гипотезы."
            }
            val limit = variant.throughRepeatLimit
            require(limit == null || limit in 1..Hypothesis.MaxThroughRepeatLimit) {
                "Проверьте лимит сквозных повторов гипотезы."
            }
            require(variant.files.values.filterNotNull().none(::containsSecrets)) {
                "В инструкциях обнаружены секретные данные."
            }
            if (old == null) {
                require(variant.files.isNotEmpty() || variant.prompt != draft.prompt) {
                    "Новая гипотеза должна менять промпт или инструкции."
                }
            }
        }
    }
}
