package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.DiffFile.Mode

@Composable
internal fun PromptChanges(
    before: String?,
    after: String?,
    path: String = "Исходный промпт",
    known: Boolean = true,
    unified: Boolean = false,
) {
    if (known && before == after) return
    val file = remember(path, before, after, known) { DiffFile(path, before, after, known) }
    val state = rememberSaveable(path, known, saver = DiffViewState.Saver) {
        DiffViewState(if (known) Mode.Unified else Mode.After)
    }
    Column(Modifier.fillMaxWidth()) {
        if (unified) SkillText(file.title, bold = true) else DiffHeader(file, state)
        if (state.expanded) {
            val mode = state.mode
            val rows = remember(file, mode, state.opened) { file.rows(mode, state.opened) }
            file.hint(mode)?.let { DiffHint(it) }
            rows.forEach { row ->
                DiffRow(file, row, mode) {
                    (row as? DiffFile.Gap)?.let { state.toggleContext(it.block.start) }
                }
            }
        }
    }
}
