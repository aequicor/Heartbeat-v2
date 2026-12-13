package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.DiffFile.Mode

internal class DiffViewState(
    initialMode: Mode,
    initiallyExpanded: Boolean = true,
    initiallyOpened: Set<Int> = setOf(),
) {

    var mode by mutableStateOf(initialMode)
        private set
    var expanded by mutableStateOf(initiallyExpanded)
        private set
    var opened by mutableStateOf(initiallyOpened)
        private set

    fun select(value: Mode) {
        mode = value
        expanded = true
    }

    fun toggleFile() {
        expanded = !expanded
    }

    fun toggleContext(start: Int) {
        opened = if (start in opened) opened - start else opened + start
    }

    companion object {

        val Saver = listSaver<DiffViewState, Any>(
            save = { listOf(it.mode.name, it.expanded) + it.opened },
            restore = { values ->
                DiffViewState(Mode.valueOf(values.first() as String), values[1] as Boolean,
                    values.filterIsInstance<Int>().toSet())
            },
        )
    }
}
