package io.github.aequicor.heartbeat.features.mcp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.ConnectionForm as Form
import ru.aequicor.uikit.workspace.WorkspaceLayout

@Composable
internal fun McpLineField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    showLabel: Boolean = true,
    showUnderline: Boolean = true,
) {
    val colors = HbTheme.colors
    Column(modifier) {
        if (showLabel) McpFieldLabel(label)
        Box(Modifier.fillMaxWidth().heightIn(min = Form.LineHeight), contentAlignment = Alignment.CenterStart) {
            AuroraEditor(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth()
                    .padding(vertical = WorkspaceLayout.ContentInset).semantics { contentDescription = label },
                enabled = enabled,
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else 4,
                textStyle = HbTypography.Body.copy(color = colors.text.primary),
                cursorBrush = SolidColor(colors.text.primary),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) AuroraText(placeholder, style = HbTypography.Body,
                            color = { colors.text.muted })
                        inner()
                    }
                },
            )
            if (showUnderline) Box(Modifier.fillMaxWidth().height(WorkspaceLayout.Stroke)
                .align(Alignment.BottomStart).background(colors.border.control))
        }
    }
}

@Composable
internal fun McpFieldLabel(text: String) {
    val color = HbTheme.colors.text.muted
    AuroraText(
        text,
        style = HbTypography.Detail.copy(
            fontSize = Form.LabelSize * HbTheme.textScale,
            lineHeight = Form.LabelLine * HbTheme.textScale,
        ),
        color = { color },
    )
}

@Composable
internal fun McpTableField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = HbTheme.colors
    Box(modifier.heightIn(min = Form.CellHeight), contentAlignment = Alignment.CenterStart) {
        AuroraEditor(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
                .semantics { contentDescription = label }.padding(horizontal = Form.CellInset),
            textStyle = HbTypography.Body.copy(color = colors.text.primary),
            cursorBrush = SolidColor(colors.text.primary),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) AuroraText(placeholder, style = HbTypography.Body,
                        color = { colors.text.muted })
                    inner()
                }
            },
        )
    }
}
