package io.github.aequicor.heartbeat.features.mcp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbMcpForm as Form
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography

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
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth()
                    .padding(vertical = HbAuroraLayout.ContentInset).semantics { contentDescription = label },
                enabled = enabled,
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else 4,
                textStyle = HbTypography.Body.copy(color = colors.text.primary),
                cursorBrush = SolidColor(colors.text.primary),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) BasicText(placeholder, style = HbTypography.Body, color = { colors.text.muted })
                        inner()
                    }
                },
            )
            if (showUnderline) Box(Modifier.fillMaxWidth().height(HbAuroraLayout.Stroke).align(Alignment.BottomStart).background(colors.border.control))
        }
    }
}

@Composable
internal fun McpFieldLabel(text: String) {
    val color = HbTheme.colors.text.muted
    BasicText(text, style = HbTypography.Detail.copy(fontSize = Form.LabelSize, lineHeight = Form.LabelLine),
        color = { color })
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
    var focused by remember { mutableStateOf(false) }
    Box(modifier.height(Form.CellHeight), contentAlignment = Alignment.CenterStart) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = label }.padding(horizontal = Form.CellInset),
            textStyle = HbTypography.Body.copy(color = colors.text.primary),
            cursorBrush = SolidColor(colors.text.primary),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) BasicText(placeholder, style = HbTypography.Body, color = { colors.text.muted })
                    inner()
                }
            },
        )
        if (focused) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .height(HbAuroraLayout.FrameStroke).background(HbAuroraColors.DesktopPrimaryAction))
    }
}
