package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder

// Nested fields need the measured overlay inset, including zero while the editor owns the actions.
@Suppress("CompositionLocalAllowlist", "NoNonPrivateGlobalVariables")
internal val LocalSkillFooterHeight = compositionLocalOf { HbSkillBuilder.FooterHeight }

/** Reserve the floating actions' footprint when the keyboard moves focus inside a scrollable page. */
@Composable
internal fun Modifier.skillFocus(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val inset = with(LocalDensity.current) { LocalSkillFooterHeight.current.toPx() }
    LaunchedEffect(focused, size, inset) {
        if (focused && size.height > 0) {
            requester.bringIntoView(Rect(0f, 0f, size.width.toFloat(), size.height + inset))
        }
    }
    return bringIntoViewRequester(requester)
        .onSizeChanged { size = it }
        .onFocusChanged { focused = it.isFocused }
}
