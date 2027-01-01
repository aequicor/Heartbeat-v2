package io.github.aequicor.heartbeat.features.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.github.aequicor.heartbeat.designsystem.components.HbBanner
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.features.editor.api.EditorAction
import io.github.aequicor.heartbeat.features.editor.api.EditorStore
import ru.aequicor.uikit.components.AuroraCard
import ru.aequicor.uikit.components.text_fields.outlined.AuroraOutlinedTextArea
import ru.aequicor.uikit.components.text_fields.outlined.AuroraOutlinedTextField
import ru.aequicor.uikit.theme.Aurora
import ru.aequicor.uikit.workspace.WorkspaceSize

/** The host store owns the document, validation and save/retry operations. */
@Composable
fun EditorScreen(
    store: EditorStore,
    modifier: Modifier = Modifier,
) {
    val state by store.state.collectAsState()
    val available = !state.isLoading && !state.isSaving && state.loadError == null
    val space = Aurora.spacing

    Box(
        modifier.fillMaxSize().background(Aurora.colors.background)
            .verticalScroll(rememberScrollState()).padding(space.large),
        contentAlignment = Alignment.TopCenter,
    ) {
        AuroraCard(Modifier.widthIn(max = WorkspaceSize.CommandPaletteWidth).fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(space.medium)) {
                state.loadError?.let { reason ->
                    HbBanner("Не удалось загрузить", message = reason, tone = HbStatusTone.Error) {
                        HbButton(
                            text = "Повторить",
                            onClick = { store.dispatch(EditorAction.Reload) },
                            enabled = !state.isLoading,
                            variant = HbButtonVariant.Secondary,
                        )
                    }
                }
                AuroraOutlinedTextField(
                    value = state.title,
                    onValueChange = { store.dispatch(EditorAction.TitleChanged(it)) },
                    label = "Заголовок",
                    modifier = Modifier.fillMaxWidth().testTag("editor-title"),
                    enabled = available,
                )
                AuroraOutlinedTextArea(
                    value = state.content,
                    onValueChange = { store.dispatch(EditorAction.ContentChanged(it)) },
                    label = "Содержимое",
                    modifier = Modifier.fillMaxWidth().testTag("editor-body"),
                    enabled = available,
                )
                state.saveError?.let { reason ->
                    HbBanner("Не удалось сохранить", message = reason, tone = HbStatusTone.Error)
                }
                HbButton(
                    text = if (state.isSaving) "Сохранение…" else "Сохранить",
                    onClick = { store.dispatch(EditorAction.Save) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = available,
                    busy = state.isSaving,
                )
            }
        }
    }
}
