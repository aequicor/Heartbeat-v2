package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Image as AwtImage
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val DescriptionFieldHeight = 100
private const val MaxEmbeddedBytes = 1_048_576L

internal object AttachmentInput {
    const val MaxName = 255
    const val MaxDescription = 2000
    const val Error = "Не удалось прикрепить файл."

    @Suppress("TooManyFunctions") // Editor owns the dialog, import queue and clipboard transfer of one field.
    class Editor(
        private val scope: CoroutineScope,
        private val ioDispatcher: CoroutineDispatcher,
        private val files: SkillAttachmentFiles?,
        private val scopeId: String,
        private val allowDeferred: Boolean = true,
        private val onAdd: (PromptAttachment) -> Unit,
        private val onUpdate: (PromptAttachment) -> Unit,
    ) {

        var reading by mutableStateOf(false)
            private set
        var error by mutableStateOf("")
            private set
        var pending by mutableStateOf<List<PromptAttachment>>(listOf())
            private set
        var editing by mutableStateOf<PromptAttachment?>(null)
            private set
        var name by mutableStateOf("")
        var deferred by mutableStateOf(false)
        var description by mutableStateOf("")
        var canDefer by mutableStateOf(allowDeferred)
            private set
        val focus = FocusRequester()

        val target: PromptAttachment? get() = editing ?: pending.firstOrNull()
        val editingTarget: Boolean get() = editing != null

        fun select() {
            if (reading || target != null) return
            val selected = selectedAttachments() ?: return
            importReferences(selected)
        }

        fun edit(attachment: PromptAttachment) {
            if (reading || target != null) return
            editing = attachment
            bind(attachment)
        }

        fun save() {
            val current = target ?: return
            val filename = name.trim()
            if (filename.isEmpty() || filename.length > AttachmentInput.MaxName ||
                filename.any(Char::isISOControl)
            ) {
                error = "Введите имя файла до ${AttachmentInput.MaxName} символов без управляющих символов."
                return
            }
            val detail = description.trim().takeIf(String::isNotEmpty)
            val updated = current.copy(
                name = filename,
                description = detail,
                deferred = deferred && canDefer,
            )
            error = ""
            if (editing != null) {
                onUpdate(updated)
                editing = null
                clear()
            } else {
                onAdd(updated)
                pending = pending.drop(1)
                bind(target)
            }
        }

        fun close() {
            error = ""
            if (editing != null) {
                editing = null
                clear()
                return
            }
            val current = pending.firstOrNull() ?: return
            pending = pending.drop(1)
            discard(current)
            bind(target)
        }

        fun rejectTransfer() {
            error = AttachmentInput.Error
        }

        @Suppress("ReturnCount") // Clipboard may contain files, an image or plain text.
        fun paste(transferable: Transferable?): Boolean {
            if (reading || target != null) return false
            val references = try {
                transferable?.fileReferences().orEmpty()
            } catch (_: Exception) {
                rejectTransfer()
                return false
            }
            if (references.isNotEmpty()) {
                importReferences(references)
                return true
            }
            if (transferable?.isDataFlavorSupported(DataFlavor.imageFlavor) != true) return false
            importClipboardImage { transferable.getTransferData(DataFlavor.imageFlavor) as? AwtImage }
            return true
        }

        fun importReferences(references: List<String>) {
            if (references.isEmpty() || reading || target != null) return
            val store = files
            if (store == null) {
                rejectTransfer()
                return
            }
            reading = true
            error = ""
            scope.launch {
                val imported = mutableListOf<PromptAttachment>()
                var failed = false
                try {
                    withContext(ioDispatcher) {
                        for (reference in references) {
                            runCatching { store.import(reference, scopeId) }
                                .onSuccess { imported += it }
                                .onFailure { error ->
                                    if (error is CancellationException) throw error
                                    failed = true
                                }
                        }
                    }
                } finally {
                    reading = false
                    if (failed) error = AttachmentInput.Error
                    if (imported.isNotEmpty()) {
                        pending = pending + imported
                        bind(target)
                    }
                }
            }
        }

        private fun importClipboardImage(source: () -> AwtImage?) {
            val store = files
            if (store == null) {
                rejectTransfer()
                return
            }
            if (reading || target != null) return
            reading = true
            error = ""
            scope.launch {
                try {
                    val imported = withContext(ioDispatcher) {
                        val image = source() ?: error("Буфер обмена не содержит изображение.")
                        store.importClipboardImage(image, scopeId)
                    }
                    pending = pending + imported
                    bind(target)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = AttachmentInput.Error
                } finally {
                    reading = false
                }
            }
        }

        private fun bind(current: PromptAttachment?) {
            name = current?.name.orEmpty()
            description = current?.description.orEmpty()
            deferred = current?.deferred == true ||
                (current != null && editing == null && current.sizeBytes > MaxEmbeddedBytes)
            canDefer = allowDeferred
        }

        private fun clear() {
            name = ""
            description = ""
            deferred = false
        }

        private fun discard(attachment: PromptAttachment) {
            val store = files ?: return
            scope.launch {
                withContext(ioDispatcher) { runCatching { store.discard(attachment) } }
            }
        }

        private fun selectedAttachments(): List<String>? {
            val dialog = FileDialog(null as Frame?, "Добавить вложение", FileDialog.LOAD)
            return try {
                dialog.isMultipleMode = true
                dialog.isVisible = true
                dialog.files?.toList()?.map { it.absolutePath }?.takeIf { it.isNotEmpty() }
            } finally {
                dialog.dispose()
            }
        }
    }
}

