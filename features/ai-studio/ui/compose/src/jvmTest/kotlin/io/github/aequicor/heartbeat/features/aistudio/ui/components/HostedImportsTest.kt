package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import ru.aequicor.uikit.chat.ChatFile

internal class HostedImportsTest {
    @Test
    fun oldErrorDoesNotAcknowledgeANewImportBeforeTheStoreResponds() {
        val chat = Screen.Chat("chat", "Chat", "")
        val draft = Screen.Draft(chatId = chat.id)
        val flow = MutableStateFlow(draft)
        val actions = mutableListOf<AiStudioAction>()
        val scope = CoroutineScope(EmptyCoroutineContext)
        val imports = HostedImports(scope, { AttachmentImportSource { } }, null)
        fun session(state: Screen) = HostedSession(state, chat, listOf(), flow, draft) { actions += it }
        val oldError = Screen(chat = chat, attachmentErrorFor = chat.id, attachmentErrorMessage = "old")
        imports.add(session(oldError), listOf(ChatFile("new", "new.txt", "text/plain")))
        assertIs<AiStudioAction.ImportAttachments>(actions.single())
        assertTrue(imports.waiting)
        imports.acknowledge(session(oldError))
        assertTrue(imports.waiting, "A stale error must not acknowledge the new operation")
        imports.acknowledge(session(oldError.copy(attachmentErrorFor = null, attachmentErrorMessage = null)))
        assertTrue(imports.waiting, "Clearing the old error is not a completed import")
        val file = Screen.File("new", "new.txt", "text", "content")
        imports.acknowledge(session(oldError.copy(attachments = listOf(file), attachmentErrorFor = null)))
        assertFalse(imports.waiting)
        assertEquals(1, actions.size)
    }

    @Test
    fun observedImportOrNewErrorAcknowledgesTheCurrentOperation() {
        val chat = Screen.Chat("chat", "Chat", "")
        val draft = Screen.Draft(chatId = chat.id)
        val flow = MutableStateFlow(draft)
        val imports = HostedImports(CoroutineScope(EmptyCoroutineContext), { AttachmentImportSource { } }, null)
        fun session(state: Screen) = HostedSession(state, chat, listOf(), flow, draft) { }
        val state = Screen(chat = chat, attachmentErrorFor = chat.id, attachmentErrorMessage = "old")
        imports.add(session(state), listOf(ChatFile("new", "new.txt", "text/plain")))
        imports.acknowledge(session(state.copy(importingAttachmentsFor = setOf(chat.id))))
        assertFalse(imports.waiting)
        imports.add(session(state), listOf(ChatFile("next", "next.txt", "text/plain")))
        imports.acknowledge(session(state.copy(attachmentErrorMessage = "new")))
        assertFalse(imports.waiting)
    }
    @Test
    fun sourceCompletionWaitsUntilImportStateIsObserved() = runBlocking {
        val chat = Screen.Chat("chat", "Chat", "")
        val draft = Screen.Draft(chatId = chat.id)
        val flow = MutableStateFlow(draft)
        val actions = mutableListOf<AiStudioAction>()
        val imports = HostedImports(this, { AttachmentImportSource { consume -> consume(listOf("fixture")) } }, null)
        fun session(state: Screen) = HostedSession(state, chat, listOf(), flow, draft) { actions += it }
        val old = Screen(chat = chat, attachmentErrorFor = chat.id, attachmentErrorMessage = "same")
        imports.add(session(old), listOf(ChatFile("new", "new.txt", "text/plain")))
        val action = assertIs<AiStudioAction.ImportAttachments>(actions.single())
        val job = launch(start = CoroutineStart.UNDISPATCHED) { action.source.withReferences { } }
        assertFalse(job.isCompleted, "Store must not clear importing before the host observes it")
        imports.acknowledge(session(old))
        assertTrue(imports.waiting)
        assertFalse(job.isCompleted)
        imports.acknowledge(session(old.copy(importingAttachmentsFor = setOf(chat.id))))
        job.join()
        assertFalse(imports.waiting)
    }

    @Test
    fun catalogOperationDoesNotWaitForAnOptionalStoreChange() {
        val chat = Screen.Chat("chat", "Chat", "")
        val draft = Screen.Draft(chatId = chat.id)
        val actions = mutableListOf<AiStudioAction>()
        val imports = HostedImports(CoroutineScope(EmptyCoroutineContext), { AttachmentImportSource { } }, null)
        val session = HostedSession(Screen(chat = chat), chat, listOf(), MutableStateFlow(draft), draft) {
            actions += it
        }
        imports.fromCatalog(session, "snapshot")
        assertEquals(AiStudioAction.AttachCatalogFile(chat.id, "snapshot"), actions.single())
        assertFalse(imports.waiting)
    }
    @Test
    fun staleErrorCannotReleaseAnEditBeforeTheUpdateIsQueued() = runBlocking {
        val chat = Screen.Chat("chat", "Chat", "")
        val draft = Screen.Draft(chatId = chat.id)
        val flow = MutableStateFlow(draft)
        val actions = mutableListOf<AiStudioAction>()
        val imports = HostedImports(this, { AttachmentImportSource { } }, null)
        val screen = Screen(chat = chat, attachmentErrorFor = chat.id, attachmentErrorMessage = "old")
        val session = HostedSession(screen, chat, listOf(), flow, draft) { actions += it }
        val original = ChatFile("file", "before.txt", "text/plain")
        imports.update(session, original, original.copy(name = "after.txt"), imageChanged = false)
        imports.acknowledge(session)
        assertTrue(imports.waiting)
        yield()
        assertIs<AiStudioAction.UpdateDraftAttachment>(actions.single())
        assertFalse(imports.waiting)
    }
    @Test
    fun terminalSnapshotResolvesIdenticalOldErrorWithoutUiFrames() = runBlocking {
        val chat = Screen.Chat("chat", "Chat", "")
        val draft = Screen.Draft(chatId = chat.id)
        val drafts = MutableStateFlow(draft)
        val old = Screen(chat = chat, attachmentErrorFor = chat.id, attachmentErrorMessage = "same")
        val screen = MutableStateFlow(old)
        val actions = mutableListOf<AiStudioAction>()
        val imports = HostedImports(
            this, { AttachmentImportSource { consume -> consume(listOf("file")) } }, null, screen,
        )
        val session = HostedSession(old, chat, listOf(), drafts, draft) { actions += it }
        imports.add(session, listOf(ChatFile("new", "new.txt", "text/plain")))
        screen.value = old.copy(importingAttachmentsFor = setOf(chat.id))
        val action = assertIs<AiStudioAction.ImportAttachments>(actions.single())
        val job = launch(start = CoroutineStart.UNDISPATCHED) { action.source.withReferences { } }
        job.join()
        screen.value = old
        yield()
        imports.acknowledge(session)
        assertFalse(imports.waiting)
    }
}
