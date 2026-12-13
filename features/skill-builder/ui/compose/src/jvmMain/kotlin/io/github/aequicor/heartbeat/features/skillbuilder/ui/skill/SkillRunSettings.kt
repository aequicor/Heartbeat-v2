package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment

@Composable
internal fun RunSettings(input: Experiment, onEdit: (Experiment) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
        SkillCount("Лимит гипотез", input.limit, { onEdit(input.copy(limit = it)) }, Modifier.weight(1f))
        SkillCount("Повторов", input.repeats, { onEdit(input.copy(repeats = it)) }, Modifier.weight(1f))
    }
}
