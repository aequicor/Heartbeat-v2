package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.UriHandler
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import ru.aequicor.uikit.chat.AgentChatState
import ru.aequicor.uikit.chat.ChatAction
import ru.aequicor.uikit.chat.ChatAttempt
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatFile
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.ChatTurn

internal class HostedBootstrapImportTest {
    @Test
    fun sameOldErrorCannotHideTheNewImportAndCompletionWaitsForObservation() = runBlocking {
        val chat = Screen.Chat("draft", "Chat", "")
        val bootstrap = Screen.SessionBootstrapState(Screen.SessionBootstrapState.Project.Ungrouped, id = chat.id)
        val old = Screen(sessionBootstrap = bootstrap, attachmentErrorFor = chat.id, attachmentErrorMessage = "same")
        val input = mutableStateOf(HostedBootstrapInput(old, bootstrap, chat))
        val events = mutableListOf<AiStudioAction>()
        val dispatch = mutableStateOf<(AiStudioAction) -> Unit>({ events += it })
        val controller = HostedBootstrapActions(input, dispatch,
            { AttachmentImportSource { consume -> consume(listOf("fixture")) } }, null, this)
        controller.addFiles(listOf(ChatFile("new", "new.txt", "text/plain")))
        val action = assertIs<AiStudioAction.ImportAttachments>(events.single())
        val job = launch(start = CoroutineStart.UNDISPATCHED) { action.source.withReferences { } }
        controller.acknowledgeFiles(active = false)
        assertTrue(controller.pendingFiles)
        assertFalse(job.isCompleted)
        input.value = HostedBootstrapInput(old.copy(importingAttachmentsFor = setOf(chat.id)), bootstrap, chat)
        controller.acknowledgeFiles(active = true)
        job.join()
        assertFalse(controller.pendingFiles)
    }
    @Test
    fun staleSendWhileImportIsPendingRestoresInputWithoutSubmitting() = runBlocking {
        val chat = Screen.Chat("draft", "Chat", "")
        val bootstrap = Screen.SessionBootstrapState(Screen.SessionBootstrapState.Project.Ungrouped, id = chat.id)
        val input = mutableStateOf(HostedBootstrapInput(Screen(sessionBootstrap = bootstrap), bootstrap, chat))
        val events = mutableListOf<AiStudioAction>()
        val dispatch = mutableStateOf<(AiStudioAction) -> Unit>({ events += it })
        val controller = HostedBootstrapActions(input, dispatch, { AttachmentImportSource { } }, null, this)
        controller.addFiles(listOf(ChatFile("new", "new.txt", "text/plain")))
        val content = ChatDraft("keep this text")
        val model = AgentChatState(ChatSnapshot(chat.id, draft = content))
        model.capabilities(model.snapshot.capabilities.copy(inputEnabled = false, sendEnabled = false))
        val action = ChatAction.Send(ChatTurn(ChatAttempt(chat.id, 1), "user", "reply"), content)
        controller.handle(action, model, blocked = false, uriHandler = object : UriHandler {
            override fun openUri(uri: String) = Unit
        })
        assertTrue(model.snapshot.capabilities.inputEnabled)
        assertFalse(model.snapshot.capabilities.sendEnabled)
        assertTrue(events.none { it is AiStudioAction.SubmitSessionBootstrap })
        assertTrue(model.draft.text == content.text)
    }
    @Test
    fun completedImportCanResolveTheSameOldErrorWithoutAUiFrame() = runBlocking {
        val chat = Screen.Chat("draft", "Chat", "")
        val bootstrap = Screen.SessionBootstrapState(Screen.SessionBootstrapState.Project.Ungrouped, id = chat.id)
        val old = Screen(sessionBootstrap = bootstrap, attachmentErrorFor = chat.id, attachmentErrorMessage = "same")
        val input = mutableStateOf(HostedBootstrapInput(old, bootstrap, chat))
        val flow = MutableStateFlow(old)
        val events = mutableListOf<AiStudioAction>()
        val dispatch = mutableStateOf<(AiStudioAction) -> Unit>({ events += it })
        val controller = HostedBootstrapActions(input, dispatch,
            { AttachmentImportSource { consume -> consume(listOf("fixture")) } }, null, this, flow)
        controller.addFiles(listOf(ChatFile("new", "new.txt", "text/plain")))
        flow.value = old.copy(importingAttachmentsFor = setOf(chat.id))
        val action = assertIs<AiStudioAction.ImportAttachments>(events.single())
        val job = launch(start = CoroutineStart.UNDISPATCHED) { action.source.withReferences { } }
        job.join()
        flow.value = old
        yield()
        controller.acknowledgeFiles(active = false)
        assertFalse(controller.pendingFiles)
    }
}
