package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStore
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val LayoutWidthKey = "agent_work_expanded_width_dp"
private const val LayoutChatFractionKey = "agent_work_chat_fraction"

internal class AgentWorkLayoutStore(
    private val preferences: PreferencesStore,
    private val ioDispatcher: CoroutineDispatcher,
) {

    suspend fun load(): SkillState.AgentWorkLayout = withContext(ioDispatcher) {
        runCatching {
            val width = preferences.observeString(LayoutWidthKey, "").first().toFloatOrNull()
                ?.takeIf { it.isFinite() && it > 0f }
            val fraction = preferences.observeString(LayoutChatFractionKey, "").first().toFloatOrNull()
                ?.takeIf { it.isFinite() && it > 0f && it < 1f }
            SkillState.AgentWorkLayout(
                expandedWidthDp = width ?: SkillState.AgentWorkLayout.DefaultExpandedWidthDp,
                chatFraction = fraction ?: SkillState.AgentWorkLayout.DefaultChatFraction,
            )
        }.rethrowCancellation().getOrDefault(SkillState.AgentWorkLayout())
    }

    suspend fun save(layout: SkillState.AgentWorkLayout): SkillState.AgentWorkLayout =
        withContext(ioDispatcher) {
            runCatching {
                preferences.putString(LayoutWidthKey, layout.expandedWidthDp.toString())
                preferences.putString(LayoutChatFractionKey, layout.chatFraction.toString())
            }.rethrowCancellation().getOrElse { cause ->
                if (cause is Exception) {
                    throw IllegalStateException("Не удалось сохранить размеры окна.", cause)
                }
                throw cause
            }
            layout
        }
}
