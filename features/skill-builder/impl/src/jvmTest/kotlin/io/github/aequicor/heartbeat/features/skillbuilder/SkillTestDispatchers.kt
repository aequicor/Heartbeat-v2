package io.github.aequicor.heartbeat.features.skillbuilder

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal class SkillTestDispatchers(
    val io: CoroutineDispatcher = Dispatchers.IO,
    val worker: CoroutineDispatcher = Dispatchers.Default,
    val immediate: CoroutineDispatcher = Dispatchers.Unconfined,
)
