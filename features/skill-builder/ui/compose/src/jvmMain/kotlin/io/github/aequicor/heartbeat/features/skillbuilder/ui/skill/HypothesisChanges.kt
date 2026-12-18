package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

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
