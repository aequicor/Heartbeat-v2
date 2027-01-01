package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen

/** Controls supplied by the desktop window or compact workspace. */
internal class HostedChatChrome(
    val touch: Boolean,
    val contentWidth: Dp,
    val focusComposer: Boolean,
    val onAutoFocus: () -> Unit,
    val overlay: @Composable BoxScope.(LazyListState, PaddingValues, () -> Unit) -> Unit,
    val header: HostedHeaderOptions,
)

@Composable
internal fun HostedHeader(chrome: HostedChatChrome, screen: Screen, modifier: Modifier = Modifier) {
    AuroraHeader(
        screen, chrome.touch, chrome.header.showNavigation, chrome.header.onHeaderAction,
        modifier = modifier.widthIn(max = chrome.contentWidth),
        edgeInset = chrome.header.edgeInset,
        captionClearance = chrome.header.captionClearance,
        captionOnLeft = chrome.header.caption.leftInset > Dp.Hairline,
        onDesktopTitleReady = chrome.header.onDesktopTitleReady,
    )
}
