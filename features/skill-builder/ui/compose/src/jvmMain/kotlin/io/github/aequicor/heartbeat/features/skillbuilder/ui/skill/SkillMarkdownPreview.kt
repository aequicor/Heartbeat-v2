package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable

@Composable
internal fun MarkdownPreview(value: String, onClose: () -> Unit) {
    SkillDialog("Предпросмотр Markdown", onClose) {
        SelectionContainer { SkillMarkdown(value.ifBlank { "Введите текст для предпросмотра" }) }
        SkillButton("Закрыть", onClose)
    }
}
