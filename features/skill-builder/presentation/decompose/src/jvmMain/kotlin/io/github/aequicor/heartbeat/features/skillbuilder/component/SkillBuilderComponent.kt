package io.github.aequicor.heartbeat.features.skillbuilder.component

import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.navigation.decompose.FeatureRoot
import kotlinx.coroutines.flow.StateFlow

public interface SkillBuilderComponent : FeatureRoot {

    public val state: StateFlow<SkillState>

    public fun dispatch(action: SkillAction)
}
