package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import ru.aequicor.uikit.chat.ChatWorkKey

/** Match full known IDs, since IDs themselves may contain '/'. */
internal fun Screen.hostedWorkKeys(messages: List<Screen.Message>): Set<ChatWorkKey> = buildSet {
    messages.filterIsInstance<Screen.Reply>().forEach { reply ->
        if (reply.id in expandedWork) add(ChatWorkKey(reply.id))
        reply.steps.forEach { step ->
            if ("${reply.id}/${step.id}" in expandedSteps) {
                add(ChatWorkKey(reply.id, step.id))
            }
            step.events.forEach { event ->
                if ("${reply.id}/${step.id}/${event.id}" in expandedEvents) {
                    add(ChatWorkKey(reply.id, step.id, event.id))
                }
            }
        }
    }
}

/** Individual step/work toggles do not alter descendants; event updates are idempotent. */
internal fun hostedWorkAction(
    messageId: String,
    expanded: Boolean,
    stepId: String?,
    eventId: String?,
): AiStudioAction = when {
    stepId != null && eventId != null -> AiStudioAction.SetWorkExpanded(messageId, expanded, stepId, eventId)
    stepId != null -> AiStudioAction.ToggleStep(messageId, stepId)
    else -> AiStudioAction.ToggleWork(messageId)
}
