package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import kotlin.math.round

private const val ComparisonHeading = "### Сравнение после независимой оценки"
private const val DisplayPrecision = 100.0

internal fun ExecutionResult.evaluatorReport(): String = reportMarkdown.substringBefore(ComparisonHeading)

/** Compare the fixed score against earlier, restored evidence from this snapshot. Never re-grade a row. */
internal fun ExecutionSnapshot.withComparison(result: ExecutionResult): ExecutionResult {
    if (result.failure != null || result.verification == ExecutionResult.Verification.Unavailable) return result
    val prior = results.filter {
        it.environment == result.environment && it.number < result.number && it.restored && it.failure == null
    }.sortedBy { it.number }
    val baseline = results.filter {
        result.environment != "baseline" && it.environment == "baseline" && it.restored && it.failure == null
    }
    return if (prior.isEmpty() && baseline.isEmpty()) result else {
        val report = result.comparison(prior, baseline)
        val combined = listOf(result.reportMarkdown, report).filter(String::isNotBlank).joinToString("\n\n")
        result.copy(reportMarkdown = combined)
    }
}

private fun ExecutionResult.comparison(prior: List<ExecutionResult>, baseline: List<ExecutionResult>): String {
    val version = variant?.version
    return buildString {
        appendLine(ComparisonHeading)
        appendLine()
        append("Исполнение №$number")
        if (version != null) append(" · версия $version")
        appendLine(" · ${quality.percent()}")
        appendLine()
        if (baseline.isNotEmpty()) appendLine(compareMean("Исходное окружение", baseline))
        if (version != null) {
            prior.filter { it.variant != null && it.variant.version < version }
                .groupBy { it.variant?.version }
                .forEach { (revision, rows) -> appendLine(compareMean("Версия $revision", rows)) }
        }
        prior.lastOrNull()?.let { previous ->
            appendLine()
            append(comparePrevious(previous))
        }
    }.trimEnd()
}

private fun ExecutionResult.compareMean(label: String, rows: List<ExecutionResult>): String {
    val scores = rows.mapNotNull { it.quality }
    val mean = if (scores.size == rows.size) scores.average() else null
    return "- $label · исполнений: ${rows.size} · среднее ${mean.percent()}${difference(mean)}"
}

private fun ExecutionResult.comparePrevious(previous: ExecutionResult): String = buildString {
    append("Предыдущее исполнение №${previous.number} · ${previous.quality.percent()}")
    appendLine(difference(previous.quality))
    levels.forEachIndexed { index, level ->
        val before = previous.levels.getOrNull(index)
        if (before != level) appendLine("- Критерий ${index + 1} · ${before ?: "—"} → ${level ?: "—"}")
    }
    if (previous.regressions.size != regressions.size) {
        appendLine("- Число регрессий · ${previous.regressions.size} → ${regressions.size}")
    }
}

private fun Double?.percent(): String = if (this == null) "нет полной оценки" else "${display()}%"

private fun ExecutionResult.difference(reference: Double?): String {
    val delta = if (reference != null) quality?.minus(reference) else null
    if (delta == null) return ""
    val value = delta.display()
    val sign = if (delta > 0 && value != "0") "+" else ""
    return " · изменение $sign$value п.п."
}

private fun Double.display(): String {
    val rounded = round(this * DisplayPrecision) / DisplayPrecision
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString().replace('.', ',')
}