@Composable
internal fun rememberAttachmentEditor(
    dispatchers: SkillDispatchers,
    id: String,
    onAdd: (PromptAttachment) -> Unit,
    onUpdate: (PromptAttachment) -> Unit,
    allowDeferred: Boolean = true,
): AttachmentInput.Editor {
    val scope = rememberCoroutineScope()
    val add = rememberUpdatedState(onAdd)
    val update = rememberUpdatedState(onUpdate)
    val files = LocalSkillAttachmentFiles.current
    val dispatcher = dispatchers.io
    return remember(id, scope, dispatcher, files, allowDeferred) {
        AttachmentInput.Editor(scope, dispatcher, files, id, allowDeferred, { add.value(it) }, { update.value(it) })
    }
}

@Composable
internal fun AttachmentStatus(editor: AttachmentInput.Editor) {
    val workspaceInk = Colors.current
    if (editor.reading) SkillText("Чтение выбранного файла…", color = workspaceInk.Muted)
    if (editor.error.isNotEmpty() && editor.target == null) AttachmentError(editor.error)
}

@Composable
private fun AttachmentError(message: String) {
    SkillText(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun AttachmentDialog(
    editor: AttachmentInput.Editor,
    dispatchers: SkillDispatchers,
    field: String? = null,
) {
    val workspaceInk = Colors.current
    val target = editor.target ?: return
    SideEffect(editor.target?.id) { editor.focus.requestFocus() }
    val store = LocalSkillAttachmentFiles.current
    val title = when {
        editor.editingTarget && field == null -> "Изменить вложение"
        editor.editingTarget -> "Изменить вложение · $field"
        field == null -> "Добавить вложение"
        else -> "Добавить вложение · $field"
    }
    SkillDialog(title, editor::close) {
        Column(
            Modifier.fillMaxWidth().onPreviewKeyEvent { attachmentShortcut(it, editor) },
            verticalArrangement = Arrangement.spacedBy(Layout.MessageGap),
        ) {
            SkillText("Выбран файл: ${target.name}", color = workspaceInk.Muted)
            AttachmentPreview(target, store, dispatchers)
            SkillText("Имя файла", bold = true)
            SkillField(editor.name, "Имя вложения", {
                editor.name = it.take(AttachmentInput.MaxName)
            }, modifier = Modifier.fillMaxWidth().focusRequester(editor.focus))
            SkillText("Описание", bold = true)
            SkillField(editor.description, "Что содержит файл и зачем он нужен", {
                editor.description = it.take(AttachmentInput.MaxDescription)
            }, height = DescriptionFieldHeight)
            if (editor.canDefer) {
                SkillButton("Отложенное чтение · " + if (editor.deferred) "вкл" else "выкл", {
                    editor.deferred = !editor.deferred
                }, primary = editor.deferred)
            }
            if (editor.error.isNotEmpty()) AttachmentError(editor.error)
            Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                SkillButton(
                    if (editor.editingTarget) "Сохранить" else "Добавить",
                    editor::save,
                    primary = true,
                    enabled = editor.name.isNotBlank(),
                )
                SkillButton("Отмена", editor::close)
            }
        }
    }
}

@Composable
private fun AttachmentPreview(
    file: PromptAttachment,
    store: SkillAttachmentFiles?,
    dispatchers: SkillDispatchers,
) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    val image = rememberAttachmentImage(file, store, dispatchers)
    if (file.isImage() && image != null) {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            AttachmentPicture(
                image, file.name, dispatchers, Modifier.fillMaxWidth().heightIn(max = Layout.FilePreviewHeight),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            ) {
                SkillText(file.typeAndSize(), Modifier.weight(1f), size = 12, color = workspaceInk.Muted)
                ImageCopyAction(image, dispatchers)
            }
        }
    } else {
        Row(
            Modifier.fillMaxWidth().background(authoringInk.PromptTabFill, SkillUi.shape)
                .padding(Layout.ContentInset),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(Layout.FileTile).background(authoringInk.Canvas, SkillUi.shape),
                contentAlignment = Alignment.Center,
            ) {
                HbIcon(HbIconGlyph.Document, tint = authoringInk.InputsMuted, size = Layout.LargeGlyph)
            }
            Column(Modifier.weight(1f)) {
                SkillText(file.name, bold = true, size = 13)
                SkillText(file.typeAndSize(), size = 12, color = workspaceInk.Muted)
            }
        }
    }
}

@Composable
internal fun rememberAttachmentImage(
    file: PromptAttachment,
    store: SkillAttachmentFiles?,
    dispatchers: SkillDispatchers,
): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, file.id, file.managedPath, store) {
        value = if (store != null && file.isImage()) {
            withContext(dispatchers.default) { store.decodeImage(file) }
        } else {
            null
        }
    }
    return image
}

private fun attachmentShortcut(event: KeyEvent, editor: AttachmentInput.Editor): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when {
        event.key == Key.Escape -> {
            editor.close()
            true
        }
        event.key == Key.Enter && (event.isCtrlPressed || event.isMetaPressed) -> {
            editor.save()
            true
        }
        else -> false
    }
}
