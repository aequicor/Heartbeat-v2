package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.StateFlow

public interface SkillStore {

    public val state: StateFlow<SkillState>

    @Throwable(CancellationException::class)
    public suspend fun dispatch(action: SkillAction)
}
