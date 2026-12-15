package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

/** Unknown baselines must stay reviewable. A known missing file differs from an empty file. */
internal class HypothesisChanges(
    hypothesis: Hypothesis,
    before: Map<String, String?>,
) {

    val files = hypothesis.files.filter { (path, content) -> path !in before || before[path] != content }
    val count = files.size
}
