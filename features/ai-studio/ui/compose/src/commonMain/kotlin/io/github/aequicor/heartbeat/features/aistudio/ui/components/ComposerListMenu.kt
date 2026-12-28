package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbDialog
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuSeparator
import io.github.aequicor.heartbeat.designsystem.components.HbTextField
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout

internal class ComposerListMenu(val editing: ComposerListEditing) {
    internal var active by mutableStateOf<ComposerListFormat?>(null)
    internal var dialog by mutableStateOf<ComposerListFormat?>(null)
    internal var anchor = IntOffset.Zero
    internal val focus = FocusRequester()

    fun show(position: Offset, offset: Int): Boolean {
        val format = editing.formatAt(offset) ?: return false
        anchor = position.round()
        active = format
        return true
    }

    fun onKey(event: KeyEvent, offset: Int, position: () -> Offset): Boolean =
        (event.key == Key.Menu || event.key == Key.F10 && event.isShiftPressed) && show(position(), offset)

    fun modifier(readOnly: Boolean, hit: (Offset) -> Int?): Modifier {
        if (readOnly) return Modifier
        return Modifier.focusRequester(focus).pointerInput(this, hit) {
            awaitEachGesture {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: return@awaitEachGesture
                if (event.buttons.isSecondaryPressed && !event.isComposerControlClick()) {
                    val offset = hit(down.position) ?: return@awaitEachGesture
                    if (show(down.position, offset)) down.consume()
                }
            }
        }
    }

    internal fun entries(format: ComposerListFormat) = buildList {
        val scheme = editing.preferred(format.document, format.row)
        val activeStyle = if (scheme == ComposerListStyle.Path && format.row.level == 0) scheme else format.style
        add(HbMenuAction(
            "Авто", { editing.automatic(format.document, format.row) }, shortcut = "1.  а)  i.",
            selected = scheme == null,
        ))
        add(HbMenuAction(
            "Начать с…", { dialog = format }, enabled = format.style.ordered, shortcut = format.row.token,
        ))
        if (activeStyle.ordered && activeStyle != ComposerListStyle.Path) {
            val delimiter = if (format.row.marker.endsWith('.')) ')' else '.'
            add(HbMenuAction(
                "Разделитель «$delimiter»", { format.changeDelimiter(delimiter) },
                shortcut = format.row.token + delimiter,
            ))
        }
        if (format.row.checkbox != null) {
            add(HbMenuAction("Убрать флажки", format::removeChecks))
        }
        add(HbMenuSeparator)
        for (style in ComposerListStyle.entries) {
            add(HbMenuAction(
                style.title, { format.change(style) }, shortcut = style.sample, selected = activeStyle == style,
            ))
        }
    }
}

@Composable
internal fun ComposerListMenu.Popup(modifier: Modifier = Modifier) {
    val limit = editing.overflow
    if (limit != null) {
        HbDialog(
            title = if (limit.style.isRoman) "Достигнут предел 3999" else "Достигнут предел нумерации",
            onDismissRequest = { editing.overflow = null },
            actions = {
                HbButton("Отмена", { editing.overflow = null }, variant = HbButtonVariant.Ghost)
                HbButton("Сменить стиль", {
                    editing.overflow = null
                    show(Offset.Zero, limit.start)
                })
            },
        ) {
            AuroraText("Для продолжения ряда выберите другую нумерацию.")
        }
    }
    val format = active
    if (format != null) {
        ListStylePopup(entries(format), anchor, modifier) {
            active = null
            if (dialog == null) focus.requestFocus()
        }
    }
    val item = dialog
    if (item != null) {
        ListStartDialog(item) {
            dialog = null
            focus.requestFocus()
        }
    }
}

@Composable
private fun ListStartDialog(format: ComposerListFormat, onClose: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val submit = {
        invalid = !format.setStart(input)
        if (!invalid) onClose()
    }
    HbDialog(
        title = "Начать с…",
        onDismissRequest = onClose,
        actions = {
            HbButton("Отмена", onClose, variant = HbButtonVariant.Ghost)
            HbButton("Применить", submit, enabled = input.isNotBlank())
        },
    ) {
        HbTextField(
            input, { input = it; invalid = false },
            Modifier.width(Layout.ProjectNameFieldWidth).focusRequester(focus),
            label = "Начальное значение",
            placeholder = format.row.token,
        )
        if (invalid) AuroraText("Введите положительное число или маркер выбранного стиля", small = true)
    }
    SideEffect(focus) { focus.requestFocus() }
}
