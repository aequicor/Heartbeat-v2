package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

/** Unknown baselines must stay reviewable. A known missing file differs from an empty file. */
internal class HypothesisChanges(
    hypothesis: Hypothesis,
    before: Map<String, String?>,
    original: String = hypothesis.prompt,
) {

    val files = hypothesis.files.filter { (path, content) -> path !in before || before[path] != content }
    val prompt = hypothesis.prompt.takeIf { it != original }
    val originalPrompt = original
    val count = files.size + if (prompt != null) 1 else 0
}
