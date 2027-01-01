package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Return focus after the host's import/confirmation flow, without summoning a touch keyboard. */
@Composable
internal fun rememberHostedAttachmentFocus(
    draftId: String,
    attachmentFlowActive: Boolean,
    submitting: Boolean,
    touch: Boolean,
): Long {
    var wasActive by remember(draftId) { mutableStateOf(false) }
    var sequence by remember(draftId) { mutableLongStateOf(0L) }
    LaunchedEffect(draftId, attachmentFlowActive, submitting, touch) {
        val mayFocus = !submitting && !touch
        if (wasActive && !attachmentFlowActive && mayFocus) sequence++
        wasActive = attachmentFlowActive
    }
    return sequence
}
