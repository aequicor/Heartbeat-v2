package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.domain.exception.MarkdownViewerException
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.MarkdownViewerInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLinkContent
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerAction as Action
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState.Mode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
internal class MarkdownViewerStoreTest {

    @Test
    fun delayedOriginalWriteKeepsNewDraftAndIgnoresDuplicateSave() = runTest {
        val interactor = TestMarkdownInteractor()
        val store = store(interactor)
        val id = store.current().id
        store.dispatch(Action.Edit(id, "A"))
        val writing = launch { store.dispatch(Action.SaveOriginal(id)) }
        runCurrent()
        store.dispatch(Action.Edit(id, "B"))
        store.dispatch(Action.SaveOriginal(id))

        interactor.originalResult.complete(Result.success(Unit))
        writing.join()

        assertEquals(listOf("original" to "A"), interactor.writes)
        val document = checkNotNull(store.current().document)
        assertEquals("A", document.savedText)
        assertEquals("B", document.text)
        assertTrue(document.dirty)
        assertFalse(document.writing)
    }

    @Test
    fun failedOriginalWriteLeavesTheBaseAndDraft() = runTest {
        val interactor = TestMarkdownInteractor()
        val store = store(interactor)
        val id = store.current().id
        store.dispatch(Action.Edit(id, "A"))
        val writing = launch { store.dispatch(Action.SaveOriginal(id)) }
        runCurrent()
        store.dispatch(Action.Edit(id, "B"))
        interactor.originalResult.complete(Result.failure(MarkdownViewerException.Conflict()))
        writing.join()

        val document = checkNotNull(store.current().document)
        assertEquals("original", document.savedText)
        assertEquals("B", document.text)
        assertNotNull(document.error)
        assertFalse(document.writing)
    }

    @Test
    fun nestedViewersCloseInReverseOrderAndRestoreTheParentDocument() = runTest {
        val store = store(TestMarkdownInteractor())
        val parent = store.current().id
        store.dispatch(Action.SelectMode(parent, Mode.Split))
        store.dispatch(Action.Edit(parent, "draft"))
        store.dispatch(Action.OpenLink(parent, "nested.md", "first-link"))
        val child = store.current().id
        store.dispatch(Action.OpenLink(child, "flow.puml", "second-link"))

        assertEquals("flow.puml", store.current().file.name)
        assertEquals("second-link", store.current().openedBy)
        val diagram = store.current().id
        store.dispatch(Action.DiagramSourceSaved(diagram, "updated diagram"))
        assertEquals("updated diagram", store.current().file.content)
        store.dispatch(Action.CloseTop(diagram))
        assertEquals(child, store.current().id)
        assertEquals("updated diagram", store.current().document?.links?.get("flow.puml")?.file?.content)
        store.dispatch(Action.CloseTop(child))
        assertEquals(parent, store.current().id)
        assertEquals("draft", store.current().document?.text)
        assertEquals(Mode.Split, store.current().document?.mode)
    }

    @Test
    fun collidingCopyKeepsNameAndSuccessfulCopyKeepsTheOriginalDraft() = runTest {
        val interactor = TestMarkdownInteractor()
        val store = store(interactor)
        val id = store.current().id
        store.dispatch(Action.Edit(id, "draft"))
        store.dispatch(Action.ShowCopy(id))
        store.dispatch(Action.EditCopyName(id, "taken.md"))
        store.dispatch(Action.ConfirmCopy(id))

        val invalid = checkNotNull(store.current().document?.copy)
        assertEquals("taken.md", invalid.name)
        assertNotNull(invalid.error)

        store.dispatch(Action.EditCopyName(id, "copy.md"))
        store.dispatch(Action.ConfirmCopy(id))
        assertTrue(store.current().document?.copy?.created == true)
        store.dispatch(Action.CloseCopy(id))

        val document = checkNotNull(store.current().document)
        assertNull(document.copy)
        assertEquals("original", document.savedText)
        assertEquals("draft", document.text)
        assertTrue(document.dirty)
    }

    @Test
    fun savingLinkedMermaidRefreshesTheParentPreview() = runTest {
        val store = store(TestMarkdownInteractor())
        val parent = store.current().id
        store.dispatch(Action.OpenLink(parent, "flow.mmd", "flow-link"))
        val diagram = store.current().id
        val source = "flowchart LR\nA --> B"
        store.dispatch(Action.DiagramSourceSaved(diagram, source))
        assertEquals(source, store.current().file.previewText())
        store.dispatch(Action.CloseTop(diagram))
        assertEquals(source, store.current().document?.links?.get("flow.mmd")?.file?.previewText())
    }

    @Test
    fun externalFileOpensOnlyOnClickAndLeavesMarkdownInPlace() = runTest {
        val opened = mutableListOf<File>()
        val store = store(TestMarkdownInteractor(), opened::add)
        val parent = store.current().id
        store.dispatch(Action.ResolvePreview(parent, "report.pdf"))
        assertTrue(opened.isEmpty())
        store.dispatch(Action.OpenLink(parent, "report.pdf", "link"))
        assertEquals(listOf("report.pdf"), opened.map { it.name })
        assertEquals(parent, store.current().id)
    }

    private suspend fun TestScope.store(interactor: TestMarkdownInteractor, onOpen: (File) -> Unit = {}) =
        MarkdownViewerStoreImpl(interactor, StandardTestDispatcher(testScheduler), { _, _ -> }, {}, onOpen).apply {
            dispatch(Action.AttachmentOpened("session", File("id", "protocol.md", "Markdown", "original")))
        }

    private fun MarkdownViewerStoreImpl.current() = checkNotNull(state.value).current

    private class TestMarkdownInteractor : MarkdownViewerInteractor {

        val originalResult = CompletableDeferred<Result<Unit>>()
        val writes = mutableListOf<Pair<String, String>>()

        override suspend fun resolveLinkedFile(sessionId: String, parentId: String, parent: AttachmentLocation?, target: String) =
            Result.success(AttachmentLinkContent(testFile(target, "linked"), previewAvailable = !target.endsWith(".pdf")))

        override suspend fun saveOriginal(
            sessionId: String, parentId: String, source: AttachmentLocation?, expected: String, text: String,
        ): Result<Unit> {
            writes += expected to text
            return originalResult.await()
        }

        override suspend fun saveCopy(
            sessionId: String, parentId: String, operationId: String, name: String, text: String,
        ): Result<ChatAttachment> =
            if (name == "taken.md") Result.failure(MarkdownViewerException.CopyNameTaken())
            else Result.success(testFile(name, text))

        private fun testFile(name: String, text: String) =
            ChatAttachment(name, name, if (name.endsWith(".md")) "Markdown" else "PlantUML", text, null, null, null)
    }
}
