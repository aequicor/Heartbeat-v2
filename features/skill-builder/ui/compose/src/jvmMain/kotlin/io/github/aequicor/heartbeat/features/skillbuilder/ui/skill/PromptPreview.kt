package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun PromptPreview(
    message: PromptMessage,
    stage: PromptStage,
    wide: Boolean,
    modifier: Modifier = Modifier,
) {
    val authoringInk = Tokens.current
    val formatted = remember(message, authoringInk) { message.highlightedBody(authoringInk) }
    val container = if (wide) modifier.verticalScroll(rememberScrollState()) else modifier
    val content = if (wide) Modifier else Modifier
        .heightIn(min = Tokens.PreviewMinHeight, max = Tokens.PreviewMaxHeight)
        .verticalScroll(rememberScrollState())
    Column(container.fillMaxWidth()) {
        SelectionContainer {
            AuroraText(
                formatted,
                content.fillMaxWidth().padding(Tokens.PromptPreviewInset),
                style = HbTypography.Body.copy(
                    fontSize = if (wide) Tokens.RequestTitle else Tokens.BodySize,
                    color = authoringInk.InputsInk, lineHeight = Tokens.PreviewTextLine,
                ),
            )
        }
        if (stage != PromptStage.Execution) {
            Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(authoringInk.InputsDivider))
            ResponseExample(stage, message.contract)
        }
    }
}

private fun PromptMessage.highlightedBody(
    colors: ru.aequicor.uikit.workspace.AuthoringLayoutRoles,
): AnnotatedString = buildAnnotatedString {
    append(body.ifBlank { "Сообщение пустое" })
    for (range in substitutions) {
        val style = when (range.kind) {
            PromptMessage.Kind.Value -> SpanStyle(color = colors.PreviewInk, background = colors.PreviewFill)
            PromptMessage.Kind.Unknown ->
                SpanStyle(color = colors.PreviewUnknownInk, background = colors.PreviewUnknownFill)
            PromptMessage.Kind.Pending, PromptMessage.Kind.Empty ->
                SpanStyle(color = colors.PreviewWaitInk, background = colors.PreviewWaitFill)
        }
        addStyle(style, range.start, range.end)
    }
}

@Composable
private fun ResponseExample(stage: PromptStage, contract: String) {
    val authoringInk = Tokens.current
    var expanded by remember(stage) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Tokens.PromptPreviewInset, vertical = Layout.Space),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        RuleDisclosure("Формат ответа · пример", expanded) { expanded = !expanded }
        if (expanded) SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
                SkillText(contract.ifEmpty { "Формат ответа не задан. Дополнительных инструкций нет." }, size = 13)
                SkillText("Пример · агенту не отправляется", bold = true, size = 13)
                SkillText(stage.example(), Modifier.fillMaxWidth().background(authoringInk.ControlSurface,
                    SkillUi.shape)
                    .padding(Layout.ChromeInset), size = 13)
            }
        }
    }
}

private fun PromptStage.example(): String = when (this) {
    PromptStage.Hypotheses -> """
        [{
          "name": "Компактная шапка",
          "prompt": "Сверстай шапку мастера скилов.",
          "description": "Показывать только активный профиль.",
          "files": {
            "skills/layout/SKILL.md": "---\nname: layout\ndescription: Вёрстка интерфейса\n---\nПроверяй узкие окна."
          }
        }]
    """.trimIndent()
    PromptStage.Criteria -> """
        {
          "criteria": ["Обе роли доступны из шапки.", "Шапка помещается в узком окне."]
        }
    """.trimIndent()
    PromptStage.Preparation -> """
        {
          "paths": ["build", ".gradle", "tmp"]
        }
    """.trimIndent()
    PromptStage.Execution -> ""
    PromptStage.Evaluation -> """
        {
          "rows": [
            {"id": 1, "level": 3, "evidence": "Обе роли открываются по клику."},
            {"id": 2, "level": 2, "evidence": "На ширине 760 px заголовок обрезан."}
          ],
          "reportMarkdown": "Обе роли доступны. В узком окне теряется конец названия. Перенесите профиль ниже.",
          "checks": ["Проверка при ширине 760 px"],
          "regressions": [],
          "compilation": "unknown",
          "compilerError": ""
        }
    """.trimIndent()
    PromptStage.Refinement -> """
        [{
          "name": "Компактная шапка",
          "prompt": "Сверстай шапку мастера скилов.",
          "description": "Уточнил отступы по замечанию.",
          "files": {}
        }]
    """.trimIndent()
}
