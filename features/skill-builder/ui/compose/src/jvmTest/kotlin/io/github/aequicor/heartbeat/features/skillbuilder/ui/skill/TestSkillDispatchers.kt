package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal fun testSkillDispatchers(
    io: CoroutineDispatcher = Dispatchers.IO,
    worker: CoroutineDispatcher = Dispatchers.Default,
): SkillDispatchers = SkillDispatchers(io, worker)
