package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot

@Composable
internal fun ThroughComparison(snapshot: ExecutionSnapshot, result: ExecutionResult) {
    val column = snapshot.versionOf(result)
    val limit = result.variant?.throughRepeatLimit
    if (column == null || limit == null) return
    val previous = snapshot.previousVersion(column)
    val last = snapshot.results.lastOrNull { it.environment == result.environment }
    val status = when {
        result != last -> null
        snapshot.isStable(column.environment) -> "Стабильный результат без регрессий"
        result.restored && result.number == (limit + 1) * snapshot.inputs.repeats -> "Достигнут лимит повторов"
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        result.variant?.parentVersion?.let { SkillText("Основа доработки · версия $it", size = 13) }
        if (status != null) SkillText(status, bold = true, size = 13)
        if (previous != null) {
            QualityChange(snapshot.mean(previous), snapshot.mean(column))
            val prior = previous.results.lastOrNull()
            if (prior != null) PreviousVersion(result, prior, snapshot)
        }
    }
}

@Composable
private fun QualityChange(before: Double?, after: Double?) {
    if (before == null || after == null) return
    val delta = after - before
    val change = if (delta > 0) "+${delta.skillPoints()}" else delta.skillPoints()
    val score = "${before.skillPoints()}% → ${after.skillPoints()}%"
    SkillText("К предыдущей версии · $score ($change п.п.)")
}

@Composable
private fun PreviousVersion(result: ExecutionResult, previous: ExecutionResult, snapshot: ExecutionSnapshot) {
    val prior = previous.variant ?: return
    val version = checkNotNull(result.variant)
    val changedPrompt = !snapshot.usesOriginalPrompt && prior.prompt != version.prompt
    if (!changedPrompt && prior.files == version.files) {
        SkillText("Настройки этой версии не изменились", size = 13)
        return
    }
    var expanded by remember(result.id) { mutableStateOf(false) }
    DisableSelection { RuleDisclosure("Изменения гипотезы", expanded) { expanded = !expanded } }
    if (expanded) {
        val candidates = remember(snapshot, result.environment) { snapshot.candidateVersions(result.environment) }
        if (candidates.isNotEmpty()) {
            val leaders = candidates.joinToString { "№$it" }
            SkillText("Версии с разными сильными сторонами · $leaders", size = 13)
        }
        if (version.description.isNotBlank()) SkillText(version.description, size = 13)
        DiffPreview {
            if (changedPrompt) PromptChanges(prior.prompt, version.prompt)
            for (path in prior.files.keys + version.files.keys) {
                val original = result.artifacts?.configurationBefore.orEmpty()[path]
                val previousFile = prior.files.getOrElse(path) { original }
                val currentFile = version.files.getOrElse(path) {
                    previous.artifacts?.configurationBefore.orEmpty()[path]
                }
                PromptChanges(previousFile, currentFile, path)
            }
        }
    }
}
