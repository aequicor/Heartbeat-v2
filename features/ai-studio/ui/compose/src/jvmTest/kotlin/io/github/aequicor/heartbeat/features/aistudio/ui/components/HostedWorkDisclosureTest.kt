package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import ru.aequicor.uikit.chat.ChatWorkKey

class HostedWorkDisclosureTest {
    @Test
    fun resolvesOnlyExplicitStoredKeysAgainstWholeIdentifiers() {
        val event = Screen.WorkEvent("event/c", "Search", "Done", "Result", Screen.WorkEventKind.Search,
            Screen.StepStatus.Done)
        val old = Screen.Step("old/b", "Old", "", Screen.StepStatus.Done, listOf(event))
        val active = Screen.Step("current/b", "Current", "", Screen.StepStatus.Current)
        val reply = Screen.Reply("reply/a", "", steps = listOf(old, active))
        val state = Screen(expandedSteps = setOf("reply/a/old/b"), expandedEvents = setOf("reply/a/old/b/event/c"))
        val keys = state.hostedWorkKeys(listOf(reply))
        assertFalse(ChatWorkKey("reply/a") in keys)
        assertTrue(ChatWorkKey("reply/a", "old/b") in keys)
        assertFalse(ChatWorkKey("reply/a", "current/b") in keys)
        assertTrue(ChatWorkKey("reply/a", "old/b", "event/c") in keys)
    }

    @Test
    fun eventChangesAreIdempotentAndStepChangesDoNotChangeDescendants() {
        assertEquals(AiStudioAction.ToggleStep("reply", "step"), hostedWorkAction("reply", true, "step", null))
        assertEquals(AiStudioAction.ToggleStep("reply", "step"), hostedWorkAction("reply", false, "step", null))
        assertEquals(AiStudioAction.SetWorkExpanded("reply", true, "step", "event"),
            hostedWorkAction("reply", true, "step", "event"))
    }
}
