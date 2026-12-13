package io.github.aequicor.heartbeat.features.skillbuilder.component

import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class SkillBuilderComponentImpl(
    private val store: SkillStore,
    private val scope: CoroutineScope,
) : SkillBuilderComponent {

    override val state = store.state

    override fun dispatch(action: SkillAction) {
        scope.launch { store.dispatch(action) }
    }
}
