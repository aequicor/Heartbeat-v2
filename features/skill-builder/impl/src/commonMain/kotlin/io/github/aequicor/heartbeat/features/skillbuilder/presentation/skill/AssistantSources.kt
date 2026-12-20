package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantReport

/**
 * The master rotates the active series, including the SQL rows for its results. Capture what
 * the report dialog needs while the result is still available. No file paths, logs or sessions.
 */
internal class AssistantSources(private val experimentId: String) {

    private val captured = linkedMapOf<String, AssistantReport>()

    val reports: Map<String, AssistantReport> get() = captured.toMap()

    fun read(target: String?, run: ExecutionSnapshot?, trial: ExecutionSnapshot?) {
        val key = target?.substringBefore('@') ?: return
        when (key) {
            "report" -> capture(run)
            "trial" -> capture(trial)
            else -> {
                capture(run, setOf(key))
                capture(trial, setOf(key))
            }
        }
    }

    fun capture(run: ExecutionSnapshot?, ids: Set<String>? = null) {
        if (run == null || run.inputs.id != experimentId) return
        for (result in run.results) {
            if (ids != null && result.id !in ids) continue
            if (result.restored) captured.getOrPut(result.id) { run.source(result) }
        }
    }

    fun includePrevious(run: ExecutionSnapshot?) {
        if (run != null && run.results.none { it.id in captured }) capture(run)
    }

    fun cite(message: AssistantMessage): AssistantMessage {
        val ids = captured.keys.toList()
        return message.copy(reportId = ids.firstOrNull(), reportIds = ids)
    }

    private fun ExecutionSnapshot.source(result: ExecutionResult): AssistantReport {
        val variant = variantFor(result)
        val label = when {
            variant == null -> "Исходное окружение"
            variant.throughRepeatLimit == null -> variant.name
            else -> "${variant.name} · версия ${variant.version}"
        }
        return AssistantReport(
            executionId = result.id,
            label = label,
            number = result.number,
            criteria = criteria.toList(),
            evidence = result.evidence.toList(),
            markdown = result.reportMarkdown.ifBlank { result.response },
            quality = result.quality,
        )
    }
}

/** Upgrade id-only messages when the exact original still exists. Never borrow a newer report. */
internal fun AssistantThread.restoreSources(experiment: String, run: ExecutionSnapshot?): AssistantThread {
    val missing = messages.flatMap { it.reportIds + listOfNotNull(it.reportId) }.toSet() - reports.keys
    if (run == null || missing.isEmpty()) return this
    val sources = AssistantSources(experiment)
    sources.capture(run, missing)
    val restored = sources.reports
    return if (restored.isEmpty()) this else copy(reports = reports + restored)
}
