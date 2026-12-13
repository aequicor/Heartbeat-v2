package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import kotlinx.coroutines.CoroutineScope

public fun interface SkillStoreFactory {

    public fun create(scope: CoroutineScope): SkillStore
}
