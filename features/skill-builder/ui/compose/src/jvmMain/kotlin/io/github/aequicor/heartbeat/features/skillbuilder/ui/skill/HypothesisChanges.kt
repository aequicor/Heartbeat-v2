package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

/** Unknown baselines must stay reviewable. A known missing file differs from an empty file. */
internal class HypothesisChanges(
    hypothesis: Hypothesis,
    before: Map<String, String?>,
    original: String = hypothesis.prompt,
    previousDescription: String = hypothesis.description,
    previousName: String = hypothesis.name,
) {

    val files = hypothesis.files.filter { (path, content) -> path !in before || before[path] != content }
    val prompt = hypothesis.prompt.takeIf { it != original }
    val originalPrompt = original
    val description = hypothesis.description.takeIf { it != previousDescription }
    val originalDescription = previousDescription
    val name = hypothesis.name.takeIf { it != previousName }
    val originalName = previousName
    val count = files.size + listOfNotNull(prompt, description, name).size
}

internal fun Hypothesis.hasEditedFields(other: Hypothesis): Boolean =
    name != other.name || prompt != other.prompt || description != other.description || files != other.files

internal fun Experiment.canConfirmDraft(
    draft: Hypothesis,
    confirmed: Hypothesis?,
    reviewing: Boolean,
    changed: Boolean,
    reviewed: Hypothesis? = null,
): Boolean {
    val valid = draft.name.isNotBlank() && draft.prompt.isNotBlank() && draft.id !in proposals
    val unchanged = reviewed != null && !draft.changesExecution(reviewed)
    if (!valid || unchanged) return false
    return if (reviewing) {
        drafts[draft.id] == draft && draft.draft.isNullOrBlank() && draft.copy(draft = null) != confirmed
    } else confirmed == null || changed || confirmed.hasEditedFields(draft)
}
