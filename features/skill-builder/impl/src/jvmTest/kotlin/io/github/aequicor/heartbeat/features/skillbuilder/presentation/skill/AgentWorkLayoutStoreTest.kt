package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStore
import kotlin.test.Test
import kotlin.test.assertEquals
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking

class AgentWorkLayoutStoreTest {

    private val testThreads = SkillTestDispatchers()

    @Test
    fun layoutSurvivesStoreRecreation() = runBlocking {
        val preferences = MemoryPreferences()
        val saved = AgentWorkLayoutStore(preferences, testThreads.immediate)
            .save(SkillState.AgentWorkLayout(expandedWidthDp = 1900f, chatFraction = 0.42f))

        val restarted = AgentWorkLayoutStore(preferences, testThreads.immediate).load()

        assertEquals(SkillState.AgentWorkLayout(expandedWidthDp = 1900f, chatFraction = 0.42f), saved)
        assertEquals(saved, restarted)
    }

    @Test
    fun invalidStoredLayoutFallsBackToDefaults() = runBlocking {
        val preferences = MemoryPreferences()
        val store = AgentWorkLayoutStore(preferences, testThreads.immediate)
        store.save(SkillState.AgentWorkLayout(expandedWidthDp = Float.NaN, chatFraction = 2f))

        assertEquals(SkillState.AgentWorkLayout(), store.load())
    }
}

private class MemoryPreferences : PreferencesStore {

    private val values = mutableMapOf<String, String>()

    override fun observeString(key: String, default: String): Flow<String> = flowOf(values[key] ?: default)

    override fun observeBoolean(key: String, default: Boolean): Flow<Boolean> = flowOf(default)

    override fun observeLong(key: String, default: Long): Flow<Long> = flowOf(default)

    override suspend fun putString(key: String, value: String) {
        values[key] = value
    }

    override suspend fun putBoolean(key: String, value: Boolean) = Unit

    override suspend fun putLong(key: String, value: Long) = Unit

    override suspend fun remove(key: String) {
        values.remove(key)
    }
}
