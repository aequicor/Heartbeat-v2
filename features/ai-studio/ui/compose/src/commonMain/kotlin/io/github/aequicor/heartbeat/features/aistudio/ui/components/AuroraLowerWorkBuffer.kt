package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Holds the rendered suffix of the timeline while an earlier tool animates. */
internal class AuroraLowerWorkBuffer(private val replyId: String) {

    private var hold by mutableStateOf<Hold?>(null)
    private var idle: Job? = null
    private var limit: Job? = null

    fun visibleSteps(steps: List<Step>): List<Step> {
        val saved = hold ?: return steps
        val index = steps.indexOfFirst { it.id == saved.stepId }
        return if (index < 0) steps else steps.take(index + 1) + saved.lower
    }

    fun visibleExpandedSteps(keys: Set<String>): Set<String> = hold?.let { saved ->
        keys.filterNot { key -> key in saved.lowerKeys }.toSet() + saved.expandedSteps
    } ?: keys

    fun visibleExpandedEvents(keys: Set<String>): Set<String> = hold?.let { saved ->
        keys.filterNot(saved::containsEvent).toSet() + saved.expandedEvents
    } ?: keys

    fun hold(
        steps: List<Step>,
        stepId: String,
        expandedSteps: Set<String>,
        expandedEvents: Set<String>,
        scope: CoroutineScope,
        release: () -> Unit,
    ) {
        val after = steps.indexOfFirst { it.id == stepId } + 1
        if (after !in 1 until steps.size) return
        val pending = hold
        if (pending == null) {
            val lower = steps.drop(after)
            val lowerKeys = lower.map { "$replyId/${it.id}" }.toSet()
            hold = Hold(stepId, lower, lowerKeys, expandedSteps intersect lowerKeys, expandedEvents, release)
            limit = scope.launch {
                delay(HbMotions.Default.ordinaryTransitionMs * 2L)
                flush()
            }
        } else {
            pending.release = release
        }
        idle?.cancel()
        idle = scope.launch {
            delay(HbMotions.Default.ordinaryTransitionMs.toLong() + FrameAllowanceMillis)
            flush()
        }
    }

    fun flushForLowerDisclosure(stepId: String) {
        if ("$replyId/$stepId" in hold?.lowerKeys.orEmpty()) flush()
    }

    private fun flush() {
        hold?.release?.invoke()
        hold = null
        idle?.cancel()
        idle = null
        limit?.cancel()
        limit = null
    }

    private class Hold(
        val stepId: String,
        val lower: List<Step>,
        val lowerKeys: Set<String>,
        val expandedSteps: Set<String>,
        expandedEvents: Set<String>,
        var release: () -> Unit,
    ) {

        val expandedEvents = expandedEvents.filter(::containsEvent).toSet()

        fun containsEvent(key: String): Boolean = lowerKeys.any { key.startsWith("$it/") }
    }
}

private const val FrameAllowanceMillis = 16L
