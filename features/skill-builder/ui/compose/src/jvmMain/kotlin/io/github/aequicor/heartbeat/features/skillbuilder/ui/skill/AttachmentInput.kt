package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DescriptionFieldHeight = 100

internal object AttachmentInput {
    const val MaxName = 255
    const val MaxDescription = 2000
    const val MaxBytes = 256 * 1024
    const val ReadError = "Выберите текстовый файл UTF-8 до 256 КБ. Папки и символические ссылки не поддерживаются."

    class Editor(
        private val scope: CoroutineScope,
        private val ioDispatcher: CoroutineDispatcher,
        private val deferByDefault: Boolean = false,
        private val onAdd: (String, String, Boolean) -> Unit,
    ) {

        var reading by mutableStateOf(false)
            private set
        var draft by mutableStateOf<Pair<String, String>?>(null)
            private set
        var name by mutableStateOf("")
        var canDefer by mutableStateOf(false)
            private set
        var deferred by mutableStateOf(false)
        var description by mutableStateOf("")
        var error by mutableStateOf("")
            private set
        var existing: Set<String> = setOf()
        var onImage: ((String, String) -> Unit)? = null
        val focus = FocusRequester()

        fun close() {
            draft = null
            error = ""
        }

        fun save() {
            val content = draft?.second ?: return
            val filename = name.trim()
            error = attachmentNameError(filename, existing)
            if (error.isEmpty()) {
                val detail = description.trim()
                val text = if (detail.isEmpty()) content else "Описание: $detail\n\n$content"
                onAdd(filename, text, deferred && canDefer)
                close()
            }
        }

        fun select() = select(deferByDefault)

        fun select(allowDeferred: Boolean) {
            if (reading || draft != null) return
            val selected = selectedAttachment(onImage != null) ?: return
            open(selected, allowDeferred)
        }

        fun rejectTransfer() {
            error = "Добавьте один текстовый файл за раз. $ReadError"
        }

        fun open(file: File, allowDeferred: Boolean = deferByDefault) {
            if (reading || draft != null) return
            if (onImage != null && file.extension.lowercase() in setOf("png", "jpg", "jpeg", "bmp", "gif")) {
                openImage(file.name) { readChatImage(file) }
                return
            }
            canDefer = allowDeferred
            deferred = false
            reading = true
            error = ""
            scope.launch {
                try {
                    val content = withContext(ioDispatcher) { readAttachment(file) }
                    name = file.name
                    description = ""
                    draft = file.name to content
                } catch (_: IOException) {
                    error = ReadError
                } catch (_: IllegalArgumentException) {
                    error = ReadError
                } catch (_: SecurityException) {
                    error = ReadError
                } finally {
                    reading = false
                }
            }
        }

        fun openImage(filename: String, encode: () -> String) {
            if (reading || draft != null) return
            reading = true
            error = ""
            scope.launch {
                try {
                    val data = withContext(ioDispatcher) { encode() }
                    val name = generateSequence(1) { it + 1 }.map { if (it == 1) filename else "$it-$filename" }
                        .first { it !in existing }
                    onImage?.invoke(name, data)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = "Не удалось прочитать изображение. Выберите снимок до 8 МБ."
                } finally {
                    reading = false
                }
            }
        }
    }

    private fun attachmentNameError(name: String, existing: Set<String>): String {
        val invalidLength = name.isBlank() || name.length > AttachmentInput.MaxName
        val invalidCharacters = name.any { it < ' ' || it == '/' || it == '\\' }
        return when {
            invalidLength || invalidCharacters -> "Введите имя файла до 255 символов без пути и управляющих символов."
            name in existing -> "Файл с таким именем уже приложен. Укажите другое имя."
            else -> ""
        }
    }

    private fun selectedAttachment(images: Boolean): File? {
        val label = if (images) "Добавить файл или изображение" else "Добавить текстовый файл"
        val dialog = FileDialog(null as Frame?, label, FileDialog.LOAD)
        return try {
            dialog.isMultipleMode = false
            dialog.isVisible = true
            dialog.files.singleOrNull()
        } finally {
            dialog.dispose()
        }
    }

    private fun readAttachment(file: File): String {
        val path = file.toPath()
        require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
        val bytes = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use {
            it.readNBytes(AttachmentInput.MaxBytes + 1)
        }
        require(bytes.size <= AttachmentInput.MaxBytes)
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        return decoder.decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF").also { text ->
            require(text.none { it < ' ' && it !in "\n\r\t" })
        }
    }
}

@Composable
internal fun rememberAttachmentEditor(
    dispatchers: SkillDispatchers,
    id: String,
    existing: Map<String, String>,
    allowDeferred: Boolean = false,
    onAdd: (String, String, Boolean) -> Unit,
): AttachmentInput.Editor {
    val scope = rememberCoroutineScope()
    val callback = rememberUpdatedState(onAdd)
    val dispatcher = dispatchers.io
    return remember(id, scope, dispatcher, allowDeferred) {
        AttachmentInput.Editor(scope, dispatcher, allowDeferred) { name, content, defer ->
            callback.value(name, content, defer)
        }
    }.also { it.existing = existing.keys }
}

@Composable
internal fun AttachmentStatus(editor: AttachmentInput.Editor) {
    if (editor.reading) SkillText("Чтение выбранного файла…", color = Colors.Muted)
    if (editor.error.isNotEmpty() && editor.draft == null) AttachmentError(editor.error)
}

@Composable
internal fun AttachmentList(
    attachments: Map<String, String>,
    editor: AttachmentInput.Editor,
    onPreview: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
        AttachmentStatus(editor)
        if (attachments.isNotEmpty()) SkillText("Вложения", bold = true)
        attachments.forEach { (name, content) ->
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                SkillText(name, Modifier.weight(1f))
                SkillButton("Просмотр", {
                    onPreview(content)
                }, Modifier.semantics { contentDescription = "Просмотреть вложение $name" })
                SkillIcon(HbIconGlyph.Close, "Удалить вложение $name") { onRemove(name) }
            }
        }
    }
}

@Composable
private fun AttachmentError(message: String) {
    SkillText(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun AttachmentDialog(editor: AttachmentInput.Editor, field: String? = null) {
    val draft = editor.draft ?: return
    SideEffect(draft) { editor.focus.requestFocus() }
    val title = if (field == null) "Добавить вложение" else "Добавить вложение · $field"
    SkillDialog(title, editor::close) {
        Column(Modifier.fillMaxWidth().onPreviewKeyEvent { attachmentShortcut(it, editor) },
            verticalArrangement = Arrangement.spacedBy(Layout.MessageGap)) {
            SkillText("Выбран файл: ${draft.first}", color = Colors.Muted)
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
                SkillButton("Добавить", editor::save, primary = true, enabled = editor.name.isNotBlank())
                SkillButton("Отмена", editor::close)
            }
        }
    }
}

private fun attachmentShortcut(event: KeyEvent, editor: AttachmentInput.Editor): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when {
        event.key == Key.Escape -> { editor.close(); true }
        event.key == Key.Enter && (event.isCtrlPressed || event.isMetaPressed) -> { editor.save(); true }
        else -> false
    }
}
