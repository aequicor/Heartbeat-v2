package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.distinctUntilChanged

internal fun auroraRequestIsSticky(scrollPx: Int, aboveTitlePx: Int, titlePx: Int): Boolean =
    titlePx > 0 && scrollPx >= aboveTitlePx + titlePx

@Composable
internal fun rememberRequestPinned(scroll: ScrollState, aboveTitlePx: Int, titlePx: Int, key: Any?): Boolean {
    var pinned by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key, scroll, aboveTitlePx, titlePx) {
        snapshotFlow { auroraRequestIsSticky(scroll.value, aboveTitlePx, titlePx) }
            .distinctUntilChanged()
            .collect { pinned = it }
    }
    return pinned
}

internal fun Modifier.hideScrolledRequestBody(pinned: Boolean): Modifier =
    if (pinned) semantics { hideFromAccessibility() } else this
