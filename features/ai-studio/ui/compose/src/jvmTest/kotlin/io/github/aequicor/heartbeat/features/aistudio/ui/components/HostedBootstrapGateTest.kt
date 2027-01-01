package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HostedBootstrapGateTest {
    private val engine = Screen.ChatEnginePickerState.Choice("fixture", "Fixture")
    private val selection = Screen.ChatEnginePickerState.Selection(engine, null, null)
    private val ready = Screen.SessionBootstrapState(Screen.SessionBootstrapState.Project.Ungrouped,
        id = "draft", picker = Screen.ChatEnginePickerState(confirmed = selection))

    @Test
    fun blocksEveryPendingOperationAndUnsafePickerState() {
        fun blocked(state: Screen = Screen(), bootstrap: Screen.SessionBootstrapState = ready,
            pendingSubmit: Boolean = false, pendingFiles: Boolean = false) =
            bootstrapSendingBlocked(state, bootstrap, pendingSubmit, pendingFiles)
        assertFalse(blocked())
        assertTrue(blocked(pendingSubmit = true))
        assertTrue(blocked(pendingFiles = true))
        assertTrue(blocked(state = Screen(importingAttachmentsFor = setOf("draft"))))
        assertTrue(blocked(state = Screen(pendingAttachments = mapOf("draft" to listOf()))))
        assertTrue(blocked(bootstrap = ready.copy(operation =
            Screen.SessionBootstrapState.Operation.RegisteringProject)))
        assertTrue(blocked(bootstrap = ready.copy(operation = Screen.SessionBootstrapState.Operation.CreatingSession)))
        assertTrue(blocked(bootstrap = ready.copy(picker = ready.picker.copy(confirmed = null))))
        assertTrue(blocked(bootstrap = ready.copy(picker = ready.picker.copy(step =
            Screen.ChatEnginePickerState.Step.Model))))
        assertTrue(blocked(bootstrap = ready.copy(picker = ready.picker.copy(securityModeBusy = true))))
        assertTrue(blocked(bootstrap = ready.copy(picker = ready.picker.copy(securityModeError = "error"))))
        assertTrue(blocked(bootstrap = ready.copy(picker = ready.picker.copy(
            securityMode = Screen.SecurityMode(listOf(), null, requiresUserChoice = true),
        ))))
    }

    @Test
    fun rejectsMismatchedImageExtensionBeforeCreatingSession() {
        val file = Screen.File("image", "photo.jpg", "PNG", "",
            image = Screen.ImageAttachment("image/png"), mimeType = "image/png")
        assertTrue(bootstrapSendingBlocked(Screen(), ready.copy(attachments = listOf(file)), false, false))
    }
}
