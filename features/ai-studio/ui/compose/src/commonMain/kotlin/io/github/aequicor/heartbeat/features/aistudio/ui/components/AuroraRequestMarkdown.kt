package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown

@Composable
internal fun AuroraRequestMarkdown(
    source: String,
    touch: Boolean,
    modifier: Modifier = Modifier,
    color: Color = AuroraColors.RequestText,
) {
    val document = remember(source) { parseReplyMarkdown(source) }
    CompositionLocalProvider(LocalAuroraRichInk provides RequestRichInk) {
        val blocks = rememberPreparedDocument(document, auroraCodeFontFamily())?.blocks
        if (blocks == null) {
            AuroraRequestLabel(source, modifier, color)
        } else {
            AuroraRichBlocks(
                blocks, touch, streaming = false, modifier = modifier,
                bodyStyle = auroraMessageStyle().copy(color = color),
            )
        }
    }
}
