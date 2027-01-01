package io.github.aequicor.heartbeat.features.mcp.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbDialog
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.mcp.api.McpToolConfirmation
import io.github.aequicor.heartbeat.features.mcp.api.McpToolConfirmations
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.ConnectionLayout

@Composable
public fun McpToolConfirmationHost(confirmations: McpToolConfirmations) {
    val current by confirmations.current.collectAsState()
    val prompt = current ?: return
    key(prompt.id) {
        McpToolConfirmationDialog(prompt) { approved -> confirmations.respond(prompt.id, approved) }
    }
}

@Composable
private fun McpToolConfirmationDialog(prompt: McpToolConfirmation, onDecision: (Boolean) -> Unit) {
    val declineFocus = remember { FocusRequester() }
    val arguments = remember(prompt.arguments) { prompt.arguments.chunked(512) }
    val textColor = HbTheme.colors.text.primary
    HbDialog(
        title = "Разрешить вызов инструмента MCP?",
        onDismissRequest = { onDecision(false) },
        dismissOnClickOutside = false,
        actions = {
            HbButton("Отклонить", { onDecision(false) }, Modifier.focusRequester(declineFocus))
            HbButton("Разрешить один раз", { onDecision(true) }, variant = HbButtonVariant.Secondary)
        },
    ) {
        LaunchedEffect(declineFocus) { declineFocus.requestFocus() }
        AuroraText("Проект · ${prompt.projectId}", style = HbTypography.Body, color = { textColor })
        AuroraText("Подключение · ${prompt.connectionName}", style = HbTypography.Body, color = { textColor })
        AuroraText("Инструмент · ${prompt.toolName}", style = HbTypography.Body, color = { textColor })
        AuroraText("Аргументы запроса", style = HbTypography.Body, color = { textColor })
        SelectionContainer {
            LazyColumn(Modifier.fillMaxWidth().height(ConnectionLayout.ConfirmationArgumentsHeight)) {
                items(arguments) { segment -> AuroraText(segment, style = HbTypography.Body, color = { textColor }) }
            }
        }
    }
}
