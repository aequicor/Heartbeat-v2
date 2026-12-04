package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.domain.exception.MarkdownViewerException
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.MarkdownViewerInteractor
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState.CopyDialog
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState.Document
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState.Level
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

internal class MarkdownViewerStoreImpl(
    private val interactor: MarkdownViewerInteractor,
    private val dispatcher: CoroutineDispatcher,
    private val onClose: (String, String) -> Unit,
    private val onCopyCreated: (String) -> Unit,
    private val onOpenExternally: (File) -> Unit,
) : MarkdownViewerStore {

    private val mutableState = MutableStateFlow<MarkdownViewerState?>(null)

    override val state = mutableState.asStateFlow()

    private fun attach(sessionId: String?, file: File?) {
        mutableState.value = if (sessionId != null && file?.isMarkdown == true) {
            MarkdownViewerState(sessionId, listOf(level(file)))
        } else null
    }

    @Throwable(CancellationException::class)
    override suspend fun dispatch(action: MarkdownViewerAction) {
        if (action is MarkdownViewerAction.AttachmentOpened) {
            attach(action.sessionId, action.file)
            return
        }
        val state = mutableState.value ?: return
        val level = state.current.takeIf { it.id == action.levelId } ?: return
        when (action) {
            is MarkdownViewerAction.CloseTop -> closeTop(state, level)
            is MarkdownViewerAction.SelectMode -> edit(level.id) { it.copy(mode = action.mode) }
            is MarkdownViewerAction.Edit -> edit(level.id) { it.copy(text = action.text) }
            is MarkdownViewerAction.ResolvePreview -> resolve(state, level, action.target, null)
            is MarkdownViewerAction.OpenLink -> resolve(state, level, action.target, action.opener)
            is MarkdownViewerAction.DiagramSourceSaved -> if (level.file.diagramKind == AiStudioScreenState.ReplyDiagramKind.PlantUml) {
                updateLinkedDiagram(level, action.text)
            }
            is MarkdownViewerAction.SaveOriginal -> write(state, level.id, copy = false)
            is MarkdownViewerAction.ShowCopy -> edit(level.id) {
                if (it.dirty && !it.writing) {
                    it.copy(copy = CopyDialog(level.file.name.substringBeforeLast('.') + "-copy.md"))
                } else it
            }
            is MarkdownViewerAction.EditCopyName -> edit(level.id) { document ->
                if (document.writing || document.copy?.created != false) document
                else document.copy(copy = CopyDialog(action.name))
            }
            is MarkdownViewerAction.ConfirmCopy -> write(state, level.id, copy = true)
            is MarkdownViewerAction.CloseCopy -> edit(level.id) { if (it.writing) it else it.copy(copy = null) }
        }
    }

    private fun closeTop(state: MarkdownViewerState, level: Level) {
        val document = level.document
        if (document?.copy != null) {
            edit(level.id) { if (it.writing) it else it.copy(copy = null) }
        } else if (state.levels.size > 1) {
            mutableState.update {
                if (it?.current?.id == level.id) it.copy(levels = it.levels.dropLast(1)) else it
            }
        } else if (mutableState.compareAndSet(state, null)) {
            onClose(state.sessionId, level.id)
        }
    }

    private fun updateLinkedDiagram(level: Level, text: String) {
        val file = level.file.copy(content = text, base64Encoded = false)
        mutableState.update { current ->
            if (current?.current?.id != level.id) return@update current
            current.copy(levels = current.levels.map { entry ->
                if (entry.id == level.id) entry.copy(file = file)
                else entry.copy(document = entry.document?.let { document ->
                    document.copy(links = document.links.mapValues { (_, linked) ->
                        if (linked?.file?.openId == file.openId) linked.copy(file = file) else linked
                    })
                })
            })
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun resolve(state: MarkdownViewerState, level: Level, target: String, opener: String?) {
        val document = level.document ?: return
        if (opener == null && target in document.links) return
        val linked = withContext(dispatcher) {
            interactor.resolveLinkedFile(state.sessionId, level.file.openId, level.file.attachmentLocation(), target)
        }.getOrNull()?.let { MarkdownViewerState.LinkedFile(it.file.display(), it.previewAvailable) }
        fun isCurrent(viewer: MarkdownViewerState?) =
            viewer?.current?.id == level.id && viewer.current.document?.text == document.text
        val previous = mutableState.getAndUpdate { current ->
            if (current == null || !isCurrent(current)) return@getAndUpdate current
            val updated = current.replace(level.id) { it.copy(links = it.links + (target to linked)) }
            if (linked?.previewAvailable == true && opener != null) {
                updated.copy(levels = updated.levels + level(linked.file, opener))
            } else updated
        }
        if (opener != null && linked?.previewAvailable == false && isCurrent(previous)) onOpenExternally(linked.file)
    }

    @Throwable(CancellationException::class)
    private suspend fun write(state: MarkdownViewerState, levelId: String, copy: Boolean) {
        val newOperation = Uuid.random().toString()
        val previous = mutableState.getAndUpdate { current ->
            if (current?.current?.id != levelId) return@getAndUpdate current
            current.replace(levelId) {
                if (!it.canWrite(copy)) it
                else it.copy(writing = true, error = null, copy = it.copy?.let { dialog ->
                    dialog.copy(error = null, operationId = dialog.operationId ?: newOperation)
                })
            }
        }
        val level = previous?.current?.takeIf { it.id == levelId } ?: return
        val document = level.document?.takeIf { it.canWrite(copy) } ?: return
        try {
            if (copy && document.copy != null) {
                val dialog = document.copy
                val result = withContext(dispatcher) {
                    interactor.saveCopy(
                        state.sessionId, level.file.openId, dialog.operationId ?: newOperation, dialog.name, document.text,
                    )
                }
                edit(levelId) { latest ->
                    latest.copy(writing = false, copy = result.fold(
                        onSuccess = { CopyDialog(it.name, created = true) },
                        onFailure = { dialog.copy(error = it.writeMessage(copy = true)) },
                    ))
                }
                if (result.isSuccess) onCopyCreated(state.sessionId)
            } else {
                val result = withContext(dispatcher) {
                    interactor.saveOriginal(
                        state.sessionId, level.file.openId, level.file.attachmentLocation(), document.savedText, document.text,
                    )
                }
                edit(levelId) { latest ->
                    result.fold(
                        onSuccess = { latest.copy(writing = false, savedText = document.text, saved = true) },
                        onFailure = { latest.copy(writing = false, error = it.writeMessage(copy = false)) },
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            edit(levelId) { it.copy(writing = false) }
            throw cancelled
        }
    }

    private fun edit(levelId: String, transform: (Document) -> Document) {
        mutableState.update { it?.replace(levelId, transform) }
    }

    private fun level(file: File, opener: String? = null) = Level(
        Uuid.random().toString(), file, opener, file.previewText()?.takeIf { file.isMarkdown }?.let { Document(it, it) },
    )

    private fun MarkdownViewerState.replace(levelId: String, transform: (Document) -> Document) =
        copy(levels = levels.map { level ->
            if (level.id != levelId || level.document == null) level else level.copy(document = transform(level.document))
        })

    private fun Document.canWrite(copy: Boolean): Boolean =
        !writing && if (copy) this.copy?.created == false else dirty && this.copy == null

    private fun kotlin.Throwable.writeMessage(copy: Boolean): String = when (this) {
        is MarkdownViewerException.InvalidCopyName -> "Введите имя файла с расширением .md или .markdown"
        is MarkdownViewerException.CopyNameTaken -> "Это имя уже занято. Укажите другое имя."
        is MarkdownViewerException.Conflict -> "Исходник изменился. Правки остались в редакторе."
        is MarkdownViewerException.Unavailable -> if (copy) "Вложение недоступно" else "Исходник недоступен для записи"
        else -> if (copy) "Не удалось создать копию" else "Не удалось сохранить изменения"
    }
}
